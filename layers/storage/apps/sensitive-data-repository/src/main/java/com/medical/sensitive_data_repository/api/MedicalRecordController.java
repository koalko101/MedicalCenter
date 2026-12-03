package com.medical.sensitive_data_repository.api;

import java.util.List;
import java.util.UUID;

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
    public List<AssignedCardResponse> assignedCards(@AuthenticationPrincipal Jwt jwt) {
        return cards.assignedCards(jwt.getSubject());
    }

    @GetMapping("/{patientId}/ehr")
    public PatientEhrDto read(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return cards.readEhr(patientId, jwt.getSubject());
    }

    @PutMapping("/{patientId}/ehr")
    public EhrVersionResponse write(@PathVariable UUID patientId, @Valid @RequestBody PatientEhrDto record,
            @AuthenticationPrincipal Jwt jwt) {
        return cards.writeEhr(patientId, record, jwt.getSubject());
    }

    @GetMapping("/{patientId}/ehr/versions")
    public List<EhrVersionResponse> history(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return cards.ehrHistory(patientId, jwt.getSubject());
    }

    @PostMapping("/{patientId}/ehr/restore/{version}")
    public EhrVersionResponse restore(@PathVariable UUID patientId, @PathVariable int version,
            @AuthenticationPrincipal Jwt jwt) {
        return cards.restoreEhr(patientId, version, jwt.getSubject());
    }

    @GetMapping("/{patientId}/audit")
    public List<AuditEventResponse> audit(@PathVariable UUID patientId, @AuthenticationPrincipal Jwt jwt) {
        return cards.auditHistory(patientId, jwt.getSubject());
    }
}
