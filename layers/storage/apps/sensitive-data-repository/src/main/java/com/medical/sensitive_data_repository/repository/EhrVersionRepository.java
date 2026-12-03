package com.medical.sensitive_data_repository.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.medical.sensitive_data_repository.domain.EhrVersion;

public interface EhrVersionRepository extends JpaRepository<EhrVersion, UUID> {
    List<EhrVersion> findAllByPatientIdOrderByVersionNumberDesc(UUID patientId);
    Optional<EhrVersion> findByPatientIdAndVersionNumber(UUID patientId, int versionNumber);
}
