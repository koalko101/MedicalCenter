package com.medical.sensitive_data_repository.DTO;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record VitalSignsDto(LocalDateTime measuredAt, BigDecimal heightCm, BigDecimal weightKg, BigDecimal systolicBloodPressure, BigDecimal diastolicBloodPressure, Integer pulsePerMinute, BigDecimal bodyTemperatureCelsius, String otherMeasurements) {}

