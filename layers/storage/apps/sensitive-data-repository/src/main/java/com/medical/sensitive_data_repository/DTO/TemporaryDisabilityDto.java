package com.medical.sensitive_data_repository.DTO;

import java.time.LocalDate;
import java.util.UUID;

public record TemporaryDisabilityDto(UUID id, String documentType, String documentSeries, String documentNumber, String disabilityType, String diagnosisCode, String diagnosisName, LocalDate startedAt, LocalDate endedAt, MedicalWorkerDto issuedBy, MedicalDocumentReferenceDto sourceDocument) {}

