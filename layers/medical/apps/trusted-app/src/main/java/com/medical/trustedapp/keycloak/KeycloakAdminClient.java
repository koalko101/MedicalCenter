package com.medical.trustedapp.keycloak;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.medical.trustedapp.api.CreateDoctorRequest;

@Component
public class KeycloakAdminClient {
    private static final String DOCTOR_ROLE = "DOCTOR";

    private final RestClient client;
    private final String realm;
    private final String clientId;
    private final String clientSecret;
    private volatile CachedToken cachedToken;

    public KeycloakAdminClient(
            RestClient.Builder builder,
            @Value("${app.keycloak.base-url}") String baseUrl,
            @Value("${app.keycloak.realm:clinic}") String realm,
            @Value("${app.keycloak.client-id:trusted-app}") String clientId,
            @Value("${app.keycloak.client-secret}") String clientSecret,
            @Value("${app.keycloak.connect-timeout:PT3S}") Duration connectTimeout,
            @Value("${app.keycloak.read-timeout:PT10S}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        this.client = builder.baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.realm = realm;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public String createDoctorAccount(CreateDoctorRequest request) {
        Map<String, Object> credential = Map.of(
                "type", "password",
                "value", request.temporaryPassword(),
                "temporary", true);
        Map<String, Object> user = Map.of(
                "username", request.username(),
                "email", request.email(),
                "firstName", request.firstName(),
                "lastName", request.lastName(),
                "enabled", true,
                "emailVerified", true,
                "credentials", List.of(credential));

        try {
            var response = client.post()
                    .uri("/admin/realms/{realm}/users", realm)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();

            String subject = userId(response.getHeaders().getLocation());
            try {
                assignDoctorRole(subject);
            } catch (RuntimeException exception) {
                deleteUser(subject);
                throw exception;
            }
            return subject;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 409) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A Keycloak account with this username or email already exists");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Keycloak rejected the doctor account request");
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Keycloak is temporarily unavailable");
        }
    }

    public void deleteUser(String subject) {
        try {
            client.delete()
                    .uri("/admin/realms/{realm}/users/{id}", realm, subject)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException ignored) {
            // The database transaction will fail either way; keep the original failure.
        }
    }

    private void assignDoctorRole(String subject) {
        Map<String, Object> role = client.get()
                .uri("/admin/realms/{realm}/roles/{role}", realm, DOCTOR_ROLE)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                .retrieve()
                .body(Map.class);

        if (role == null || role.get("id") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Keycloak DOCTOR role is missing");
        }

        client.post()
                .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", realm, subject)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(List.of(Map.of("id", role.get("id"), "name", DOCTOR_ROLE)))
                .retrieve()
                .toBodilessEntity();
    }

    private synchronized String accessToken() {
        if (cachedToken != null && cachedToken.validUntil().isAfter(Instant.now())) {
            return cachedToken.value();
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        TokenResponse token = client.post()
                .uri("/realms/{realm}/protocol/openid-connect/token", realm)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse.class);

        if (token == null || token.accessToken() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Keycloak did not return a service token");
        }
        long cacheSeconds = Math.max(1, token.expiresIn() - 30);
        cachedToken = new CachedToken(token.accessToken(), Instant.now().plusSeconds(cacheSeconds));
        return cachedToken.value();
    }

    private String userId(URI location) {
        if (location == null || location.getPath() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Keycloak created a user without returning its identifier");
        }
        String path = location.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private record CachedToken(String value, Instant validUntil) { }

    private record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") long expiresIn) { }
}
