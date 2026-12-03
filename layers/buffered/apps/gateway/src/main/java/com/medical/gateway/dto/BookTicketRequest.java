package com.medical.gateway.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BookTicketRequest(@NotBlank String doctorId, @NotNull Instant appointmentAt) { }
