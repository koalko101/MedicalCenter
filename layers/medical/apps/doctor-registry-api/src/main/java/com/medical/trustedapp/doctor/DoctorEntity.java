package com.medical.trustedapp.doctor;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

@Table("doctors")
public record DoctorEntity(
        @Id Long id,
        @Column("keycloak_subject") String keycloakSubject,
        String username,
        String email,
        @Column("first_name") String firstName,
        @Column("last_name") String lastName,
        @Column("middle_name") String middleName,
        String phone,
        String specialization,
        @Column("license_number") String licenseNumber,
        @Column("created_at") Instant createdAt) {

    public DoctorEntity(String keycloakSubject, String username, String email, String firstName,
            String lastName, String middleName, String phone, String specialization, String licenseNumber) {
        this(null, keycloakSubject, username, email, firstName, lastName, middleName, phone,
                specialization, licenseNumber, Instant.now());
    }
}
