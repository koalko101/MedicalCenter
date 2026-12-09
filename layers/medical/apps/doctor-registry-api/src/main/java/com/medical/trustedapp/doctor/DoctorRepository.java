package com.medical.trustedapp.doctor;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import reactor.core.publisher.Mono;
import reactor.core.publisher.Flux;

@Repository
public class DoctorRepository {
    private static final String COLUMNS = "id, keycloak_subject, username, email, first_name, last_name, middle_name, phone, specialization, license_number, biography, photo_url, public_email, public_phone, office_address, experience_years, services_json, credentials_json, is_published, created_at";
    private final DatabaseClient database;

    public DoctorRepository(DatabaseClient database) {
        this.database = database;
    }

    public Mono<DoctorEntity> save(DoctorEntity doctor) {
        DatabaseClient.GenericExecuteSpec statement = database.sql("INSERT INTO doctors "
                        + "(keycloak_subject, username, email, first_name, last_name, middle_name, phone, specialization, license_number, biography, photo_url, public_email, public_phone, office_address, experience_years, services_json, credentials_json, is_published) "
                        + "VALUES (:subject, :username, :email, :firstName, :lastName, :middleName, :phone, :specialization, :license, :biography, :photoUrl, :publicEmail, :publicPhone, :officeAddress, :experienceYears, :servicesJson, :credentialsJson, :published) "
                        + "RETURNING " + COLUMNS)
                .bind("subject", doctor.keycloakSubject())
                .bind("username", doctor.username())
                .bind("email", doctor.email())
                .bind("firstName", doctor.firstName())
                .bind("lastName", doctor.lastName())
                .bind("phone", doctor.phone())
                .bind("specialization", doctor.specialization())
                .bind("license", doctor.licenseNumber())
                .bind("biography", doctor.biography())
                .bind("photoUrl", doctor.photoUrl())
                .bind("publicEmail", doctor.publicEmail())
                .bind("publicPhone", doctor.publicPhone())
                .bind("officeAddress", doctor.officeAddress())
                .bind("experienceYears", doctor.experienceYears())
                .bind("servicesJson", doctor.servicesJson())
                .bind("credentialsJson", doctor.credentialsJson())
                .bind("published", doctor.published());
        statement = doctor.middleName() == null
                ? statement.bindNull("middleName", String.class)
                : statement.bind("middleName", doctor.middleName());
        return statement.map((row, metadata) -> map(row)).one();
    }

    public Mono<Long> saveDemoIfAbsent(DoctorEntity doctor) {
        DatabaseClient.GenericExecuteSpec statement = database.sql("INSERT INTO doctors "
                        + "(keycloak_subject, username, email, first_name, last_name, middle_name, phone, specialization, license_number, biography, photo_url, public_email, public_phone, office_address, experience_years, services_json, credentials_json, is_published) "
                        + "VALUES (:subject, :username, :email, :firstName, :lastName, :middleName, :phone, :specialization, :license, :biography, :photoUrl, :publicEmail, :publicPhone, :officeAddress, :experienceYears, :servicesJson, :credentialsJson, :published) "
                        + "ON CONFLICT (username) DO NOTHING")
                .bind("subject", doctor.keycloakSubject())
                .bind("username", doctor.username())
                .bind("email", doctor.email())
                .bind("firstName", doctor.firstName())
                .bind("lastName", doctor.lastName())
                .bind("phone", doctor.phone())
                .bind("specialization", doctor.specialization())
                .bind("license", doctor.licenseNumber())
                .bind("biography", doctor.biography())
                .bind("photoUrl", doctor.photoUrl())
                .bind("publicEmail", doctor.publicEmail())
                .bind("publicPhone", doctor.publicPhone())
                .bind("officeAddress", doctor.officeAddress())
                .bind("experienceYears", doctor.experienceYears())
                .bind("servicesJson", doctor.servicesJson())
                .bind("credentialsJson", doctor.credentialsJson())
                .bind("published", doctor.published());
        statement = doctor.middleName() == null
                ? statement.bindNull("middleName", String.class)
                : statement.bind("middleName", doctor.middleName());
        return statement.fetch().rowsUpdated();
    }

    public Flux<PublicDoctorData> findPublishedProfiles() {
        return database.sql("SELECT id, first_name, last_name, specialization, biography, photo_url, public_email, public_phone, office_address, experience_years, services_json, credentials_json "
                        + "FROM doctors WHERE is_published = TRUE ORDER BY last_name, first_name, id")
                .map((row, metadata) -> new PublicDoctorData(row.get("id", Long.class),
                        row.get("first_name", String.class), row.get("last_name", String.class),
                        row.get("specialization", String.class), row.get("biography", String.class),
                        row.get("photo_url", String.class), row.get("public_email", String.class),
                        row.get("public_phone", String.class), row.get("office_address", String.class),
                        row.get("experience_years", Integer.class), row.get("services_json", String.class),
                        row.get("credentials_json", String.class))).all();
    }

    private DoctorEntity map(io.r2dbc.spi.Row row) {
        return new DoctorEntity(row.get("id", Long.class), row.get("keycloak_subject", String.class),
                row.get("username", String.class), row.get("email", String.class),
                row.get("first_name", String.class), row.get("last_name", String.class),
                row.get("middle_name", String.class), row.get("phone", String.class),
                row.get("specialization", String.class), row.get("license_number", String.class),
                row.get("biography", String.class), row.get("photo_url", String.class),
                row.get("public_email", String.class), row.get("public_phone", String.class),
                row.get("office_address", String.class), row.get("experience_years", Integer.class),
                row.get("services_json", String.class), row.get("credentials_json", String.class),
                row.get("is_published", Boolean.class), row.get("created_at", java.time.OffsetDateTime.class).toInstant());
    }
}
