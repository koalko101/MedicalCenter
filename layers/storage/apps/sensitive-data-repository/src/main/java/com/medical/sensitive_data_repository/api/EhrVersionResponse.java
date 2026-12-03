package com.medical.sensitive_data_repository.api;

import java.time.Instant;
import java.util.UUID;

public record EhrVersionResponse(UUID patientId, int version, String actorSubject,
        String changeSummary, Instant changedAt) { }
