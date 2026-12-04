package com.medical.sensitive_data_repository.vault;

import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import tools.jackson.databind.JsonNode;

@Component
public class VaultKeyStore {
    private final WebClient client;
    private final String token;
    private final String mount;

    public VaultKeyStore(WebClient.Builder builder,
            @Value("${app.vault.address}") String address,
            @Value("${app.vault.token}") String token,
            @Value("${app.vault.kv-mount}") String mount,
            @Value("${app.vault.connect-timeout:PT1S}") Duration connectTimeout,
            @Value("${app.vault.read-timeout:PT2S}") Duration readTimeout) {
        HttpClient http = HttpClient.create()
                .option(io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.toIntExact(connectTimeout.toMillis()))
                .responseTimeout(readTimeout);
        this.client = builder.clone().baseUrl(address)
                .clientConnector(new ReactorClientHttpConnector(http)).build();
        this.token = token;
        this.mount = mount;
    }

    public Mono<Void> createCardPrivateKey(UUID patientId, byte[] privateKey) {
        if (token == null || token.isBlank()) return Mono.error(credentialsMissing());
        Map<String, Object> body = Map.of(
                "options", Map.of("cas", 0),
                "data", Map.of("mlkemPrivateKey", Base64.getEncoder().encodeToString(privateKey)));
        return client.post().uri(path(patientId)).header("X-Vault-Token", token)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body).retrieve().toBodilessEntity()
                .then().onErrorMap(error -> unavailable("Vault could not store the medical-card decryption key", error));
    }

    public Mono<Void> deleteCardPrivateKey(UUID patientId) {
        if (token == null || token.isBlank()) return Mono.error(credentialsMissing());
        return client.delete().uri("/v1/" + mount + "/metadata/medical/cards/" + patientId)
                .header("X-Vault-Token", token).retrieve().toBodilessEntity().then()
                .onErrorResume(WebClientResponseException.NotFound.class, ignored -> Mono.empty())
                .onErrorMap(error -> unavailable("Vault could not remove an abandoned medical-card key", error));
    }

    public Mono<Void> verifyAvailable() {
        if (token == null || token.isBlank()) return Mono.error(credentialsMissing());
        return client.get().uri("/v1/sys/health?standbyok=true").header("X-Vault-Token", token)
                .retrieve().toBodilessEntity().then();
    }

    public Mono<byte[]> readCardPrivateKey(UUID patientId) {
        if (token == null || token.isBlank()) return Mono.error(credentialsMissing());
        return client.get().uri(path(patientId)).header("X-Vault-Token", token).retrieve()
                .bodyToMono(JsonNode.class)
                .map(response -> response.path("data").path("data").path("mlkemPrivateKey").asString(""))
                .filter(encoded -> !encoded.isBlank())
                .switchIfEmpty(Mono.error(new IllegalStateException("No private key in Vault response")))
                .map(Base64.getDecoder()::decode)
                .onErrorMap(error -> unavailable("Vault could not issue the medical-card decryption key", error));
    }

    private String path(UUID patientId) {
        return "/v1/" + mount + "/data/medical/cards/" + patientId;
    }

    private static ResponseStatusException credentialsMissing() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Vault credentials are not configured");
    }

    private static RuntimeException unavailable(String message, Throwable cause) {
        if (cause instanceof ResponseStatusException status) return status;
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, message, cause);
    }
}
