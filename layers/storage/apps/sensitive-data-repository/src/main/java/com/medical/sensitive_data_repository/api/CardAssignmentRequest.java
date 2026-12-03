package com.medical.sensitive_data_repository.api;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CardAssignmentRequest(@NotNull UUID patientId,
        @NotBlank @Size(max = 128) String doctorSubject) { }
