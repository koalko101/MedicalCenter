package com.medical.sensitive_data_repository.repository;

import java.util.UUID;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import com.medical.sensitive_data_repository.domain.MedicalCard;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class MedicalCardRepository {
    private static final String COLUMNS = "patient_id, assigned_doctor_sub, mlkem_public_key, current_ehr_version, created_at, row_version";
    private final DatabaseClient db;

    public MedicalCardRepository(DatabaseClient db) { this.db = db; }

    public Mono<MedicalCard> findById(UUID patientId) {
        return db.sql("SELECT " + COLUMNS + " FROM medical_cards WHERE patient_id = :patientId")
                .bind("patientId", patientId).map((row, meta) -> map(row)).one();
    }

    public Mono<MedicalCard> findForUpdate(UUID patientId) {
        return db.sql("SELECT " + COLUMNS + " FROM medical_cards WHERE patient_id = :patientId FOR UPDATE")
                .bind("patientId", patientId).map((row, meta) -> map(row)).one();
    }

    public Flux<MedicalCard> findAllByAssignedDoctorSubOrderByCreatedAtDesc(String doctorSub) {
        return db.sql("SELECT " + COLUMNS + " FROM medical_cards WHERE assigned_doctor_sub = :doctorSub ORDER BY created_at DESC")
                .bind("doctorSub", doctorSub).map((row, meta) -> map(row)).all();
    }

    public Mono<Long> insertIfAbsent(MedicalCard card) {
        return db.sql("INSERT INTO medical_cards (patient_id, assigned_doctor_sub, mlkem_public_key, current_ehr_version, created_at, row_version) "
                        + "VALUES (:patientId, :doctorSub, :publicKey, 0, CURRENT_TIMESTAMP, 0) ON CONFLICT (patient_id) DO NOTHING")
                .bind("patientId", card.patientId()).bind("doctorSub", card.assignedDoctorSub())
                .bind("publicKey", card.publicKey()).fetch().rowsUpdated();
    }

    public Mono<Boolean> updateCurrentVersion(UUID patientId, String doctorSub, int expected, int next) {
        return db.sql("UPDATE medical_cards SET current_ehr_version = :next, row_version = row_version + 1 "
                        + "WHERE patient_id = :patientId AND assigned_doctor_sub = :doctorSub AND current_ehr_version = :expected")
                .bind("next", next).bind("patientId", patientId).bind("doctorSub", doctorSub)
                .bind("expected", expected).fetch().rowsUpdated().map(updated -> updated == 1);
    }

    public Mono<Long> deletePending(UUID patientId, String doctorSub) {
        return db.sql("DELETE FROM medical_cards WHERE patient_id = :patientId AND assigned_doctor_sub = :doctorSub AND current_ehr_version = 0")
                .bind("patientId", patientId).bind("doctorSub", doctorSub).fetch().rowsUpdated();
    }

    private static MedicalCard map(io.r2dbc.spi.Row row) {
        return new MedicalCard(row.get("patient_id", UUID.class), row.get("assigned_doctor_sub", String.class),
                row.get("mlkem_public_key", byte[].class), row.get("current_ehr_version", Integer.class),
                row.get("created_at", java.time.OffsetDateTime.class).toInstant(), row.get("row_version", Long.class));
    }
}
