package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "medical_cards")
public class MedicalCard {
    @Id
    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "assigned_doctor_sub", nullable = false, length = 128)
    private String assignedDoctorSub;

    @Column(name = "mlkem_public_key", nullable = false, columnDefinition = "bytea")
    private byte[] publicKey;

    @Column(name = "current_ehr_version", nullable = false)
    private int currentEhrVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    protected MedicalCard() { }

    public MedicalCard(UUID patientId, String assignedDoctorSub, byte[] publicKey) {
        this.patientId = patientId;
        this.assignedDoctorSub = assignedDoctorSub;
        this.publicKey = publicKey.clone();
        this.createdAt = Instant.now();
    }

    public UUID getPatientId() { return patientId; }
    public String getAssignedDoctorSub() { return assignedDoctorSub; }
    public byte[] getPublicKey() { return publicKey.clone(); }
    public int getCurrentEhrVersion() { return currentEhrVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public int nextEhrVersion() { return ++currentEhrVersion; }
}
