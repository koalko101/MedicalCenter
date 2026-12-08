package com.medical.sensitive_data_repository.DTO;

import java.time.LocalDateTime;
import java.util.UUID;

public record SurgicalInterventionDto(UUID id, String interventionName, LocalDateTime performedAt, String organizationName, String surgeonName, String diagnosis, String outcome, String complications, MedicalDocumentReferenceDto sourceDocument) {}

