package com.medical.sensitive_data_repository.repository;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.medical.sensitive_data_repository.domain.MedicalCard;

import jakarta.persistence.LockModeType;

public interface MedicalCardRepository extends JpaRepository<MedicalCard, UUID> {
    List<MedicalCard> findAllByAssignedDoctorSubOrderByCreatedAtDesc(String assignedDoctorSub);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from MedicalCard c where c.patientId = :patientId")
    Optional<MedicalCard> findForUpdate(@Param("patientId") UUID patientId);
}
