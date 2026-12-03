package com.medical.sensitive_data_repository.api;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.medical.sensitive_data_repository.files.MedicalFileService;

@RestController
@RequestMapping("/api/v1/cards/{patientId}/files")
public class MedicalFileController {
    private final MedicalFileService files;

    public MedicalFileController(MedicalFileService files) { this.files = files; }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileVersionResponse> upload(@PathVariable UUID patientId,
            @RequestPart("file") MultipartFile file, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(files.upload(patientId, file, jwt.getSubject()));
    }

    @GetMapping
    public List<FileVersionResponse> list(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return files.activeFiles(patientId, jwt.getSubject());
    }

    @GetMapping("/{fileId}")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @AuthenticationPrincipal Jwt jwt) {
        MedicalFileService.DecryptedFile file = files.download(patientId, fileId, jwt.getSubject());
        MediaType type;
        try { type = MediaType.parseMediaType(file.contentType()); }
        catch (RuntimeException invalid) { type = MediaType.APPLICATION_OCTET_STREAM; }
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.UTF_8).build();
        StreamingResponseBody body = output -> {
            try (InputStream input = Files.newInputStream(file.path())) {
                input.skipNBytes(file.contentOffset());
                input.transferTo(output);
            } finally {
                Files.deleteIfExists(file.path());
            }
        };
        return ResponseEntity.ok().contentType(type).contentLength(file.length())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).body(body);
    }

    @GetMapping("/{fileId}/versions")
    public List<FileVersionResponse> history(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @AuthenticationPrincipal Jwt jwt) {
        return files.history(patientId, fileId, jwt.getSubject());
    }

    @DeleteMapping("/{fileId}")
    public FileVersionResponse delete(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @AuthenticationPrincipal Jwt jwt) {
        return files.delete(patientId, fileId, jwt.getSubject());
    }

    @PostMapping("/{fileId}/restore/{version}")
    public FileVersionResponse restore(@PathVariable UUID patientId, @PathVariable UUID fileId,
            @PathVariable int version, @AuthenticationPrincipal Jwt jwt) {
        return files.restore(patientId, fileId, version, jwt.getSubject());
    }
}
