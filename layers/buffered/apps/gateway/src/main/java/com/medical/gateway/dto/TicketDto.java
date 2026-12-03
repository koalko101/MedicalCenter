package com.medical.gateway.dto;

import java.time.Instant;
import java.util.UUID;

public record TicketDto(UUID id, String patientSubject, String doctorId, Instant appointmentAt, String status) {
    public static TicketDto from(TicketEntity entity) {
        return new TicketDto(entity.getId(), entity.getPatientSubject(), entity.getDoctorId(),
                entity.getAppointmentAt(), entity.getStatus());
    }
}
