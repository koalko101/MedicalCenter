package com.medical.sensitive_data_repository.DTO;

import java.util.List;

public record PatientRepresentativeDto(PersonNameDto name, String identificationNumber, String relationship, String authorityBasis, List<ContactDto> contacts) {
    public PatientRepresentativeDto {
        contacts = DtoLists.immutable(contacts);
    }
}

