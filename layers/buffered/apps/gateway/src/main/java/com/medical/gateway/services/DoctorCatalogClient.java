package com.medical.gateway.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import java.time.Duration;

import com.medical.gateway.dto.DoctorCatalogProfile;

import reactor.core.publisher.Flux;

@Component
public class DoctorCatalogClient {
    private final WebClient client;

    public DoctorCatalogClient(WebClient.Builder builder,
            @Value("${app.doctor-registry.base-url:http://localhost:8080}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
    }

    public Flux<DoctorCatalogProfile> findPublished() {
        return client.get().uri("/api/v1/doctors").retrieve()
                .bodyToFlux(DoctorCatalogProfile.class)
                .timeout(Duration.ofSeconds(3));
    }
}
