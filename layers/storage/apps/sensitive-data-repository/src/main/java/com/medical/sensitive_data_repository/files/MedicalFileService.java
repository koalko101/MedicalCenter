package com.medical.sensitive_data_repository.files;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.server.ResponseStatusException;

import com.medical.sensitive_data_repository.api.FileVersionResponse;
import com.medical.sensitive_data_repository.crypto.EncryptedPayload;
import com.medical.sensitive_data_repository.crypto.PqEncryptionService;
import com.medical.sensitive_data_repository.domain.CardAuditEvent;
import com.medical.sensitive_data_repository.domain.MedicalCard;
import com.medical.sensitive_data_repository.domain.MedicalFileVersion;
import com.medical.sensitive_data_repository.repository.CardAuditEventRepository;
import com.medical.sensitive_data_repository.repository.MedicalFileVersionRepository;
import com.medical.sensitive_data_repository.service.MedicalCardService;
import com.medical.sensitive_data_repository.vault.VaultKeyStore;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service
public class MedicalFileService {
    private final MedicalCardService cards;
    private final MedicalFileVersionRepository files;
    private final CardAuditEventRepository audit;
    private final PqEncryptionService encryption;
    private final VaultKeyStore vault;
    private final S3AsyncClient s3;
    private final String bucket;
    private final TransactionalOperator transactions;

    public MedicalFileService(MedicalCardService cards, MedicalFileVersionRepository files,
            CardAuditEventRepository audit, PqEncryptionService encryption, VaultKeyStore vault,
            S3AsyncClient s3, @Value("${app.s3.bucket}") String bucket, TransactionalOperator transactions) {
        this.cards = cards;
        this.files = files;
        this.audit = audit;
        this.encryption = encryption;
        this.vault = vault;
        this.s3 = s3;
        this.bucket = bucket;
        this.transactions = transactions;
    }

    public Mono<FileVersionResponse> upload(UUID patientId, FilePart upload, String actor) {
        return cards.requireAssignedCard(patientId, actor)
                .then(Mono.fromCallable(() -> tempFile("med-center-upload-", ".plain"))
                        .subscribeOn(Schedulers.boundedElastic()))
                .flatMap(plaintext -> upload.transferTo(plaintext)
                        .then(Mono.defer(() -> transactions.transactional(
                                cards.requireAssignedCardForUpdate(patientId, actor)
                                        .flatMap(card -> Mono.fromCallable(() -> prepareUpload(card, UUID.randomUUID(), 1,
                                                        plaintext, upload.filename(), contentType(upload)))
                                                .subscribeOn(Schedulers.boundedElastic())
                                                .flatMap(prepared -> storeEncrypted(card, prepared, actor, "UPLOAD", null)
                                                        .doFinally(signal -> deleteOnElastic(prepared.path())))))))
                        .doFinally(signal -> deleteOnElastic(plaintext)));
    }

    public Mono<DecryptedFile> download(UUID patientId, UUID fileId, String actor) {
        return cards.requireAssignedCard(patientId, actor).then(latest(patientId, fileId))
                .flatMap(version -> {
                    if (version.isDeleted()) return Mono.error(notFound("Medical file not found"));
                    return decryptToTemp(version)
                            .flatMap(plaintext -> audit.insert(new CardAuditEvent(patientId, actor, "READ", "FILE", fileId,
                                            version.getVersionNumber(), "{}"))
                                    .thenReturn(plaintext)
                                    .onErrorResume(error -> {
                                        deleteOnElastic(plaintext.path());
                                        return Mono.error(error);
                                    }));
                });
    }

    public Mono<List<FileVersionResponse>> activeFiles(UUID patientId, String actor) {
        return cards.requireAssignedCard(patientId, actor).thenMany(files.findActiveFiles(patientId))
                .map(this::response).collectList();
    }

    public Mono<List<FileVersionResponse>> history(UUID patientId, UUID fileId, String actor) {
        return cards.requireAssignedCard(patientId, actor)
                .thenMany(files.findAllByPatientIdAndFileIdOrderByVersionNumberDesc(patientId, fileId))
                .map(this::response).collectList();
    }

    public Mono<DecryptedFile> downloadVersion(UUID patientId, UUID fileId, int versionNumber, String actor) {
        return cards.requireAssignedCard(patientId, actor)
                .then(files.findByPatientIdAndFileIdAndVersionNumber(patientId, fileId, versionNumber)
                        .switchIfEmpty(Mono.error(notFound("File version not found"))))
                .flatMap(version -> {
                    if (version.isDeleted()) return Mono.error(notFound("File version is deleted"));
                    return decryptToTemp(version)
                            .flatMap(plaintext -> audit.insert(new CardAuditEvent(patientId, actor, "READ", "FILE", fileId,
                                            versionNumber, "{}"))
                                    .thenReturn(plaintext)
                                    .onErrorResume(error -> { deleteOnElastic(plaintext.path()); return Mono.error(error); }));
                });
    }

    public Mono<FileVersionResponse> delete(UUID patientId, UUID fileId, String actor) {
        Mono<FileVersionResponse> operation = cards.requireAssignedCardForUpdate(patientId, actor)
                .then(latest(patientId, fileId))
                .flatMap(current -> {
                    if (current.isDeleted()) return Mono.error(notFound("Medical file not found"));
                    MedicalFileVersion tombstone = new MedicalFileVersion(patientId, fileId,
                            current.getVersionNumber() + 1, null, null, null, true, actor);
                    return files.insert(tombstone).flatMap(saved -> audit.insert(new CardAuditEvent(patientId, actor,
                                    "DELETE", "FILE", fileId, saved.getVersionNumber(), "{}"))
                            .thenReturn(response(saved)));
                });
        return transactions.transactional(operation);
    }

    public Mono<FileVersionResponse> restore(UUID patientId, UUID fileId, int versionNumber, String actor) {
        Mono<FileVersionResponse> operation = cards.requireAssignedCardForUpdate(patientId, actor)
                .flatMap(card -> files.findByPatientIdAndFileIdAndVersionNumber(patientId, fileId, versionNumber)
                        .switchIfEmpty(Mono.error(notFound("File version not found")))
                        .flatMap(selected -> {
                            if (selected.isDeleted()) return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                    "A deleted version cannot be restored"));
                            return latest(patientId, fileId).flatMap(current -> decryptToTemp(selected)
                                            .flatMap(plaintext -> Mono.fromCallable(() -> prepareRestore(card, fileId,
                                                    current.getVersionNumber() + 1, plaintext.path()))
                                            .subscribeOn(Schedulers.boundedElastic())
                                            .flatMap(prepared -> storeEncrypted(card, prepared, actor, "RESTORE", versionNumber)
                                                    .doFinally(signal -> deleteOnElastic(prepared.path())))
                                            .doFinally(signal -> deleteOnElastic(plaintext.path()))));
                        }));
        return transactions.transactional(operation);
    }

    private Mono<FileVersionResponse> storeEncrypted(MedicalCard card, PreparedFile prepared,
            String actor, String action, Integer restoredFrom) {
        String objectKey = UUID.randomUUID().toString();
        AtomicBoolean objectStored = new AtomicBoolean();
        Mono<FileVersionResponse> persistence = Mono.fromCallable(() -> readCryptoMetadata(prepared.path()))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(metadata -> Mono.fromFuture(() -> s3.putObject(PutObjectRequest.builder()
                                .bucket(bucket).key(objectKey).contentType("application/octet-stream").build(),
                        AsyncRequestBody.fromFile(prepared.path())))
                        .doOnSuccess(ignored -> objectStored.set(true))
                        .thenReturn(new MedicalFileVersion(card.patientId(), prepared.fileId(), prepared.version(),
                                objectKey, metadata.encapsulation(), metadata.nonce(), false, actor)))
                .flatMap(files::insert)
                .flatMap(saved -> {
                    String details = restoredFrom == null ? "{}" : "{\"restoredFromVersion\":" + restoredFrom + "}";
                    return audit.insert(new CardAuditEvent(card.patientId(), actor, action, "FILE", prepared.fileId(),
                                    saved.getVersionNumber(), details))
                            .thenReturn(response(saved));
                });
        return persistence.onErrorResume(error -> {
            Mono<Void> cleanup = objectStored.get()
                    ? Mono.fromFuture(() -> s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(objectKey).build()))
                            .then().onErrorComplete()
                    : Mono.empty();
            return cleanup.then(Mono.error(storageFailure("Could not persist encrypted file version", error)));
        });
    }

    private PreparedFile prepareUpload(MedicalCard card, UUID fileId, int version, Path plaintext,
            String filename, String contentType) throws Exception {
        Path encrypted = tempFile("med-center-upload-", ".enc");
        try {
            writeEncrypted(encrypted, Files.newInputStream(plaintext), header(filename, contentType, Files.size(plaintext)),
                    card, fileId, version);
            return new PreparedFile(fileId, version, encrypted);
        } catch (Exception exception) { deleteQuietly(encrypted); throw exception; }
    }

    private PreparedFile prepareRestore(MedicalCard card, UUID fileId, int version, Path plaintext) throws Exception {
        Path encrypted = tempFile("med-center-restore-", ".enc");
        try {
            FileMetadata metadata = readHeader(plaintext);
            try (InputStream content = Files.newInputStream(plaintext)) {
                content.skipNBytes(metadata.contentOffset());
                writeEncrypted(encrypted, content, header(metadata.filename(), metadata.contentType(), metadata.contentLength()),
                        card, fileId, version);
            }
            return new PreparedFile(fileId, version, encrypted);
        } catch (Exception exception) { deleteQuietly(encrypted); throw exception; }
    }

    private void writeEncrypted(Path destination, InputStream content, byte[] header,
            MedicalCard card, UUID fileId, int version) throws Exception {
        PqEncryptionService.EncryptionContext context = encryption.newEncryptor(card.publicKey(), card.patientId(), fileId, version);
        try (InputStream input = content; OutputStream raw = Files.newOutputStream(destination);
                CipherOutputStream encrypted = new CipherOutputStream(raw, context.cipher())) {
            encrypted.write(header);
            input.transferTo(encrypted);
        }
        try (DataOutputStream sidecar = new DataOutputStream(Files.newOutputStream(sidecarPath(destination)))) {
            sidecar.writeInt(context.encapsulation().length);
            sidecar.write(context.encapsulation());
            sidecar.writeInt(context.nonce().length);
            sidecar.write(context.nonce());
        }
    }

    private EncryptedPayload readCryptoMetadata(Path encrypted) throws Exception {
        try (DataInputStream input = new DataInputStream(Files.newInputStream(sidecarPath(encrypted)))) {
            byte[] encapsulation = input.readNBytes(checkedLength(input.readInt(), 4_096));
            byte[] nonce = input.readNBytes(checkedLength(input.readInt(), 64));
            if (input.available() != 0 || nonce.length != 12) throw new IllegalStateException("ML-KEM sidecar is invalid");
            return new EncryptedPayload(encapsulation, nonce, new byte[0]);
        } finally { deleteQuietly(sidecarPath(encrypted)); }
    }

    private Mono<DecryptedFile> decryptToTemp(MedicalFileVersion version) {
        return Mono.fromCallable(() -> createDownloadPaths())
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(paths -> Mono.fromFuture(() -> s3.getObject(GetObjectRequest.builder()
                                .bucket(bucket).key(version.getObjectKey()).build(),
                        AsyncResponseTransformer.toFile(paths.encrypted())))
                        .then(vault.readCardPrivateKey(version.getPatientId()))
                        .flatMap(privateKey -> Mono.fromCallable(() -> decryptDownloadedFile(version, paths, privateKey))
                                .subscribeOn(Schedulers.boundedElastic())
                                .doFinally(signal -> Arrays.fill(privateKey, (byte) 0)))
                        .doFinally(signal -> deleteOnElastic(paths.encrypted()))
                        .onErrorResume(error -> {
                            deleteOnElastic(paths.plaintext());
                            return Mono.error(storageFailure("Could not decrypt file from object storage", error));
                        }));
    }

    private DecryptedFile decryptDownloadedFile(MedicalFileVersion version, PathPair paths, byte[] privateKey) throws Exception {
        Cipher cipher = encryption.newDecryptor(privateKey,
                new EncryptedPayload(version.getEncapsulation(), version.getNonce(), new byte[0]),
                version.getPatientId(), version.getFileId(), version.getVersionNumber());
        try (InputStream input = new CipherInputStream(Files.newInputStream(paths.encrypted()), cipher);
                OutputStream output = Files.newOutputStream(paths.plaintext())) {
            input.transferTo(output);
        }
        FileMetadata metadata = readHeader(paths.plaintext());
        return new DecryptedFile(paths.plaintext(), metadata.filename(), metadata.contentType(),
                metadata.contentOffset(), metadata.contentLength());
    }

    private byte[] header(String filename, String contentType, long length) throws Exception {
        byte[] name = filename.getBytes(StandardCharsets.UTF_8);
        byte[] mime = contentType.getBytes(StandardCharsets.UTF_8);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(name.length + mime.length + 16);
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(name.length); output.write(name); output.writeInt(mime.length); output.write(mime); output.writeLong(length);
        }
        return bytes.toByteArray();
    }

    private FileMetadata readHeader(Path plaintext) throws Exception {
        try (DataInputStream input = new DataInputStream(Files.newInputStream(plaintext))) {
            int nameLength = checkedLength(input.readInt(), 32_768);
            String filename = new String(input.readNBytes(nameLength), StandardCharsets.UTF_8);
            int mimeLength = checkedLength(input.readInt(), 4_096);
            String contentType = new String(input.readNBytes(mimeLength), StandardCharsets.UTF_8);
            long contentLength = input.readLong();
            long contentOffset = 4L + nameLength + 4L + mimeLength + 8L;
            if (contentLength < 0 || Files.size(plaintext) - contentOffset != contentLength)
                throw new IllegalArgumentException("File envelope length does not match content");
            return new FileMetadata(filename, contentType, contentOffset, contentLength);
        }
    }

    private int checkedLength(int length, int maxLength) {
        if (length < 0 || length > maxLength) throw new IllegalArgumentException("File metadata length is invalid");
        return length;
    }
    private Mono<MedicalFileVersion> latest(UUID patientId, UUID fileId) {
        return files.findTopByPatientIdAndFileIdOrderByVersionNumberDesc(patientId, fileId)
                .switchIfEmpty(Mono.error(notFound("Medical file not found")));
    }
    private FileVersionResponse response(MedicalFileVersion file) {
        return new FileVersionResponse(file.getFileId(), file.getVersionNumber(), file.isDeleted(), file.getActorSub(), file.getCreatedAt());
    }
    private String contentType(FilePart file) {
        MediaType type = file.headers().getContentType();
        return type == null ? "application/octet-stream" : type.toString();
    }
    private Path sidecarPath(Path path) { return path.resolveSibling(path.getFileName() + ".meta"); }
    private Path tempFile(String prefix, String suffix) {
        try { return Files.createTempFile(prefix, suffix, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.util.EnumSet.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                        java.nio.file.attribute.PosixFilePermission.OWNER_WRITE))); }
        catch (UnsupportedOperationException | IllegalArgumentException unsupported) {
            try { return Files.createTempFile(prefix, suffix); }
            catch (Exception exception) { throw new IllegalStateException("Could not create temporary file", exception); }
        } catch (Exception exception) { throw new IllegalStateException("Could not create temporary file", exception); }
    }
    private PathPair createDownloadPaths() {
        Path encrypted = tempFile("med-center-download-", ".enc");
        try { return new PathPair(encrypted, tempFile("med-center-download-", ".plain")); }
        catch (RuntimeException error) { deleteQuietly(encrypted); throw error; }
    }
    private void deleteQuietly(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); } catch (Exception ignored) { }
        try { Files.deleteIfExists(sidecarPath(path)); } catch (Exception ignored) { }
    }
    private void deleteOnElastic(Path path) {
        if (path != null) Schedulers.boundedElastic().schedule(() -> deleteQuietly(path));
    }
    private RuntimeException storageFailure(String message, Throwable cause) {
        if (cause instanceof ResponseStatusException status) return status;
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
    }
    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
    public record DecryptedFile(Path path, String filename, String contentType, long contentOffset, long length) { }
    private record FileMetadata(String filename, String contentType, long contentOffset, long contentLength) { }
    private record PreparedFile(UUID fileId, int version, Path path) { }
    private record PathPair(Path encrypted, Path plaintext) { }
}
