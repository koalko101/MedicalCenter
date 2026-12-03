package com.medical.gateway.services;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.medical.gateway.dto.TicketDto;
import com.medical.gateway.dto.TicketEntity;
import com.medical.gateway.repositories.TicketRepository;

import reactor.core.publisher.Mono;

@Service
public class TicketService {
    private final TicketRepository tickets;
    private final TicketCache cache;

    public TicketService(TicketRepository tickets, TicketCache cache) {
        this.tickets = tickets;
        this.cache = cache;
    }

    public Mono<TicketDto> book(String patientSubject, String doctorId, Instant appointmentAt) {
        if (!appointmentAt.isAfter(Instant.now())) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Appointment must be in the future"));
        }

        TicketEntity entity = new TicketEntity();
        entity.setId(UUID.randomUUID());
        entity.setPatientSubject(patientSubject);
        entity.setDoctorId(doctorId);
        entity.setAppointmentAt(appointmentAt);
        entity.setStatus("BOOKED");
        entity.setCreatedAt(Instant.now());

        return tickets.save(entity)
                .flatMap(saved -> cache.evict(patientSubject).thenReturn(TicketDto.from(saved)));
    }

    public Mono<List<TicketDto>> findForPatient(String patientSubject) {
        return cache.get(patientSubject).switchIfEmpty(tickets
                .findAllByPatientSubjectOrderByAppointmentAtAsc(patientSubject)
                .map(TicketDto::from)
                .collectList()
                .flatMap(found -> cache.put(patientSubject, found).thenReturn(found)));
    }

    public Mono<TicketDto> cancel(String patientSubject, UUID ticketId) {
        return tickets.findByIdAndPatientSubject(ticketId, patientSubject)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found")))
                .flatMap(ticket -> {
                    if ("CANCELLED".equals(ticket.getStatus())) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Ticket is already cancelled"));
                    }
                    ticket.setStatus("CANCELLED");
                    return tickets.save(ticket)
                            .flatMap(saved -> cache.evict(patientSubject).thenReturn(TicketDto.from(saved)));
                });
    }
}
