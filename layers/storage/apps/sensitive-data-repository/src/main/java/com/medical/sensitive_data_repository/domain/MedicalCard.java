package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

public record MedicalCard(UUID patientId, String assignedDoctorSub, byte[] publicKey,
        int currentEhrVersion, Instant createdAt, long rowVersion) {
    public MedicalCard { publicKey = publicKey.clone(); }
    public MedicalCard(UUID patientId, String assignedDoctorSub, byte[] publicKey) {
        this(patientId, assignedDoctorSub, publicKey, 0, Instant.now(), 0);
    }
    @Override public byte[] publicKey() { return publicKey.clone(); }
    public UUID getPatientId() { return patientId; }
    public String getAssignedDoctorSub() { return assignedDoctorSub; }
    public byte[] getPublicKey() { return publicKey(); }
    public int getCurrentEhrVersion() { return currentEhrVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public int nextEhrVersion() { return currentEhrVersion + 1; }
}
