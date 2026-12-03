package com.medical.gateway.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record RegistrarBookTicketRequest(@NotBlank String patientSubject, @NotBlank String doctorId,
        @NotNull Instant appointmentAt) { }
