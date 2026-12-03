package com.medical.sensitive_data_repository.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import com.medical.sensitive_data_repository.service.MedicalCardService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin/cards")
public class CardAdminController {
    private final MedicalCardService cards;

    public CardAdminController(MedicalCardService cards) { this.cards = cards; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<CardAssignmentResponse> assign(@Valid @RequestBody CardAssignmentRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return cards.assign(request, jwt.getSubject());
    }
}
