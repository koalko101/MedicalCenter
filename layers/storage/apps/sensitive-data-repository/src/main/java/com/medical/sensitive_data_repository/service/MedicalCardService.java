package com.medical.sensitive_data_repository.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.medical.sensitive_data_repository.DTO.PatientEhrDto;
import com.medical.sensitive_data_repository.api.AuditEventResponse;
import com.medical.sensitive_data_repository.api.AssignedCardResponse;
import com.medical.sensitive_data_repository.api.CardAssignmentRequest;
import com.medical.sensitive_data_repository.api.CardAssignmentResponse;
import com.medical.sensitive_data_repository.api.EhrVersionResponse;
import com.medical.sensitive_data_repository.crypto.EncryptedPayload;
import com.medical.sensitive_data_repository.crypto.PqEncryptionService;
import com.medical.sensitive_data_repository.domain.CardAuditEvent;
import com.medical.sensitive_data_repository.domain.EhrVersion;
import com.medical.sensitive_data_repository.domain.MedicalCard;
import com.medical.sensitive_data_repository.repository.CardAuditEventRepository;
import com.medical.sensitive_data_repository.repository.EhrVersionRepository;
import com.medical.sensitive_data_repository.repository.MedicalCardRepository;
import com.medical.sensitive_data_repository.vault.VaultKeyStore;

@Service
public class MedicalCardService {
    private final MedicalCardRepository cards;
    private final EhrVersionRepository versions;
    private final CardAuditEventRepository audit;
    private final PqEncryptionService encryption;
    private final VaultKeyStore vault;
    private final JsonMapper mapper;

    public MedicalCardService(MedicalCardRepository cards, EhrVersionRepository versions,
            CardAuditEventRepository audit, PqEncryptionService encryption, VaultKeyStore vault,
            JsonMapper mapper) {
        this.cards = cards;
        this.versions = versions;
        this.audit = audit;
        this.encryption = encryption;
        this.vault = vault;
        this.mapper = mapper;
    }

    @Transactional
    public CardAssignmentResponse assign(CardAssignmentRequest request, String actor) {
        if (cards.existsById(request.patientId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The patient already has an assigned medical card");
        }
        PqEncryptionService.KeyMaterial keyPair = encryption.generateCardKeyPair();
        vault.createCardPrivateKey(request.patientId(), keyPair.privateKey());
        java.util.Arrays.fill(keyPair.privateKey(), (byte) 0);
        MedicalCard card = cards.saveAndFlush(new MedicalCard(request.patientId(), request.doctorSubject(), keyPair.publicKey()));
        audit.save(new CardAuditEvent(card.getPatientId(), actor, "ASSIGN", "CARD", card.getPatientId(), null,
                "{\"doctorSubject\":\"" + safeJson(request.doctorSubject()) + "\"}"));
        return new CardAssignmentResponse(card.getPatientId(), card.getAssignedDoctorSub(), card.getCreatedAt(),
                "ML-KEM-768 + AES-256-GCM");
    }

    @Transactional(readOnly = true)
    public List<AssignedCardResponse> assignedCards(String doctorSubject) {
        return cards.findAllByAssignedDoctorSubOrderByCreatedAtDesc(doctorSubject).stream()
                .map(card -> new AssignedCardResponse(card.getPatientId(), card.getCurrentEhrVersion(), card.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PatientEhrDto readEhr(UUID patientId, String doctorSubject) {
        MedicalCard card = requireAssignedCard(patientId, doctorSubject);
        EhrVersion latest = versions.findByPatientIdAndVersionNumber(patientId, card.getCurrentEhrVersion())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical record not found"));
        return decryptEhr(latest);
    }

    @Transactional
    public EhrVersionResponse writeEhr(UUID patientId, PatientEhrDto record, String doctorSubject) {
        MedicalCard card = requireAssignedCardForUpdate(patientId, doctorSubject);
        if (!patientId.equals(record.patientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Record patientId must match the card");
        }
        PatientEhrDto previous = null;
        if (card.getCurrentEhrVersion() > 0) {
            previous = versions.findByPatientIdAndVersionNumber(patientId, card.getCurrentEhrVersion())
                    .map(this::decryptEhr).orElseThrow();
        }
        int nextVersion = card.nextEhrVersion();
        EhrVersion saved = encryptAndSaveEhr(card, record, nextVersion, doctorSubject,
                changedFields(previous, record));
        return toVersionResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<EhrVersionResponse> ehrHistory(UUID patientId, String doctorSubject) {
        requireAssignedCard(patientId, doctorSubject);
        return versions.findAllByPatientIdOrderByVersionNumberDesc(patientId).stream()
                .map(this::toVersionResponse).toList();
    }

    @Transactional
    public EhrVersionResponse restoreEhr(UUID patientId, int versionNumber, String doctorSubject) {
        MedicalCard card = requireAssignedCardForUpdate(patientId, doctorSubject);
        EhrVersion previous = versions.findByPatientIdAndVersionNumber(patientId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Record version not found"));
        PatientEhrDto restored = decryptEhr(previous);
        int nextVersion = card.nextEhrVersion();
        EhrVersion saved = encryptAndSaveEhr(card, restored, nextVersion, doctorSubject,
                "{\"restoredFromVersion\":" + versionNumber + "}");
        return toVersionResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<AuditEventResponse> auditHistory(UUID patientId, String doctorSubject) {
        requireAssignedCard(patientId, doctorSubject);
        return audit.findAllByPatientIdOrderByOccurredAtDesc(patientId).stream()
                .map(event -> new AuditEventResponse(event.getId(), event.getActorSub(), event.getAction(),
                        event.getResourceType(), event.getResourceId(), event.getVersionNumber(), event.getDetails(),
                        event.getOccurredAt()))
                .toList();
    }

    public MedicalCard requireAssignedCard(UUID patientId, String doctorSubject) {
        MedicalCard card = cards.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical card not found"));
        if (!card.getAssignedDoctorSub().equals(doctorSubject)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical card not found");
        }
        return card;
    }

    public MedicalCard requireAssignedCardForUpdate(UUID patientId, String doctorSubject) {
        MedicalCard card = cards.findForUpdate(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical card not found"));
        if (!card.getAssignedDoctorSub().equals(doctorSubject)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical card not found");
        }
        return card;
    }

    public PatientEhrDto decryptEhr(EhrVersion version) {
        byte[] privateKey = vault.readCardPrivateKey(version.getPatientId());
        try {
            byte[] plaintext = encryption.decrypt(privateKey,
                    new EncryptedPayload(version.getEncapsulation(), version.getNonce(), version.getCiphertext()),
                    version.getPatientId(), version.getPatientId(), version.getVersionNumber());
            return mapper.readValue(plaintext, PatientEhrDto.class);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Medical record version is corrupted or has an unsupported schema");
        } finally {
            java.util.Arrays.fill(privateKey, (byte) 0);
        }
    }

    private EhrVersion encryptAndSaveEhr(MedicalCard card, PatientEhrDto record, int version,
            String actor, String changeSummary) {
        try {
            byte[] plaintext = mapper.writeValueAsBytes(record);
            EncryptedPayload payload = encryption.encrypt(card.getPublicKey(), plaintext,
                    card.getPatientId(), card.getPatientId(), version);
            EhrVersion saved = versions.saveAndFlush(new EhrVersion(card.getPatientId(), version,
                    payload.encapsulation(), payload.nonce(), payload.ciphertext(), changeSummary, actor));
            audit.save(new CardAuditEvent(card.getPatientId(), actor, "WRITE", "EHR", card.getPatientId(),
                    version, changeSummary));
            return saved;
        } catch (Exception exception) {
            if (exception instanceof ResponseStatusException responseStatus) throw responseStatus;
            throw new IllegalStateException("Could not serialize medical record", exception);
        }
    }

    private String changedFields(PatientEhrDto previous, PatientEhrDto current) {
        JsonNode now = mapper.valueToTree(current);
        List<String> changed = new ArrayList<>();
        JsonNode before = previous == null ? null : mapper.valueToTree(previous);
        Arrays.stream(PatientEhrDto.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName)
                .filter(field -> before == null || !Objects.equals(now.get(field), before.get(field)))
                .forEach(changed::add);
        try { return mapper.writeValueAsString(changed); }
        catch (Exception exception) { throw new IllegalStateException("Could not record changed fields", exception); }
    }

    private EhrVersionResponse toVersionResponse(EhrVersion version) {
        return new EhrVersionResponse(version.getPatientId(), version.getVersionNumber(), version.getActorSub(),
                version.getChangeSummary(), version.getCreatedAt());
    }

    private String safeJson(String value) {
        try { return mapper.writeValueAsString(value).replaceAll("^\"|\"$", ""); }
        catch (Exception ignored) { return ""; }
    }
}
