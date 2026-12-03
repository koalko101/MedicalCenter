package com.medical.sensitive_data_repository.api;

import java.time.Instant;
import java.util.UUID;

public record AuditEventResponse(UUID eventId, String actorSubject, String action,
        String resourceType, UUID resourceId, Integer version, String details, Instant occurredAt) { }
