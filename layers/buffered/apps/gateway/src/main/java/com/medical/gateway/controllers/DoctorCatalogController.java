package com.medical.gateway.controllers;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.medical.gateway.dto.DoctorCatalogProfile;
import com.medical.gateway.services.DoctorCatalogClient;

import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/public/doctors")
public class DoctorCatalogController {
    private final DoctorCatalogClient doctors;

    public DoctorCatalogController(DoctorCatalogClient doctors) {
        this.doctors = doctors;
    }

    @GetMapping
    public Flux<DoctorCatalogProfile> findPublished() {
        return doctors.findPublished();
    }
}
