package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ehr_versions")
public class EhrVersion {
    @Id
    private UUID id;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "kem_encapsulation", nullable = false, columnDefinition = "bytea")
    private byte[] encapsulation;

    @Column(name = "gcm_nonce", nullable = false, columnDefinition = "bytea")
    private byte[] nonce;

    @Column(nullable = false, columnDefinition = "bytea")
    private byte[] ciphertext;

    @Column(name = "change_summary", nullable = false, columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String changeSummary;

    @Column(name = "actor_sub", nullable = false, length = 128)
    private String actorSub;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected EhrVersion() { }

    public EhrVersion(UUID patientId, int versionNumber, byte[] encapsulation, byte[] nonce,
            byte[] ciphertext, String changeSummary, String actorSub) {
        this.id = UUID.randomUUID();
        this.patientId = patientId;
        this.versionNumber = versionNumber;
        this.encapsulation = encapsulation.clone();
        this.nonce = nonce.clone();
        this.ciphertext = ciphertext.clone();
        this.changeSummary = changeSummary;
        this.actorSub = actorSub;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getPatientId() { return patientId; }
    public int getVersionNumber() { return versionNumber; }
    public byte[] getEncapsulation() { return encapsulation.clone(); }
    public byte[] getNonce() { return nonce.clone(); }
    public byte[] getCiphertext() { return ciphertext.clone(); }
    public String getChangeSummary() { return changeSummary; }
    public String getActorSub() { return actorSub; }
    public Instant getCreatedAt() { return createdAt; }
}
