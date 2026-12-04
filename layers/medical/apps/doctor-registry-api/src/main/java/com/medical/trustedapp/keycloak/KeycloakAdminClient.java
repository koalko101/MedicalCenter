package com.medical.trustedapp.keycloak;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;

import com.medical.trustedapp.api.CreateDoctorRequest;

import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import tools.jackson.databind.JsonNode;

@Component
public class KeycloakAdminClient {
    private static final String DOCTOR_ROLE = "DOCTOR";

    private final WebClient client;
    private final String realm;
    private final String clientId;
    private final String clientSecret;
    private volatile CachedToken cachedToken;
    private Mono<String> tokenRequest;

    public KeycloakAdminClient(WebClient.Builder builder,
            @Value("${app.keycloak.base-url}") String baseUrl,
            @Value("${app.keycloak.realm:clinic}") String realm,
            @Value("${app.keycloak.client-id:doctor-registry-api}") String clientId,
            @Value("${app.keycloak.client-secret}") String clientSecret,
            @Value("${app.keycloak.connect-timeout:PT3S}") Duration connectTimeout,
            @Value("${app.keycloak.read-timeout:PT10S}") Duration readTimeout) {
        HttpClient http = HttpClient.create()
                .option(io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.toIntExact(connectTimeout.toMillis()))
                .responseTimeout(readTimeout);
        this.client = builder.clone().baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(http)).build();
        this.realm = realm;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public Mono<String> createDoctorAccount(CreateDoctorRequest request) {
        Map<String, Object> user = Map.of(
                "username", request.username(),
                "email", request.email(),
                "firstName", request.firstName(),
                "lastName", request.lastName(),
                "enabled", true,
                "emailVerified", true,
                "credentials", List.of(Map.of("type", "password", "value", request.temporaryPassword(), "temporary", true)));

        return accessToken().flatMap(token -> client.post().uri("/admin/realms/{realm}/users", realm)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).bodyValue(user).retrieve()
                        .onStatus(status -> status.value() == 409, response -> Mono.error(new ResponseStatusException(
                                HttpStatus.CONFLICT, "A Keycloak account with this username or email already exists")))
                        .onStatus(status -> status.isError(), response -> Mono.error(new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY, "Keycloak rejected the doctor account request")))
                        .toBodilessEntity())
                .map(response -> userId(response.getHeaders().getLocation()))
                .flatMap(subject -> assignDoctorRole(subject)
                        .thenReturn(subject)
                        .onErrorResume(error -> deleteUser(subject).onErrorComplete().then(Mono.error(error))))
                .onErrorMap(error -> error instanceof ResponseStatusException ? error
                        : new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                                "Keycloak is temporarily unavailable", error));
    }

    public Mono<Void> deleteUser(String subject) {
        return accessToken().flatMap(token -> client.delete()
                .uri("/admin/realms/{realm}/users/{id}", realm, subject)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .onStatus(status -> status.isError(), response -> Mono.error(new IllegalStateException("Keycloak delete failed")))
                .toBodilessEntity()).then();
    }

    private Mono<Void> assignDoctorRole(String subject) {
        return accessToken().flatMap(token -> client.get()
                        .uri("/admin/realms/{realm}/roles/{role}", realm, DOCTOR_ROLE)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).retrieve()
                        .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() { }))
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Keycloak DOCTOR role is missing")))
                .flatMap(role -> {
                    Object id = role.get("id");
                    if (id == null) return Mono.error(new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "Keycloak DOCTOR role is missing"));
                    return accessToken().flatMap(token -> client.post()
                            .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", realm, subject)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .bodyValue(List.of(Map.of("id", id, "name", DOCTOR_ROLE)))
                            .retrieve()
                            .onStatus(status -> status.isError(), response -> Mono.error(new ResponseStatusException(
                                    HttpStatus.BAD_GATEWAY, "Keycloak could not assign the DOCTOR role")))
                            .toBodilessEntity()).then();
                });
    }

    private synchronized Mono<String> accessToken() {
        CachedToken cached = cachedToken;
        if (cached != null && cached.validUntil().isAfter(Instant.now())) return Mono.just(cached.value());
        if (tokenRequest != null) return tokenRequest;

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        Mono<String> request = client.post().uri("/realms/{realm}/protocol/openid-connect/token", realm)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).bodyValue(form).retrieve()
                .onStatus(status -> status.isError(), response -> Mono.error(new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE, "Keycloak service credentials are unavailable")))
                .bodyToMono(JsonNode.class)
                .map(body -> {
                    String value = body.path("access_token").asString("");
                    if (value.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "Keycloak did not return a service token");
                    long lifetime = Math.max(1, body.path("expires_in").asLong(60) - 30);
                    cachedToken = new CachedToken(value, Instant.now().plusSeconds(lifetime));
                    return value;
                })
                .doFinally(signal -> tokenRequest = null)
                .cache();
        tokenRequest = request;
        return request;
    }

    private String userId(java.net.URI location) {
        if (location == null || location.getPath() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Keycloak created a user without returning its identifier");
        }
        String path = location.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private record CachedToken(String value, Instant validUntil) { }
}
