package com.medical.trustedapp.doctor;

public record PublicDoctorData(
        Long id,
        String firstName,
        String lastName,
        String specialization,
        String biography,
        String photoUrl,
        String publicEmail,
        String publicPhone,
        String officeAddress,
        Integer experienceYears,
        String servicesJson,
        String credentialsJson) {
}
