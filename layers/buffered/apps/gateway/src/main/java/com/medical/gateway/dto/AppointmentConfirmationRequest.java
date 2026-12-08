package com.medical.gateway.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;

public record AppointmentConfirmationRequest(@NotNull Instant appointmentAt) { }
