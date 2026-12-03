package com.medical.sensitive_data_repository.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import com.medical.sensitive_data_repository.domain.EhrVersion;

import io.r2dbc.postgresql.codec.Json;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class EhrVersionRepository {
    private static final String COLUMNS = "id, patient_id, version_number, kem_encapsulation, gcm_nonce, ciphertext, change_summary, actor_sub, created_at";
    private final DatabaseClient db;
    public EhrVersionRepository(DatabaseClient db) { this.db = db; }

    public Mono<EhrVersion> insert(EhrVersion v) {
        return db.sql("INSERT INTO ehr_versions (id, patient_id, version_number, kem_encapsulation, gcm_nonce, ciphertext, change_summary, actor_sub) "
                        + "VALUES (:id, :patientId, :version, :encapsulation, :nonce, :ciphertext, :summary, :actor) RETURNING " + COLUMNS)
                .bind("id", v.id()).bind("patientId", v.patientId()).bind("version", v.versionNumber())
                .bind("encapsulation", v.encapsulation()).bind("nonce", v.nonce()).bind("ciphertext", v.ciphertext())
                .bind("summary", Json.of(v.changeSummary())).bind("actor", v.actorSub())
                .map((row, meta) -> map(row)).one();
    }

    public Mono<EhrVersion> findByPatientIdAndVersionNumber(UUID patientId, int version) {
        return db.sql("SELECT " + COLUMNS + " FROM ehr_versions WHERE patient_id = :patientId AND version_number = :version")
                .bind("patientId", patientId).bind("version", version).map((row, meta) -> map(row)).one();
    }

    public Flux<EhrVersion> findAllByPatientIdOrderByVersionNumberDesc(UUID patientId) {
        return db.sql("SELECT " + COLUMNS + " FROM ehr_versions WHERE patient_id = :patientId ORDER BY version_number DESC")
                .bind("patientId", patientId).map((row, meta) -> map(row)).all();
    }

    private static EhrVersion map(io.r2dbc.spi.Row row) {
        Json summary = row.get("change_summary", Json.class);
        return new EhrVersion(row.get("id", UUID.class), row.get("patient_id", UUID.class),
                row.get("version_number", Integer.class), row.get("kem_encapsulation", byte[].class),
                row.get("gcm_nonce", byte[].class), row.get("ciphertext", byte[].class),
                summary.asString(), row.get("actor_sub", String.class), row.get("created_at", java.time.Instant.class));
    }
}
