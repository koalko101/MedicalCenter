package com.medical.sensitive_data_repository.api;

import java.time.Instant;
import java.util.UUID;

public record AssignedCardResponse(UUID patientId, int currentEhrVersion, Instant assignedAt) { }
