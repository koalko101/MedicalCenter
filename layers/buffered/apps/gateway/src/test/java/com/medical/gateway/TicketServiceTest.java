package com.medical.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.medical.gateway.repositories.TicketRepository;
import com.medical.gateway.services.DoctorCatalogClient;
import com.medical.gateway.services.TicketCache;
import com.medical.gateway.services.TicketService;

class TicketServiceTest {
    private static final ZoneId CLINIC_ZONE = ZoneId.of("Europe/Minsk");

    @Test
    void patientCannotRequestAnArbitraryTimeOutsideTheClinicSchedule() {
        var tickets = mock(TicketRepository.class);
        var cache = mock(TicketCache.class);
        var doctors = mock(DoctorCatalogClient.class);
        var service = new TicketService(tickets, cache, doctors);
        var appointmentAt = nextWeekday().atTime(9, 15).atZone(CLINIC_ZONE).toInstant();

        Throwable thrown = catchThrowable(() -> service.request("patient-sub", "12", appointmentAt).block());
        assertThat(thrown).isInstanceOf(ResponseStatusException.class);
        assertThat(((ResponseStatusException) thrown).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(tickets, cache, doctors);
    }

    private LocalDate nextWeekday() {
        var date = LocalDate.now(CLINIC_ZONE).plus(1, ChronoUnit.DAYS);
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            date = date.plus(1, ChronoUnit.DAYS);
        }
        return date;
    }
}
