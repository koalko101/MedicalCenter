package com.medical.sensitive_data_repository.DTO;

import java.time.Instant;
import java.util.List;

public record PatientSummaryDto(List<EncounterSummaryDto> encounters, String currentObservationStatus, String currentCareStatus, Instant updatedAt) {
    public PatientSummaryDto {
        encounters = DtoLists.immutable(encounters);
    }
}

