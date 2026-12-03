package com.medical.sensitive_data_repository.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.medical.sensitive_data_repository.domain.MedicalFileVersion;

public interface MedicalFileVersionRepository extends JpaRepository<MedicalFileVersion, UUID> {
    Optional<MedicalFileVersion> findTopByPatientIdAndFileIdOrderByVersionNumberDesc(UUID patientId, UUID fileId);
    Optional<MedicalFileVersion> findByPatientIdAndFileIdAndVersionNumber(UUID patientId, UUID fileId, int versionNumber);
    List<MedicalFileVersion> findAllByPatientIdAndFileIdOrderByVersionNumberDesc(UUID patientId, UUID fileId);

    @Query("select f from MedicalFileVersion f where f.patientId = :patientId and f.versionNumber = "
            + "(select max(latest.versionNumber) from MedicalFileVersion latest where latest.patientId = f.patientId "
            + "and latest.fileId = f.fileId) and f.deleted = false order by f.createdAt desc")
    List<MedicalFileVersion> findActiveFiles(@Param("patientId") UUID patientId);
}
