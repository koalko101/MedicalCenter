package com.medical.sensitive_data_repository.api;

import java.nio.channels.AsynchronousFileChannel;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.codec.multipart.FilePart;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import com.medical.sensitive_data_repository.files.MedicalFileService;

@RestController
@RequestMapping("/api/v1/cards/{patientId}/files")
public class MedicalFileController {
    private final MedicalFileService files;

    public MedicalFileController(MedicalFileService files) { this.files = files; }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<ResponseEntity<FileVersionResponse>> upload(@PathVariable UUID patientId,
            @RequestPart("file") FilePart file, @AuthenticationPrincipal Jwt jwt) {
        return files.upload(patientId, file, jwt.getSubject()).map(body -> ResponseEntity.status(HttpStatus.CREATED).body(body));
    }

    @GetMapping
    public Mono<List<FileVersionResponse>> list(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return files.activeFiles(patientId, jwt.getSubject());
    }

    @GetMapping("/{fileId}")
    public Mono<ResponseEntity<Flux<DataBuffer>>> download(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @AuthenticationPrincipal Jwt jwt) {
        return files.download(patientId, fileId, jwt.getSubject()).map(this::response);
    }

    @GetMapping("/{fileId}/versions/{version}")
    public Mono<ResponseEntity<Flux<DataBuffer>>> downloadVersion(@PathVariable UUID patientId,
            @PathVariable UUID fileId, @PathVariable int version, @AuthenticationPrincipal Jwt jwt) {
        return files.downloadVersion(patientId, fileId, version, jwt.getSubject()).map(this::response);
    }

    @GetMapping("/{fileId}/versions")
    public Mono<List<FileVersionResponse>> history(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @AuthenticationPrincipal Jwt jwt) {
        return files.history(patientId, fileId, jwt.getSubject());
    }

    @DeleteMapping("/{fileId}")
    public Mono<FileVersionResponse> delete(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @AuthenticationPrincipal Jwt jwt) {
        return files.delete(patientId, fileId, jwt.getSubject());
    }

    @PostMapping("/{fileId}/restore/{version}")
    public Mono<FileVersionResponse> restore(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @PathVariable int version, @AuthenticationPrincipal Jwt jwt) {
        return files.restore(patientId, fileId, version, jwt.getSubject());
    }

    private ResponseEntity<Flux<DataBuffer>> response(MedicalFileService.DecryptedFile file) {
        MediaType type;
        try { type = MediaType.parseMediaType(file.contentType()); }
        catch (RuntimeException invalid) { type = MediaType.APPLICATION_OCTET_STREAM; }
        ContentDisposition disposition = ContentDisposition.attachment().filename(file.filename(), java.nio.charset.StandardCharsets.UTF_8).build();
        Flux<DataBuffer> body = DataBufferUtils.readAsynchronousFileChannel(
                        () -> AsynchronousFileChannel.open(file.path(), StandardOpenOption.READ),
                        file.contentOffset(), DefaultDataBufferFactory.sharedInstance, 64 * 1024)
                .doFinally(signal -> Schedulers.boundedElastic().schedule(() -> {
                    try { java.nio.file.Files.deleteIfExists(file.path()); } catch (java.io.IOException ignored) { }
                }));
        return ResponseEntity.ok().contentType(type).contentLength(file.length())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).body(body);
    }
}
