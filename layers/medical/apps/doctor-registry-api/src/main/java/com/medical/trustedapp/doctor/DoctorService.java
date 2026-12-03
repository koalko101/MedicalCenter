package com.medical.trustedapp.doctor;

import org.springframework.stereotype.Service;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Mono;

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

    public Mono<DoctorCreatedResponse> create(CreateDoctorRequest request) {
        return keycloak.createDoctorAccount(request)
                .flatMap(subject -> doctors.save(new DoctorEntity(subject,
                                request.username(), request.email(), request.firstName(), request.lastName(),
                                request.middleName(), request.phone(), request.specialization(), request.licenseNumber()))
                        .map(doctor -> new DoctorCreatedResponse(doctor.id(), subject, doctor.username(), doctor.email(),
                                doctor.specialization(), doctor.licenseNumber()))
                        .onErrorResume(exception ->
                                keycloak.deleteUser(subject)
                                        .onErrorComplete()
                                        .then(Mono.defer(() -> exception instanceof DataIntegrityViolationException
                                                ? Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                                        "A doctor with this username, email, phone, license, or Keycloak subject already exists"))
                                                : Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                                                        "Doctor profile persistence failed; the Keycloak account was rolled back"))))));
    }
}
