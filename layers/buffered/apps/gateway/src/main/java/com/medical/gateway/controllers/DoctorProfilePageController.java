package com.medical.gateway.controllers;

import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import reactor.core.publisher.Mono;

@RestController
public class DoctorProfilePageController {
    private final Resource page;

    public DoctorProfilePageController(ResourceLoader resources) {
        this.page = resources.getResource("classpath:/static/index.html");
    }

    @GetMapping(value = "/doctors/{id}", produces = MediaType.TEXT_HTML_VALUE)
    public Mono<ResponseEntity<Resource>> doctorPage(@PathVariable Long id) {
        return Mono.just(ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(page));
    }
}
