package com.medical.trustedapp.doctor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.medical.trustedapp.api.CreateDoctorRequest;
import com.medical.trustedapp.api.DoctorCreatedResponse;
import com.medical.trustedapp.keycloak.KeycloakAdminClient;

@Service
public class DoctorService {
    private final DoctorRepository doctors;
    private final KeycloakAdminClient keycloak;

    public DoctorService(DoctorRepository doctors, KeycloakAdminClient keycloak) {
        this.doctors = doctors;
        this.keycloak = keycloak;
    }

    @Transactional
    public DoctorCreatedResponse create(CreateDoctorRequest request) {
        String subject = keycloak.createDoctorAccount(request);
        try {
            DoctorEntity doctor = doctors.saveAndFlush(new DoctorEntity(
                    subject,
                    request.username(),
                    request.email(),
                    request.firstName(),
                    request.lastName(),
                    request.middleName(),
                    request.phone(),
                    request.specialization(),
                    request.licenseNumber()));
            return new DoctorCreatedResponse(doctor.getId(), subject, doctor.getUsername(), doctor.getEmail(),
                    doctor.getSpecialization(), doctor.getLicenseNumber());
        } catch (DataIntegrityViolationException exception) {
            keycloak.deleteUser(subject);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A doctor with this username, email, phone, license, or Keycloak subject already exists");
        }
    }
}
