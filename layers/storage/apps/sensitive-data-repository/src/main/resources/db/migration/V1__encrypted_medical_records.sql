CREATE TABLE medical_cards (
    patient_id UUID PRIMARY KEY,
    assigned_doctor_sub VARCHAR(128) NOT NULL,
    mlkem_public_key BYTEA NOT NULL,
    current_ehr_version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX medical_cards_assigned_doctor_idx ON medical_cards (assigned_doctor_sub);

CREATE FUNCTION prevent_card_reassignment() RETURNS trigger AS $$
BEGIN
    IF NEW.patient_id IS DISTINCT FROM OLD.patient_id
       OR NEW.assigned_doctor_sub IS DISTINCT FROM OLD.assigned_doctor_sub THEN
        RAISE EXCEPTION 'medical card assignment is immutable; use an audited transfer workflow';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER medical_card_assignment_is_immutable
    BEFORE UPDATE ON medical_cards
    FOR EACH ROW EXECUTE FUNCTION prevent_card_reassignment();

CREATE TABLE ehr_versions (
    id UUID PRIMARY KEY,
    patient_id UUID NOT NULL REFERENCES medical_cards(patient_id),
    version_number INTEGER NOT NULL,
    kem_encapsulation BYTEA NOT NULL,
    gcm_nonce BYTEA NOT NULL,
    ciphertext BYTEA NOT NULL,
    change_summary JSONB NOT NULL,
    actor_sub VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ehr_versions_patient_version_unique UNIQUE (patient_id, version_number)
);

CREATE INDEX ehr_versions_patient_created_idx ON ehr_versions (patient_id, created_at DESC);

CREATE TABLE medical_file_versions (
    id UUID PRIMARY KEY,
    patient_id UUID NOT NULL REFERENCES medical_cards(patient_id),
    file_id UUID NOT NULL,
    version_number INTEGER NOT NULL,
    object_key VARCHAR(128),
    kem_encapsulation BYTEA,
    gcm_nonce BYTEA,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    actor_sub VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT medical_file_versions_patient_file_version_unique UNIQUE (patient_id, file_id, version_number),
    CONSTRAINT medical_file_versions_payload_check CHECK (
        (deleted = TRUE AND object_key IS NULL AND kem_encapsulation IS NULL AND gcm_nonce IS NULL)
        OR (deleted = FALSE AND object_key IS NOT NULL AND kem_encapsulation IS NOT NULL AND gcm_nonce IS NOT NULL)
    )
);

CREATE INDEX medical_file_versions_patient_file_idx
    ON medical_file_versions (patient_id, file_id, version_number DESC);

CREATE TABLE card_audit_events (
    id UUID PRIMARY KEY,
    patient_id UUID NOT NULL REFERENCES medical_cards(patient_id),
    actor_sub VARCHAR(128) NOT NULL,
    action VARCHAR(32) NOT NULL,
    resource_type VARCHAR(32) NOT NULL,
    resource_id UUID,
    version_number INTEGER,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX card_audit_events_patient_time_idx ON card_audit_events (patient_id, occurred_at DESC);

CREATE FUNCTION reject_immutable_row_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '% rows are immutable; append a new version instead', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER ehr_versions_are_immutable
    BEFORE UPDATE OR DELETE ON ehr_versions
    FOR EACH ROW EXECUTE FUNCTION reject_immutable_row_mutation();

CREATE TRIGGER medical_file_versions_are_immutable
    BEFORE UPDATE OR DELETE ON medical_file_versions
    FOR EACH ROW EXECUTE FUNCTION reject_immutable_row_mutation();

CREATE TRIGGER card_audit_events_are_immutable
    BEFORE UPDATE OR DELETE ON card_audit_events
    FOR EACH ROW EXECUTE FUNCTION reject_immutable_row_mutation();
