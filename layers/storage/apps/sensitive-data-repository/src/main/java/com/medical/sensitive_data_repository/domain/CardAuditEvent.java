package com.medical.sensitive_data_repository.domain;

import java.time.Instant;
import java.util.UUID;

public record CardAuditEvent(UUID id, UUID patientId, String actorSub, String action,
        String resourceType, UUID resourceId, Integer versionNumber, String details, Instant occurredAt) {
    public CardAuditEvent(UUID patientId, String actorSub, String action, String resourceType,
            UUID resourceId, Integer versionNumber, String details) {
        this(UUID.randomUUID(), patientId, actorSub, action, resourceType, resourceId,
                versionNumber, details, Instant.now());
    }
    public UUID getId() { return id; }
    public UUID getPatientId() { return patientId; }
    public String getActorSub() { return actorSub; }
    public String getAction() { return action; }
    public String getResourceType() { return resourceType; }
    public UUID getResourceId() { return resourceId; }
    public Integer getVersionNumber() { return versionNumber; }
    public String getDetails() { return details; }
    public Instant getOccurredAt() { return occurredAt; }
}
