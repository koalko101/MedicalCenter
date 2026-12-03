package com.medical.sensitive_data_repository.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.medical.sensitive_data_repository.domain.CardAuditEvent;

public interface CardAuditEventRepository extends JpaRepository<CardAuditEvent, UUID> {
    List<CardAuditEvent> findAllByPatientIdOrderByOccurredAtDesc(UUID patientId);
}
