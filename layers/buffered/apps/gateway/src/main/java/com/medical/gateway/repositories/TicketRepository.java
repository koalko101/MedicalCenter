package com.medical.gateway.repositories;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.stereotype.Repository;

import com.medical.gateway.dto.TicketEntity;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public interface TicketRepository extends ReactiveCrudRepository<TicketEntity, UUID> {
    Flux<TicketEntity> findAllByPatientSubjectOrderByAppointmentAtAsc(String patientSubject);
    Flux<TicketEntity> findAllByStatusOrderByCreatedAtAsc(String status);
    Mono<TicketEntity> findByIdAndPatientSubject(UUID id, String patientSubject);
    Flux<TicketEntity> findAllByDoctorIdAndStatusAndAppointmentAtGreaterThanEqualAndAppointmentAtLessThan(
            String doctorId, String status, Instant from, Instant to);
    Mono<Boolean> existsByDoctorIdAndAppointmentAtAndStatus(String doctorId, Instant appointmentAt, String status);
}
