package com.medical.sensitive_data_repository.vault;

import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import tools.jackson.databind.JsonNode;

@Component
public class VaultKeyStore {
    private final RestClient client;
    private final String token;
    private final String mount;

    public VaultKeyStore(RestClient.Builder builder,
            @Value("${app.vault.address}") String address,
            @Value("${app.vault.token}") String token,
            @Value("${app.vault.kv-mount}") String mount,
            @Value("${app.vault.connect-timeout:PT1S}") Duration connectTimeout,
            @Value("${app.vault.read-timeout:PT2S}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        this.client = builder.baseUrl(address).requestFactory(requestFactory).build();
        this.token = token;
        this.mount = mount;
    }

    public void createCardPrivateKey(UUID patientId, byte[] privateKey) {
        requireToken();
        String path = path(patientId);
        Map<String, Object> body = Map.of(
                "options", Map.of("cas", 0),
                "data", Map.of("mlkemPrivateKey", Base64.getEncoder().encodeToString(privateKey)));
        try {
            client.post().uri(path).header("X-Vault-Token", token).contentType(MediaType.APPLICATION_JSON)
                    .body(body).retrieve().toBodilessEntity();
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Vault could not store the medical-card decryption key");
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Vault is temporarily unavailable");
        }
    }

    public void verifyAvailable() {
        client.get().uri("/v1/sys/health?standbyok=true").retrieve().toBodilessEntity();
    }

    public byte[] readCardPrivateKey(UUID patientId) {
        requireToken();
        try {
            JsonNode response = client.get().uri(path(patientId))
                    .header("X-Vault-Token", token).retrieve().body(JsonNode.class);
            String encoded = response == null ? "" : response.path("data").path("data")
                    .path("mlkemPrivateKey").asText("");
            if (encoded.isBlank()) throw new IllegalStateException("No private key in Vault response");
            return Base64.getDecoder().decode(encoded);
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Vault could not issue the medical-card decryption key");
        }
    }

    private String path(UUID patientId) {
        return "/v1/" + mount + "/data/medical/cards/" + patientId;
    }

    private void requireToken() {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Vault credentials are not configured");
        }
    }
}
