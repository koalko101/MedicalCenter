package com.medical.trustedapp.api;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Flux;

import com.medical.trustedapp.doctor.DoctorService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/doctors")
public class DoctorController {
    private final DoctorService doctors;

    public DoctorController(DoctorService doctors) {
        this.doctors = doctors;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<DoctorCreatedResponse> create(@Valid @RequestBody CreateDoctorRequest request) {
        return doctors.create(request);
    }

    @GetMapping
    public Flux<DoctorPublicProfile> publicProfiles() {
        return doctors.publicProfiles();
    }
}
