package com.medical.sensitive_data_repository.DTO;

import java.util.List;

public record TransfusionHistoryDto(String bloodGroup, String rhFactor, List<TransfusionDto> transfusions) {
    public TransfusionHistoryDto {
        transfusions = DtoLists.immutable(transfusions);
    }
}

