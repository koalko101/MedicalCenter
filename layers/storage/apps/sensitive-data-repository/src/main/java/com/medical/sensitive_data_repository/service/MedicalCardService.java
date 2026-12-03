package com.medical.sensitive_data_repository.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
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

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Service
public class MedicalCardService {
    private final MedicalCardRepository cards;
    private final EhrVersionRepository versions;
    private final CardAuditEventRepository audit;
    private final PqEncryptionService encryption;
    private final VaultKeyStore vault;
    private final JsonMapper mapper;
    private final TransactionalOperator transactions;

    public MedicalCardService(MedicalCardRepository cards, EhrVersionRepository versions,
            CardAuditEventRepository audit, PqEncryptionService encryption, VaultKeyStore vault,
            JsonMapper mapper, TransactionalOperator transactions) {
        this.cards = cards;
        this.versions = versions;
        this.audit = audit;
        this.encryption = encryption;
        this.vault = vault;
        this.mapper = mapper;
        this.transactions = transactions;
    }

    public Mono<CardAssignmentResponse> assign(CardAssignmentRequest request, String actor) {
        return Mono.fromCallable(encryption::generateCardKeyPair).subscribeOn(Schedulers.parallel())
                .flatMap(keyPair -> {
                    byte[] privateKey = keyPair.privateKey();
                    AtomicBoolean vaultWritten = new AtomicBoolean();
                    Mono<CardAssignmentResponse> work = transactions.transactional(
                            cards.insertIfAbsent(new MedicalCard(request.patientId(), request.doctorSubject(), keyPair.publicKey()))
                                    .flatMap(inserted -> inserted == 1
                                            ? vault.createCardPrivateKey(request.patientId(), privateKey)
                                                    .doOnSuccess(ignored -> vaultWritten.set(true))
                                            : Mono.error(conflict("The patient already has an assigned medical card")))
                                    .then(cards.findById(request.patientId()))
                                    .switchIfEmpty(Mono.error(conflict("Card reservation was lost")))
                                    .flatMap(card -> audit.insert(new CardAuditEvent(card.patientId(), actor, "ASSIGN", "CARD",
                                                    card.patientId(), null, jsonDetails("doctorSubject", request.doctorSubject())))
                                            .thenReturn(new CardAssignmentResponse(card.patientId(), card.assignedDoctorSub(),
                                                    card.createdAt(), "ML-KEM-768 + AES-256-GCM"))));
                    return work.onErrorResume(error -> {
                        Mono<Void> cleanup = vaultWritten.get()
                                ? vault.deleteCardPrivateKey(request.patientId()).onErrorComplete()
                                : Mono.empty();
                        return cleanup.then(Mono.error(error));
                    }).doFinally(signal -> Arrays.fill(privateKey, (byte) 0));
                });
    }

    public Mono<List<AssignedCardResponse>> assignedCards(String doctorSubject) {
        return cards.findAllByAssignedDoctorSubOrderByCreatedAtDesc(doctorSubject)
                .map(card -> new AssignedCardResponse(card.patientId(), card.currentEhrVersion(), card.createdAt()))
                .collectList();
    }

    public Mono<PatientEhrDto> readEhr(UUID patientId, String doctorSubject) {
        return requireAssignedCard(patientId, doctorSubject)
                .flatMap(card -> versions.findByPatientIdAndVersionNumber(patientId, card.currentEhrVersion())
                        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical record not found"))))
                .flatMap(this::decryptEhrAsync);
    }

    public Mono<PatientEhrDto> readEhrVersion(UUID patientId, int version, String doctorSubject) {
        return requireAssignedCard(patientId, doctorSubject).then(versions.findByPatientIdAndVersionNumber(patientId, version)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Record version not found"))))
                .flatMap(this::decryptEhrAsync);
    }

    public Mono<EhrVersionResponse> writeEhr(UUID patientId, PatientEhrDto record, String doctorSubject, int expectedVersion) {
        if (!patientId.equals(record.patientId())) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Record patientId must match the card"));
        }
        Mono<EhrVersionResponse> operation = requireAssignedCardForUpdate(patientId, doctorSubject)
                .flatMap(card -> {
                    if (card.currentEhrVersion() != expectedVersion) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                "The card changed after it was loaded. Reload it before saving."));
                    }
                    Mono<Optional<PatientEhrDto>> previous = card.currentEhrVersion() == 0
                            ? Mono.just(Optional.empty())
                            : versions.findByPatientIdAndVersionNumber(patientId, card.currentEhrVersion())
                                    .flatMap(this::decryptEhrAsync).map(Optional::of);
                    return previous.flatMap(before -> saveEhrVersion(card, record, doctorSubject,
                            changedFields(before.orElse(null), record), expectedVersion));
                });
        return transactions.transactional(operation);
    }

    public Mono<List<EhrVersionResponse>> ehrHistory(UUID patientId, String doctorSubject) {
        return requireAssignedCard(patientId, doctorSubject).thenMany(versions.findAllByPatientIdOrderByVersionNumberDesc(patientId))
                .map(this::toVersionResponse).collectList();
    }

    public Mono<EhrVersionResponse> restoreEhr(UUID patientId, int versionNumber, String doctorSubject) {
        Mono<EhrVersionResponse> operation = requireAssignedCardForUpdate(patientId, doctorSubject)
                .flatMap(card -> versions.findByPatientIdAndVersionNumber(patientId, versionNumber)
                        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Record version not found")))
                        .flatMap(this::decryptEhrAsync)
                        .flatMap(restored -> saveEhrVersion(card, restored, doctorSubject,
                                "{\"restoredFromVersion\":" + versionNumber + "}", card.currentEhrVersion())));
        return transactions.transactional(operation);
    }

    public Mono<List<AuditEventResponse>> auditHistory(UUID patientId, String doctorSubject) {
        return requireAssignedCard(patientId, doctorSubject).thenMany(audit.findAllByPatientIdOrderByOccurredAtDesc(patientId))
                .map(event -> new AuditEventResponse(event.id(), event.actorSub(), event.action(), event.resourceType(),
                        event.resourceId(), event.versionNumber(), event.details(), event.occurredAt()))
                .collectList();
    }

    public Mono<MedicalCard> requireAssignedCard(UUID patientId, String doctorSubject) {
        return cards.findById(patientId).filter(card -> card.assignedDoctorSub().equals(doctorSubject))
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical card not found")));
    }

    public Mono<MedicalCard> requireAssignedCardForUpdate(UUID patientId, String doctorSubject) {
        return cards.findForUpdate(patientId).filter(card -> card.assignedDoctorSub().equals(doctorSubject))
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Medical card not found")));
    }

    private PatientEhrDto decryptEhr(EhrVersion version, byte[] privateKey) {
        byte[] plaintext = null;
        try {
            plaintext = encryption.decrypt(privateKey,
                    new EncryptedPayload(version.encapsulation(), version.nonce(), version.ciphertext()),
                    version.patientId(), version.patientId(), version.versionNumber());
            return mapper.readValue(plaintext, PatientEhrDto.class);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Medical record version is corrupted or has an unsupported schema");
        } finally {
            if (plaintext != null) Arrays.fill(plaintext, (byte) 0);
        }
    }

    private Mono<PatientEhrDto> decryptEhrAsync(EhrVersion version) {
        return vault.readCardPrivateKey(version.patientId())
                .flatMap(privateKey -> Mono.fromCallable(() -> decryptEhr(version, privateKey))
                        .subscribeOn(Schedulers.parallel())
                        .doFinally(signal -> Arrays.fill(privateKey, (byte) 0)));
    }

    private Mono<EhrVersionResponse> saveEhrVersion(MedicalCard card, PatientEhrDto record, String actor,
            String summary, int expectedCurrentVersion) {
        int nextVersion = expectedCurrentVersion + 1;
        return Mono.fromCallable(() -> {
                    byte[] plaintext = mapper.writeValueAsBytes(record);
                    try {
                        EncryptedPayload payload = encryption.encrypt(card.publicKey(), plaintext,
                                card.patientId(), card.patientId(), nextVersion);
                        return new EhrVersion(card.patientId(), nextVersion, payload.encapsulation(), payload.nonce(),
                                payload.ciphertext(), summary, actor);
                    } finally { Arrays.fill(plaintext, (byte) 0); }
                }).subscribeOn(Schedulers.parallel())
                .flatMap(versions::insert)
                .flatMap(saved -> cards.updateCurrentVersion(card.patientId(), actor, expectedCurrentVersion, nextVersion)
                        .flatMap(updated -> updated ? audit.insert(new CardAuditEvent(card.patientId(), actor, "WRITE", "EHR",
                                        card.patientId(), nextVersion, summary)).thenReturn(toVersionResponse(saved))
                                : Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                        "The card changed concurrently. Reload it before saving."))));
    }

    private String changedFields(PatientEhrDto previous, PatientEhrDto current) {
        JsonNode now = mapper.valueToTree(current);
        JsonNode before = previous == null ? null : mapper.valueToTree(previous);
        List<String> changed = new ArrayList<>();
        Arrays.stream(PatientEhrDto.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName)
                .filter(field -> before == null || !Objects.equals(now.get(field), before.get(field)))
                .forEach(changed::add);
        try { return mapper.writeValueAsString(changed); }
        catch (Exception exception) { throw new IllegalStateException("Could not record changed fields", exception); }
    }

    private EhrVersionResponse toVersionResponse(EhrVersion version) {
        return new EhrVersionResponse(version.patientId(), version.versionNumber(), version.actorSub(),
                version.changeSummary(), version.createdAt());
    }

    private String jsonDetails(String key, String value) {
        try { return mapper.writeValueAsString(java.util.Map.of(key, value)); }
        catch (Exception exception) { return "{}"; }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
