package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

public record MedicalFileVersion(UUID id, UUID patientId, UUID fileId, int versionNumber,
        String objectKey, byte[] encapsulation, byte[] nonce, boolean deleted,
        String actorSub, Instant createdAt) {
    public MedicalFileVersion { encapsulation = encapsulation == null ? null : encapsulation.clone(); nonce = nonce == null ? null : nonce.clone(); }
    public MedicalFileVersion(UUID patientId, UUID fileId, int versionNumber, String objectKey,
            byte[] encapsulation, byte[] nonce, boolean deleted, String actorSub) {
        this(UUID.randomUUID(), patientId, fileId, versionNumber, objectKey, encapsulation,
                nonce, deleted, actorSub, Instant.now());
    }
    @Override public byte[] encapsulation() { return encapsulation == null ? null : encapsulation.clone(); }
    @Override public byte[] nonce() { return nonce == null ? null : nonce.clone(); }
    public UUID getId() { return id; }
    public UUID getPatientId() { return patientId; }
    public UUID getFileId() { return fileId; }
    public int getVersionNumber() { return versionNumber; }
    public String getObjectKey() { return objectKey; }
    public byte[] getEncapsulation() { return encapsulation(); }
    public byte[] getNonce() { return nonce(); }
    public boolean isDeleted() { return deleted; }
    public String getActorSub() { return actorSub; }
    public Instant getCreatedAt() { return createdAt; }
}
