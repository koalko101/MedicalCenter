package com.medical.trustedapp.api;

import java.util.List;

public record DoctorPublicProfile(
        Long id,
        String displayName,
        String specialization,
        String biography,
        String photoUrl,
        String publicEmail,
        String publicPhone,
        String officeAddress,
        Integer experienceYears,
        List<DoctorServiceInput> services,
        List<DoctorCredentialInput> credentials) {
}
