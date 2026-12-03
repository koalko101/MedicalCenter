package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "medical_file_versions")
public class MedicalFileVersion {
    @Id
    private UUID id;
    @Column(name = "patient_id", nullable = false)
    private UUID patientId;
    @Column(name = "file_id", nullable = false)
    private UUID fileId;
    @Column(name = "version_number", nullable = false)
    private int versionNumber;
    @Column(name = "object_key", length = 128)
    private String objectKey;
    @Column(name = "kem_encapsulation", columnDefinition = "bytea")
    private byte[] encapsulation;
    @Column(name = "gcm_nonce", columnDefinition = "bytea")
    private byte[] nonce;
    @Column(nullable = false)
    private boolean deleted;
    @Column(name = "actor_sub", nullable = false, length = 128)
    private String actorSub;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected MedicalFileVersion() { }

    public MedicalFileVersion(UUID patientId, UUID fileId, int versionNumber, String objectKey,
            byte[] encapsulation, byte[] nonce, boolean deleted, String actorSub) {
        this.id = UUID.randomUUID();
        this.patientId = patientId;
        this.fileId = fileId;
        this.versionNumber = versionNumber;
        this.objectKey = objectKey;
        this.encapsulation = encapsulation == null ? null : encapsulation.clone();
        this.nonce = nonce == null ? null : nonce.clone();
        this.deleted = deleted;
        this.actorSub = actorSub;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getPatientId() { return patientId; }
    public UUID getFileId() { return fileId; }
    public int getVersionNumber() { return versionNumber; }
    public String getObjectKey() { return objectKey; }
    public byte[] getEncapsulation() { return encapsulation == null ? null : encapsulation.clone(); }
    public byte[] getNonce() { return nonce == null ? null : nonce.clone(); }
    public boolean isDeleted() { return deleted; }
    public String getActorSub() { return actorSub; }
    public Instant getCreatedAt() { return createdAt; }
}
