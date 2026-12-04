package com.medical.gateway.controllers;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.medical.gateway.services.TicketService;

import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/public/doctors")
public class AppointmentAvailabilityController {
    private final TicketService tickets;

    public AppointmentAvailabilityController(TicketService tickets) {
        this.tickets = tickets;
    }

    @GetMapping("/{doctorId}/slots")
    public Mono<List<Instant>> availableSlots(
            @PathVariable String doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return tickets.availableSlots(doctorId, date);
    }
}
