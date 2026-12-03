package com.medical.trustedapp.doctor;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import com.medical.trustedapp.api.CreateDoctorRequest;
import com.medical.trustedapp.api.DoctorCreatedResponse;
import com.medical.trustedapp.api.DoctorCredentialInput;
import com.medical.trustedapp.api.DoctorPublicProfile;
import com.medical.trustedapp.api.DoctorServiceInput;
import com.medical.trustedapp.keycloak.KeycloakAdminClient;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class DoctorService {
    private final DoctorRepository doctors;
    private final KeycloakAdminClient keycloak;
    private final JsonMapper objectMapper;

    public DoctorService(DoctorRepository doctors, KeycloakAdminClient keycloak, JsonMapper objectMapper) {
        this.doctors = doctors;
        this.keycloak = keycloak;
        this.objectMapper = objectMapper;
    }

    public Mono<DoctorCreatedResponse> create(CreateDoctorRequest request) {
        final String servicesJson;
        final String credentialsJson;
        try {
            servicesJson = objectMapper.writeValueAsString(request.services());
            credentialsJson = objectMapper.writeValueAsString(request.credentials());
        } catch (JacksonException exception) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid public doctor profile"));
        }

        return keycloak.createDoctorAccount(request)
                .flatMap(subject -> doctors.save(new DoctorEntity(subject,
                                request.username(), request.email(), request.firstName(), request.lastName(),
                                request.middleName(), request.phone(), request.specialization(), request.licenseNumber(),
                                request.biography(), request.photoUrl(), request.publicEmail(), request.publicPhone(),
                                request.officeAddress(), request.experienceYears(), servicesJson, credentialsJson, true))
                        .map(doctor -> new DoctorCreatedResponse(doctor.id(), subject, doctor.username(), doctor.email(),
                                doctor.specialization(), doctor.licenseNumber()))
                        .onErrorResume(exception -> keycloak.deleteUser(subject)
                                .onErrorComplete()
                                .then(Mono.defer(() -> exception instanceof DataIntegrityViolationException
                                        ? Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                                "A doctor with this username, email, phone, license, or Keycloak subject already exists"))
                                        : Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                                                "Doctor profile persistence failed; the Keycloak account was rolled back"))))));
    }

    public Flux<DoctorPublicProfile> publicProfiles() {
        return doctors.findPublishedProfiles().map(doctor -> {
            try {
                return new DoctorPublicProfile(doctor.id(), doctor.firstName() + " " + doctor.lastName(),
                        doctor.specialization(), doctor.biography(), doctor.photoUrl(), doctor.publicEmail(),
                        doctor.publicPhone(), doctor.officeAddress(), doctor.experienceYears(),
                        objectMapper.readValue(doctor.servicesJson(), new TypeReference<List<DoctorServiceInput>>() {}),
                        objectMapper.readValue(doctor.credentialsJson(), new TypeReference<List<DoctorCredentialInput>>() {}));
            } catch (JacksonException exception) {
                throw new IllegalStateException("Stored public doctor profile is invalid", exception);
            }
        });
    }
}
