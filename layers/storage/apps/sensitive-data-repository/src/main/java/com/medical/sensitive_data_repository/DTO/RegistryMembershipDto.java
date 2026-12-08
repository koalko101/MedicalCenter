package com.medical.sensitive_data_repository.DTO;

import java.time.LocalDate;
import java.util.UUID;

public record RegistryMembershipDto(UUID id, String registryCode, String registryName, LocalDate includedAt, LocalDate changedAt, LocalDate excludedAt, String changeDescription, MedicalDocumentReferenceDto sourceDocument) {}

