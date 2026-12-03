package com.medical.sensitive_data_repository.api;

import java.time.Instant;
import java.util.UUID;

public record FileVersionResponse(UUID fileId, int version, boolean deleted,
        String actorSubject, Instant changedAt) { }
