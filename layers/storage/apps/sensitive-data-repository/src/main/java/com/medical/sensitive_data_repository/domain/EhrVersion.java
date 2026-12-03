package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

public record EhrVersion(UUID id, UUID patientId, int versionNumber, byte[] encapsulation,
        byte[] nonce, byte[] ciphertext, String changeSummary, String actorSub, Instant createdAt) {
    public EhrVersion { encapsulation = encapsulation.clone(); nonce = nonce.clone(); ciphertext = ciphertext.clone(); }
    public EhrVersion(UUID patientId, int versionNumber, byte[] encapsulation, byte[] nonce,
            byte[] ciphertext, String changeSummary, String actorSub) {
        this(UUID.randomUUID(), patientId, versionNumber, encapsulation, nonce, ciphertext,
                changeSummary, actorSub, Instant.now());
    }
    @Override public byte[] encapsulation() { return encapsulation.clone(); }
    @Override public byte[] nonce() { return nonce.clone(); }
    @Override public byte[] ciphertext() { return ciphertext.clone(); }
    public UUID getId() { return id; }
    public UUID getPatientId() { return patientId; }
    public int getVersionNumber() { return versionNumber; }
    public byte[] getEncapsulation() { return encapsulation(); }
    public byte[] getNonce() { return nonce(); }
    public byte[] getCiphertext() { return ciphertext(); }
    public String getChangeSummary() { return changeSummary; }
    public String getActorSub() { return actorSub; }
    public Instant getCreatedAt() { return createdAt; }
}
