package com.medical.sensitive_data_repository.repository;

import java.util.UUID;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;

import com.medical.sensitive_data_repository.domain.CardAuditEvent;

import io.r2dbc.postgresql.codec.Json;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class CardAuditEventRepository {
    private static final String COLUMNS = "id, patient_id, actor_sub, action, resource_type, resource_id, version_number, details, occurred_at";
    private final DatabaseClient db;
    public CardAuditEventRepository(DatabaseClient db) { this.db = db; }

    public Mono<CardAuditEvent> insert(CardAuditEvent event) {
        DatabaseClient.GenericExecuteSpec spec = db.sql("INSERT INTO card_audit_events (id, patient_id, actor_sub, action, resource_type, resource_id, version_number, details) "
                + "VALUES (:id, :patientId, :actor, :action, :resourceType, :resourceId, :version, :details) RETURNING " + COLUMNS)
                .bind("id", event.id()).bind("patientId", event.patientId()).bind("actor", event.actorSub())
                .bind("action", event.action()).bind("resourceType", event.resourceType())
                .bind("details", Json.of(event.details()));
        spec = event.resourceId() == null ? spec.bindNull("resourceId", UUID.class) : spec.bind("resourceId", event.resourceId());
        spec = event.versionNumber() == null ? spec.bindNull("version", Integer.class) : spec.bind("version", event.versionNumber());
        return spec.map((row, meta) -> map(row)).one();
    }

    public Flux<CardAuditEvent> findAllByPatientIdOrderByOccurredAtDesc(UUID patientId) {
        return db.sql("SELECT " + COLUMNS + " FROM card_audit_events WHERE patient_id = :patientId ORDER BY occurred_at DESC, id DESC")
                .bind("patientId", patientId).map((row, meta) -> map(row)).all();
    }

    private static CardAuditEvent map(io.r2dbc.spi.Row row) {
        Json details = row.get("details", Json.class);
        return new CardAuditEvent(row.get("id", UUID.class), row.get("patient_id", UUID.class),
                row.get("actor_sub", String.class), row.get("action", String.class), row.get("resource_type", String.class),
                row.get("resource_id", UUID.class), row.get("version_number", Integer.class), details.asString(),
                row.get("occurred_at", java.time.OffsetDateTime.class).toInstant());
    }
}
