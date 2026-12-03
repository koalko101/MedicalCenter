package com.medical.trustedapp.doctor;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import reactor.core.publisher.Mono;

@Repository
public class DoctorRepository {
    private static final String COLUMNS = "id, keycloak_subject, username, email, first_name, last_name, middle_name, phone, specialization, license_number, created_at";
    private final DatabaseClient database;

    public DoctorRepository(DatabaseClient database) {
        this.database = database;
    }

    public Mono<DoctorEntity> save(DoctorEntity doctor) {
        DatabaseClient.GenericExecuteSpec statement = database.sql("INSERT INTO doctors "
                        + "(keycloak_subject, username, email, first_name, last_name, middle_name, phone, specialization, license_number) "
                        + "VALUES (:subject, :username, :email, :firstName, :lastName, :middleName, :phone, :specialization, :license) "
                        + "RETURNING " + COLUMNS)
                .bind("subject", doctor.keycloakSubject())
                .bind("username", doctor.username())
                .bind("email", doctor.email())
                .bind("firstName", doctor.firstName())
                .bind("lastName", doctor.lastName())
                .bind("phone", doctor.phone())
                .bind("specialization", doctor.specialization())
                .bind("license", doctor.licenseNumber());
        statement = doctor.middleName() == null
                ? statement.bindNull("middleName", String.class)
                : statement.bind("middleName", doctor.middleName());
        return statement.map((row, metadata) -> new DoctorEntity(
                row.get("id", Long.class),
                row.get("keycloak_subject", String.class),
                row.get("username", String.class),
                row.get("email", String.class),
                row.get("first_name", String.class),
                row.get("last_name", String.class),
                row.get("middle_name", String.class),
                row.get("phone", String.class),
                row.get("specialization", String.class),
                row.get("license_number", String.class),
                row.get("created_at", java.time.OffsetDateTime.class).toInstant())).one();
    }
}
