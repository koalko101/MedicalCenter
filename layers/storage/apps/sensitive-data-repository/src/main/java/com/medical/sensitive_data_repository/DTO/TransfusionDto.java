package com.medical.sensitive_data_repository.DTO;

import java.time.LocalDate;

public record TransfusionDto(LocalDate occurredAt, String bloodOrComponent, String reaction, String notes) {}

