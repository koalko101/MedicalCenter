package com.medical.sensitive_data_repository.api;

import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestHeader;
import reactor.core.publisher.Mono;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.medical.sensitive_data_repository.DTO.PatientEhrDto;
import com.medical.sensitive_data_repository.service.MedicalCardService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/cards")
public class MedicalRecordController {
    private final MedicalCardService cards;

    public MedicalRecordController(MedicalCardService cards) { this.cards = cards; }

    @GetMapping
    public Mono<List<AssignedCardResponse>> assignedCards(@AuthenticationPrincipal Jwt jwt) {
        return cards.assignedCards(jwt.getSubject());
    }

    @GetMapping("/{patientId}/ehr")
    public Mono<ResponseEntity<PatientEhrDto>> read(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return cards.requireAssignedCard(patientId, jwt.getSubject()).flatMap(card ->
                cards.readEhrVersion(patientId, card.currentEhrVersion(), jwt.getSubject()).map(record -> ResponseEntity.ok()
                        .eTag("\"" + card.currentEhrVersion() + "\"").body(record)));
    }

    @GetMapping("/{patientId}/ehr/versions/{version}")
    public Mono<PatientEhrDto> readVersion(@PathVariable UUID patientId, @PathVariable int version,
            @AuthenticationPrincipal Jwt jwt) {
        return cards.readEhrVersion(patientId, version, jwt.getSubject());
    }

    @PutMapping("/{patientId}/ehr")
    public Mono<EhrVersionResponse> write(@PathVariable UUID patientId, @Valid @RequestBody PatientEhrDto record,
            @RequestHeader("If-Match") String ifMatch,
            @AuthenticationPrincipal Jwt jwt) {
        return cards.writeEhr(patientId, record, jwt.getSubject(), parseExpectedVersion(ifMatch));
    }

    @GetMapping("/{patientId}/ehr/versions")
    public Mono<List<EhrVersionResponse>> history(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return cards.ehrHistory(patientId, jwt.getSubject());
    }

    @PostMapping("/{patientId}/ehr/restore/{version}")
    public Mono<EhrVersionResponse> restore(@PathVariable UUID patientId, @PathVariable int version,
            @AuthenticationPrincipal Jwt jwt) {
        return cards.restoreEhr(patientId, version, jwt.getSubject());
    }

    @GetMapping("/{patientId}/audit")
    public Mono<List<AuditEventResponse>> audit(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return cards.auditHistory(patientId, jwt.getSubject());
    }

    private int parseExpectedVersion(String value) {
        try {
            String tag = value.trim();
            if (tag.startsWith("W/")) tag = tag.substring(2);
            if (tag.length() < 3 || tag.charAt(0) != '\"' || tag.charAt(tag.length() - 1) != '\"')
                throw new NumberFormatException();
            return Integer.parseInt(tag.substring(1, tag.length() - 1));
        } catch (NumberFormatException exception) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "If-Match must contain the current ETag");
        }
    }
}
