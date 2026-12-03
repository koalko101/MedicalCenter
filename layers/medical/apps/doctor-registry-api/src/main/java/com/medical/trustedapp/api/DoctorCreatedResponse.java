package com.medical.trustedapp.api;

public record DoctorCreatedResponse(
        Long id,
        String keycloakSubject,
        String username,
        String email,
        String specialization,
        String licenseNumber) {
}
