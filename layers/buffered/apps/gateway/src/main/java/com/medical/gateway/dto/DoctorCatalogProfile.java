package com.medical.gateway.dto;

import java.util.List;

public record DoctorCatalogProfile(
        Long id,
        String displayName,
        String specialization,
        String biography,
        String photoUrl,
        String publicEmail,
        String publicPhone,
        String officeAddress,
        Integer experienceYears,
        List<Service> services,
        List<Credential> credentials) {

    public record Service(String name, String description, String price) { }
    public record Credential(String title, String institution, int issueYear, String documentUrl) { }
}
