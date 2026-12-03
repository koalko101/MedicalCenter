package com.medical.gateway.controllers;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.medical.gateway.dto.BookTicketRequest;
import com.medical.gateway.dto.RegistrarBookTicketRequest;
import com.medical.gateway.dto.TicketDto;
import com.medical.gateway.services.TicketService;

import jakarta.validation.Valid;
import reactor.core.publisher.Mono;

@Validated
@RestController
@RequestMapping("/api/v1/tickets")
public class TicketController {
    private final TicketService tickets;

    public TicketController(TicketService tickets) {
        this.tickets = tickets;
    }

    @PostMapping
    public Mono<ResponseEntity<TicketDto>> bookForCurrentUser(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody BookTicketRequest request) {
        return tickets.book(jwt.getSubject(), request.doctorId(), request.appointmentAt())
                .map(ticket -> ResponseEntity.created(URI.create("/api/v1/tickets/" + ticket.id())).body(ticket));
    }

    @GetMapping("/mine")
    public Mono<List<TicketDto>> myTickets(@AuthenticationPrincipal Jwt jwt) {
        return tickets.findForPatient(jwt.getSubject());
    }

    @DeleteMapping("/{ticketId}")
    public Mono<TicketDto> cancelMyTicket(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ticketId) {
        return tickets.cancel(jwt.getSubject(), ticketId);
    }

    @PostMapping("/registrar")
    public Mono<ResponseEntity<TicketDto>> bookForPatient(@Valid @RequestBody RegistrarBookTicketRequest request) {
        return tickets.book(request.patientSubject(), request.doctorId(), request.appointmentAt())
                .map(ticket -> ResponseEntity.status(HttpStatus.CREATED).body(ticket));
    }
}
