package com.medical.sensitive_data_repository.api;

import java.time.Instant;
import java.util.UUID;

public record CardAssignmentResponse(UUID patientId, String assignedDoctorSubject, Instant createdAt,
        String encryptionAlgorithm) { }
