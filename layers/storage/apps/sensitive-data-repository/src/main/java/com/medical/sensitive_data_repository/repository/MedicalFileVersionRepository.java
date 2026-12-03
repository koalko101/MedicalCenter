package com.medical.sensitive_data_repository.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import com.medical.sensitive_data_repository.domain.MedicalFileVersion;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class MedicalFileVersionRepository {
    private static final String COLUMNS = "id, patient_id, file_id, version_number, object_key, kem_encapsulation, gcm_nonce, deleted, actor_sub, created_at";
    private final DatabaseClient db;
    public MedicalFileVersionRepository(DatabaseClient db) { this.db = db; }

    public Mono<MedicalFileVersion> insert(MedicalFileVersion version) {
        DatabaseClient.GenericExecuteSpec spec = db.sql("INSERT INTO medical_file_versions (id, patient_id, file_id, version_number, object_key, kem_encapsulation, gcm_nonce, deleted, actor_sub) "
                + "VALUES (:id, :patientId, :fileId, :version, :objectKey, :encapsulation, :nonce, :deleted, :actor) RETURNING " + COLUMNS)
                .bind("id", version.getId()).bind("patientId", version.getPatientId()).bind("fileId", version.getFileId())
                .bind("version", version.getVersionNumber()).bind("deleted", version.isDeleted()).bind("actor", version.getActorSub());
        spec = bindNullable(spec, "objectKey", version.getObjectKey(), String.class);
        spec = bindNullable(spec, "encapsulation", version.getEncapsulation(), byte[].class);
        spec = bindNullable(spec, "nonce", version.getNonce(), byte[].class);
        return spec.map((row, meta) -> map(row)).one();
    }

    public Mono<MedicalFileVersion> findTopByPatientIdAndFileIdOrderByVersionNumberDesc(UUID patientId, UUID fileId) {
        return db.sql("SELECT " + COLUMNS + " FROM medical_file_versions WHERE patient_id = :patientId AND file_id = :fileId ORDER BY version_number DESC LIMIT 1")
                .bind("patientId", patientId).bind("fileId", fileId).map((row, meta) -> map(row)).one();
    }

    public Mono<MedicalFileVersion> findByPatientIdAndFileIdAndVersionNumber(UUID patientId, UUID fileId, int version) {
        return db.sql("SELECT " + COLUMNS + " FROM medical_file_versions WHERE patient_id = :patientId AND file_id = :fileId AND version_number = :version")
                .bind("patientId", patientId).bind("fileId", fileId).bind("version", version).map((row, meta) -> map(row)).one();
    }

    public Flux<MedicalFileVersion> findAllByPatientIdAndFileIdOrderByVersionNumberDesc(UUID patientId, UUID fileId) {
        return db.sql("SELECT " + COLUMNS + " FROM medical_file_versions WHERE patient_id = :patientId AND file_id = :fileId ORDER BY version_number DESC")
                .bind("patientId", patientId).bind("fileId", fileId).map((row, meta) -> map(row)).all();
    }

    public Flux<MedicalFileVersion> findActiveFiles(UUID patientId) {
        return db.sql("SELECT f." + COLUMNS.replace(", ", ", f.") + " FROM medical_file_versions f WHERE f.patient_id = :patientId "
                        + "AND f.version_number = (SELECT MAX(latest.version_number) FROM medical_file_versions latest "
                        + "WHERE latest.patient_id = f.patient_id AND latest.file_id = f.file_id) AND f.deleted = false ORDER BY f.created_at DESC")
                .bind("patientId", patientId).map((row, meta) -> map(row)).all();
    }

    private static DatabaseClient.GenericExecuteSpec bindNullable(DatabaseClient.GenericExecuteSpec spec,
            String name, Object value, Class<?> type) {
        return value == null ? spec.bindNull(name, type) : spec.bind(name, value);
    }

    private static MedicalFileVersion map(io.r2dbc.spi.Row row) {
        return new MedicalFileVersion(row.get("id", UUID.class), row.get("patient_id", UUID.class),
                row.get("file_id", UUID.class), row.get("version_number", Integer.class),
                row.get("object_key", String.class), row.get("kem_encapsulation", byte[].class),
                row.get("gcm_nonce", byte[].class), row.get("deleted", Boolean.class),
                row.get("actor_sub", String.class), row.get("created_at", java.time.OffsetDateTime.class).toInstant());
    }
}
