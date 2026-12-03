CREATE TABLE tickets (
    id UUID PRIMARY KEY,
    patient_subject VARCHAR(255) NOT NULL,
    doctor_id VARCHAR(128) NOT NULL,
    appointment_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('BOOKED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- A doctor cannot be booked twice for the same slot while an appointment is active.
CREATE UNIQUE INDEX uq_tickets_active_doctor_slot
    ON tickets (doctor_id, appointment_at)
    WHERE status = 'BOOKED';

CREATE INDEX ix_tickets_patient_appointment
    ON tickets (patient_subject, appointment_at);
