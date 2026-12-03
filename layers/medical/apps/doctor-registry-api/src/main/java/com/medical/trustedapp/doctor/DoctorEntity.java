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
        String biography,
        @Column("photo_url") String photoUrl,
        @Column("public_email") String publicEmail,
        @Column("public_phone") String publicPhone,
        @Column("office_address") String officeAddress,
        @Column("experience_years") Integer experienceYears,
        @Column("services_json") String servicesJson,
        @Column("credentials_json") String credentialsJson,
        @Column("is_published") Boolean published,
        @Column("created_at") Instant createdAt) {

    public DoctorEntity(String keycloakSubject, String username, String email, String firstName,
            String lastName, String middleName, String phone, String specialization, String licenseNumber,
            String biography, String photoUrl, String publicEmail, String publicPhone, String officeAddress,
            Integer experienceYears, String servicesJson, String credentialsJson, Boolean published) {
        this(null, keycloakSubject, username, email, firstName, lastName, middleName, phone,
                specialization, licenseNumber, biography, photoUrl, publicEmail, publicPhone, officeAddress,
                experienceYears, servicesJson, credentialsJson, published, Instant.now());
    }
}
