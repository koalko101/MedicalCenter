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
@Table(name = "card_audit_events")
public class CardAuditEvent {
    @Id
    private UUID id;
    @Column(name = "patient_id", nullable = false)
    private UUID patientId;
    @Column(name = "actor_sub", nullable = false, length = 128)
    private String actorSub;
    @Column(nullable = false, length = 32)
    private String action;
    @Column(name = "resource_type", nullable = false, length = 32)
    private String resourceType;
    @Column(name = "resource_id")
    private UUID resourceId;
    @Column(name = "version_number")
    private Integer versionNumber;
    @Column(nullable = false, columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String details;
    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected CardAuditEvent() { }

    public CardAuditEvent(UUID patientId, String actorSub, String action, String resourceType,
            UUID resourceId, Integer versionNumber, String details) {
        this.id = UUID.randomUUID();
        this.patientId = patientId;
        this.actorSub = actorSub;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.versionNumber = versionNumber;
        this.details = details;
        this.occurredAt = Instant.now();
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
