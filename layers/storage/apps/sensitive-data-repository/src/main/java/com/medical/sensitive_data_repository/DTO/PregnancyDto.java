package com.medical.sensitive_data_repository.DTO;

import java.time.LocalDate;

public record PregnancyDto(LocalDate startedAt, LocalDate endedAt, String outcome, String course, String complications) {}

