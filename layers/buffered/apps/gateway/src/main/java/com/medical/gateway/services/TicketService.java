package com.medical.gateway.services;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.medical.gateway.dto.TicketDto;
import com.medical.gateway.dto.TicketEntity;
import com.medical.gateway.repositories.TicketRepository;

import reactor.core.publisher.Mono;

@Service
public class TicketService {
    private static final ZoneId CLINIC_ZONE = ZoneId.of("Europe/Minsk");
    private static final LocalTime OPENING_TIME = LocalTime.of(9, 0);
    private static final int SLOT_MINUTES = 30;
    private static final int SLOTS_PER_DAY = 16;

    private final TicketRepository tickets;
    private final TicketCache cache;
    private final DoctorCatalogClient doctors;

    public TicketService(TicketRepository tickets, TicketCache cache, DoctorCatalogClient doctors) {
        this.tickets = tickets;
        this.cache = cache;
        this.doctors = doctors;
    }

    public Mono<TicketDto> request(String patientSubject, String doctorId, Instant appointmentAt) {
        if (!isBookableSlot(appointmentAt)) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Выберите время из расписания"));
        }

        TicketEntity entity = new TicketEntity();
        entity.setId(UUID.randomUUID());
        entity.setPatientSubject(patientSubject);
        entity.setDoctorId(doctorId);
        entity.setAppointmentAt(appointmentAt);
        entity.setStatus("REQUESTED");
        entity.setCreatedAt(Instant.now());

        return doctors.findPublished()
                .filter(doctor -> doctor.id() != null && doctor.id().toString().equals(doctorId))
                .hasElements()
                .flatMap(found -> {
                    if (!found) {
                        return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "Врач не найден или не принимает запись"));
                    }
                    return tickets.save(entity)
                            .flatMap(saved -> cache.evict(patientSubject).thenReturn(TicketDto.from(saved)));
                });
    }

    public Mono<List<TicketDto>> findRequests() {
        return tickets.findAllByStatusOrderByCreatedAtAsc("REQUESTED")
                .map(TicketDto::from).collectList();
    }

    public Mono<TicketDto> confirmRequest(UUID ticketId, Instant appointmentAt) {
        if (!isBookableSlot(appointmentAt)) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите время из расписания"));
        }
        return tickets.findById(ticketId)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Заявка не найдена")))
                .flatMap(ticket -> {
                    if (!"REQUESTED".equals(ticket.getStatus())) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Заявка уже обработана"));
                    }
                    return tickets.existsByDoctorIdAndAppointmentAtAndStatus(
                                    ticket.getDoctorId(), appointmentAt, "BOOKED")
                            .flatMap(occupied -> occupied
                                    ? Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                            "Это время уже занято. Выберите другое"))
                                    : Mono.just(ticket))
                            .flatMap(request -> {
                                request.setAppointmentAt(appointmentAt);
                                request.setStatus("BOOKED");
                                return tickets.save(request)
                                        .flatMap(saved -> cache.evict(saved.getPatientSubject())
                                                .thenReturn(TicketDto.from(saved)));
                            });
                });
    }

    public Mono<List<Instant>> availableSlots(String doctorId, LocalDate date) {
        LocalDate today = LocalDate.now(CLINIC_ZONE);
        if (date.isBefore(today) || date.isAfter(today.plusDays(30)) || isWeekend(date)) {
            return Mono.just(List.of());
        }
        return doctors.findPublished()
                .filter(doctor -> doctor.id() != null && doctor.id().toString().equals(doctorId))
                .hasElements()
                .flatMap(found -> {
                    if (!found) {
                        return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "Врач не найден или не принимает запись"));
                    }
                    Instant start = date.atStartOfDay(CLINIC_ZONE).toInstant();
                    Instant end = date.plusDays(1).atStartOfDay(CLINIC_ZONE).toInstant();
                    return tickets.findAllByDoctorIdAndStatusAndAppointmentAtGreaterThanEqualAndAppointmentAtLessThan(
                                    doctorId, "BOOKED", start, end)
                            .map(ticket -> ticket.getAppointmentAt())
                            .collect(Collectors.toSet())
                            .map(occupied -> IntStream.range(0, SLOTS_PER_DAY)
                                    .mapToObj(index -> date.atTime(OPENING_TIME.plusMinutes((long) index * SLOT_MINUTES))
                                            .atZone(CLINIC_ZONE).toInstant())
                                    .filter(slot -> slot.isAfter(Instant.now()))
                                    .filter(slot -> !occupied.contains(slot))
                                    .toList());
                });
    }

    private boolean isBookableSlot(Instant appointmentAt) {
        if (appointmentAt == null || !appointmentAt.isAfter(Instant.now())) return false;
        var local = appointmentAt.atZone(CLINIC_ZONE);
        if (isWeekend(local.toLocalDate())) return false;
        LocalTime time = local.toLocalTime();
        if (time.getSecond() != 0 || time.getNano() != 0) return false;
        long minuteOfDay = time.getHour() * 60L + time.getMinute();
        long opening = OPENING_TIME.getHour() * 60L + OPENING_TIME.getMinute();
        return minuteOfDay >= opening && minuteOfDay < opening + (long) SLOTS_PER_DAY * SLOT_MINUTES
                && (minuteOfDay - opening) % SLOT_MINUTES == 0
                && !local.toLocalDate().isAfter(LocalDate.now(CLINIC_ZONE).plusDays(30));
    }

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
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
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Запись не найдена")))
                .flatMap(ticket -> {
                    if ("CANCELLED".equals(ticket.getStatus())) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Запись уже отменена"));
                    }
                    if ("BOOKED".equals(ticket.getStatus()) && !ticket.getAppointmentAt().isAfter(Instant.now())) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                "Прошедшую запись отменить нельзя"));
                    }
                    ticket.setStatus("CANCELLED");
                    return tickets.save(ticket)
                            .flatMap(saved -> cache.evict(patientSubject).thenReturn(TicketDto.from(saved)));
                });
    }
}
