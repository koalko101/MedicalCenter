package com.medical.sensitive_data_repository.files;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.time.Duration;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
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

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.core.sync.ResponseTransformer;

@Service
public class MedicalFileService {
    private final MedicalCardService cards;
    private final MedicalFileVersionRepository files;
    private final CardAuditEventRepository audit;
    private final PqEncryptionService encryption;
    private final VaultKeyStore vault;
    private final S3Client s3;
    private final String bucket;

    public MedicalFileService(MedicalCardService cards, MedicalFileVersionRepository files,
            CardAuditEventRepository audit, PqEncryptionService encryption, VaultKeyStore vault,
            S3Client s3, @Value("${app.s3.bucket}") String bucket) {
        this.cards = cards;
        this.files = files;
        this.audit = audit;
        this.encryption = encryption;
        this.vault = vault;
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Transactional
    public FileVersionResponse upload(UUID patientId, MultipartFile upload, String actor) {
        MedicalCard card = cards.requireAssignedCardForUpdate(patientId, actor);
        UUID fileId = UUID.randomUUID();
        Path encrypted = tempFile("med-center-upload-", ".enc");
        try {
            String filename = upload.getOriginalFilename() == null ? "file" : upload.getOriginalFilename();
            String contentType = upload.getContentType() == null ? "application/octet-stream" : upload.getContentType();
            writeEncrypted(encrypted, upload.getInputStream(), header(filename, contentType, upload.getSize()),
                    card, fileId, 1);
            return putNewVersion(card, fileId, 1, encrypted, actor, "UPLOAD", null);
        } catch (Exception exception) {
            throw storageFailure("Could not encrypt or store uploaded file", exception);
        } finally {
            deleteQuietly(encrypted);
        }
    }

    @Transactional
    public DecryptedFile download(UUID patientId, UUID fileId, String actor) {
        cards.requireAssignedCard(patientId, actor);
        MedicalFileVersion latest = latest(patientId, fileId);
        if (latest.isDeleted()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical file not found");
        Path plaintext = decryptToTemp(latest);
        try {
            FileMetadata metadata = readHeader(plaintext);
            audit.save(new CardAuditEvent(patientId, actor, "READ", "FILE", fileId,
                    latest.getVersionNumber(), "{}"));
            return new DecryptedFile(plaintext, metadata.filename(), metadata.contentType(),
                    metadata.contentOffset(), metadata.contentLength());
        } catch (Exception exception) {
            deleteQuietly(plaintext);
            throw storageFailure("Could not read encrypted file metadata", exception);
        }
    }

    @Transactional(readOnly = true)
    public List<FileVersionResponse> activeFiles(UUID patientId, String actor) {
        cards.requireAssignedCard(patientId, actor);
        return files.findActiveFiles(patientId).stream().map(this::response).toList();
    }

    @Transactional(readOnly = true)
    public List<FileVersionResponse> history(UUID patientId, UUID fileId, String actor) {
        cards.requireAssignedCard(patientId, actor);
        return files.findAllByPatientIdAndFileIdOrderByVersionNumberDesc(patientId, fileId).stream()
                .map(this::response).toList();
    }

    @Transactional
    public FileVersionResponse delete(UUID patientId, UUID fileId, String actor) {
        cards.requireAssignedCardForUpdate(patientId, actor);
        MedicalFileVersion current = latest(patientId, fileId);
        if (current.isDeleted()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical file not found");
        MedicalFileVersion tombstone = files.saveAndFlush(new MedicalFileVersion(patientId, fileId,
                current.getVersionNumber() + 1, null, null, null, true, actor));
        audit.save(new CardAuditEvent(patientId, actor, "DELETE", "FILE", fileId,
                tombstone.getVersionNumber(), "{}"));
        return response(tombstone);
    }

    @Transactional
    public FileVersionResponse restore(UUID patientId, UUID fileId, int versionNumber, String actor) {
        MedicalCard card = cards.requireAssignedCardForUpdate(patientId, actor);
        MedicalFileVersion selected = files.findByPatientIdAndFileIdAndVersionNumber(patientId, fileId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File version not found"));
        if (selected.isDeleted()) throw new ResponseStatusException(HttpStatus.CONFLICT, "A deleted version cannot be restored");
        Path plaintext = decryptToTemp(selected);
        Path encrypted = tempFile("med-center-restore-", ".enc");
        try {
            FileMetadata metadata = readHeader(plaintext);
            try (InputStream content = Files.newInputStream(plaintext)) {
                content.skipNBytes(metadata.contentOffset());
                int nextVersion = latest(patientId, fileId).getVersionNumber() + 1;
                writeEncrypted(encrypted, content,
                        header(metadata.filename(), metadata.contentType(), metadata.contentLength()),
                        card, fileId, nextVersion);
                return putNewVersion(card, fileId, nextVersion, encrypted, actor, "RESTORE", versionNumber);
            }
        } catch (Exception exception) {
            throw storageFailure("Could not restore file version", exception);
        } finally {
            deleteQuietly(plaintext);
            deleteQuietly(encrypted);
        }
    }

    private FileVersionResponse putNewVersion(MedicalCard card, UUID fileId, int version,
            Path encrypted, String actor, String action, Integer restoredFrom) {
        String objectKey = UUID.randomUUID().toString();
        try {
            EncryptedPayload payload = readCryptoMetadata(encrypted);
            s3.putObject(PutObjectRequest.builder().bucket(bucket).key(objectKey)
                    .contentType("application/octet-stream")
                    .overrideConfiguration(config -> config
                            .apiCallAttemptTimeout(Duration.ofMinutes(15))
                            .apiCallTimeout(Duration.ofHours(1)))
                    .build(), RequestBody.fromFile(encrypted));
            MedicalFileVersion saved = files.saveAndFlush(new MedicalFileVersion(card.getPatientId(), fileId,
                    version, objectKey, payload.encapsulation(), payload.nonce(), false, actor));
            String details = restoredFrom == null ? "{}" : "{\"restoredFromVersion\":" + restoredFrom + "}";
            audit.save(new CardAuditEvent(card.getPatientId(), actor, action, "FILE", fileId, version, details));
            return response(saved);
        } catch (Exception exception) {
            throw storageFailure("Could not persist encrypted file version", exception);
        }
    }

    private void writeEncrypted(Path destination, InputStream content, byte[] header,
            MedicalCard card, UUID fileId, int version) throws Exception {
        PqEncryptionService.EncryptionContext context = encryption.newEncryptor(card.getPublicKey(),
                card.getPatientId(), fileId, version);
        try (InputStream input = content;
                OutputStream raw = Files.newOutputStream(destination);
                CipherOutputStream encrypted = new CipherOutputStream(raw, context.cipher())) {
            encrypted.write(header);
            input.transferTo(encrypted);
        }
        // The small sidecar contains only the KEM encapsulation and nonce; neither is secret.
        try (DataOutputStream sidecar = new DataOutputStream(Files.newOutputStream(sidecarPath(destination)))) {
            sidecar.writeInt(context.encapsulation().length);
            sidecar.write(context.encapsulation());
            sidecar.writeInt(context.nonce().length);
            sidecar.write(context.nonce());
        }
    }

    private EncryptedPayload readCryptoMetadata(Path encrypted) throws Exception {
        Path sidecar = sidecarPath(encrypted);
        byte[] encapsulation;
        byte[] nonce;
        try (DataInputStream input = new DataInputStream(Files.newInputStream(sidecar))) {
            encapsulation = input.readNBytes(checkedLength(input.readInt(), 4_096));
            nonce = input.readNBytes(checkedLength(input.readInt(), 64));
            if (input.available() != 0 || nonce.length != 12) throw new IllegalStateException("ML-KEM sidecar is invalid");
        }
        deleteQuietly(sidecar);
        return new EncryptedPayload(encapsulation, nonce, new byte[0]);
    }

    private Path decryptToTemp(MedicalFileVersion version) {
        Path encrypted = tempFile("med-center-download-", ".enc");
        Path plaintext = tempFile("med-center-download-", ".plain");
        byte[] privateKey = null;
        try {
            s3.getObject(GetObjectRequest.builder().bucket(bucket).key(version.getObjectKey())
                            .overrideConfiguration(config -> config
                                    .apiCallAttemptTimeout(Duration.ofMinutes(15))
                                    .apiCallTimeout(Duration.ofHours(1)))
                            .build(),
                    ResponseTransformer.toFile(encrypted));
            privateKey = vault.readCardPrivateKey(version.getPatientId());
            Cipher cipher = encryption.newDecryptor(privateKey,
                    new EncryptedPayload(version.getEncapsulation(), version.getNonce(), new byte[0]),
                    version.getPatientId(), version.getFileId(), version.getVersionNumber());
            try (InputStream input = new CipherInputStream(Files.newInputStream(encrypted), cipher);
                    OutputStream output = Files.newOutputStream(plaintext)) {
                input.transferTo(output);
            }
            return plaintext;
        } catch (Exception exception) {
            deleteQuietly(plaintext);
            throw storageFailure("Could not decrypt file from object storage", exception);
        } finally {
            deleteQuietly(encrypted);
            if (privateKey != null) java.util.Arrays.fill(privateKey, (byte) 0);
        }
    }

    private byte[] header(String filename, String contentType, long length) throws Exception {
        byte[] name = filename.getBytes(StandardCharsets.UTF_8);
        byte[] mime = contentType.getBytes(StandardCharsets.UTF_8);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(name.length + mime.length + 16);
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(name.length); output.write(name);
            output.writeInt(mime.length); output.write(mime);
            output.writeLong(length);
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
            if (contentLength < 0 || Files.size(plaintext) - contentOffset != contentLength) {
                throw new IllegalArgumentException("File envelope length does not match content");
            }
            return new FileMetadata(filename, contentType, contentOffset, contentLength);
        }
    }

    private int checkedLength(int length, int maxLength) {
        if (length < 0 || length > maxLength) throw new IllegalArgumentException("File metadata length is invalid");
        return length;
    }

    private Path sidecarPath(Path path) { return path.resolveSibling(path.getFileName() + ".meta"); }
    private Path tempFile(String prefix, String suffix) {
        try {
            return Files.createTempFile(prefix, suffix,
                    java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                            java.util.EnumSet.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                                    java.nio.file.attribute.PosixFilePermission.OWNER_WRITE)));
        } catch (UnsupportedOperationException | IllegalArgumentException unsupported) {
            try { return Files.createTempFile(prefix, suffix); }
            catch (Exception exception) { throw new IllegalStateException("Could not create temporary file", exception); }
        }
        catch (Exception exception) { throw new IllegalStateException("Could not create temporary file", exception); }
    }
    private void deleteQuietly(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); } catch (Exception ignored) { }
        try { Files.deleteIfExists(sidecarPath(path)); } catch (Exception ignored) { }
    }
    private RuntimeException storageFailure(String message, Exception cause) {
        if (cause instanceof ResponseStatusException status) return status;
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
    }
    private MedicalFileVersion latest(UUID patientId, UUID fileId) {
        return files.findTopByPatientIdAndFileIdOrderByVersionNumberDesc(patientId, fileId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical file not found"));
    }
    private FileVersionResponse response(MedicalFileVersion file) {
        return new FileVersionResponse(file.getFileId(), file.getVersionNumber(), file.isDeleted(),
                file.getActorSub(), file.getCreatedAt());
    }

    public record DecryptedFile(Path path, String filename, String contentType, long contentOffset, long length) { }
    private record FileMetadata(String filename, String contentType, long contentOffset, long contentLength) { }
}
