package com.medical.trustedapp;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class ClinicApiClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final URI base;
    private final AtomicReference<String> accessToken = new AtomicReference<>();

    ClinicApiClient(String baseUrl) {
        this.base = URI.create(baseUrl.replaceAll("/$", ""));
    }

    void setAccessToken(String token) { accessToken.set(token); }
    void clearAccessToken() { accessToken.set(null); }

    JsonNode get(String path) throws IOException, InterruptedException {
        return request("GET", path, null, null);
    }

    JsonNode post(String path, JsonNode body) throws IOException, InterruptedException {
        return request("POST", path, body.toString(), "application/json");
    }

    JsonNode put(String path, JsonNode body) throws IOException, InterruptedException {
        return request("PUT", path, body.toString(), "application/json");
    }

    JsonNode putVersioned(String path, JsonNode body, int expectedVersion) throws IOException, InterruptedException {
        HttpRequest request = authorized(HttpRequest.newBuilder(resolve(path))
                .header("Content-Type", "application/json")
                .header("If-Match", "\"" + expectedVersion + "\"")
                .PUT(HttpRequest.BodyPublishers.ofString(body.toString()))).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        requireSuccess(response.statusCode(), response.body());
        return response.body().isBlank() ? json.readTree("null") : json.readTree(response.body());
    }

    void delete(String path) throws IOException, InterruptedException {
        HttpRequest request = authorized(HttpRequest.newBuilder(resolve(path)).DELETE()).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        requireSuccess(response.statusCode(), response.body());
    }

    JsonNode upload(UUID patientId, Path file) throws IOException, InterruptedException {
        String boundary = "medcenter-" + UUID.randomUUID();
        String filename = file.getFileName().toString().replace("\"", "_").replace("\r", "_").replace("\n", "_");
        String contentType = java.nio.file.Files.probeContentType(file);
        if (contentType == null) contentType = "application/octet-stream";
        byte[] prefix = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        var publisher = HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(prefix),
                HttpRequest.BodyPublishers.ofFile(file), HttpRequest.BodyPublishers.ofByteArray(suffix));
        HttpRequest request = authorized(HttpRequest.newBuilder(resolve("/api/v1/cards/" + patientId + "/files"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary).POST(publisher)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        requireSuccess(response.statusCode(), response.body());
        return json.readTree(response.body());
    }

    void download(UUID patientId, UUID fileId, Path destination) throws IOException, InterruptedException {
        downloadPath("/api/v1/cards/" + patientId + "/files/" + fileId, destination);
    }

    void downloadVersion(UUID patientId, UUID fileId, int version, Path destination) throws IOException, InterruptedException {
        downloadPath("/api/v1/cards/" + patientId + "/files/" + fileId + "/versions/" + version, destination);
    }

    private void downloadPath(String path, Path destination) throws IOException, InterruptedException {
        HttpRequest request = authorized(HttpRequest.newBuilder(resolve(path)).GET()).build();
        HttpResponse<Path> response = http.send(request, HttpResponse.BodyHandlers.ofFile(destination));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            java.nio.file.Files.deleteIfExists(destination);
            requireSuccess(response.statusCode(), "File download failed");
        }
    }

    private JsonNode request(String method, String path, String body, String contentType)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(resolve(path)).timeout(Duration.ofMinutes(10));
        if (body == null) builder.GET();
        else builder.header("Content-Type", contentType).method(method, HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> response = http.send(authorized(builder).build(), HttpResponse.BodyHandlers.ofString());
        requireSuccess(response.statusCode(), response.body());
        return response.body().isBlank() ? json.readTree("null") : json.readTree(response.body());
    }

    private HttpRequest.Builder authorized(HttpRequest.Builder builder) {
        String token = accessToken.get();
        if (token == null || token.isBlank()) throw new IllegalStateException("Sign in is required");
        return builder.header("Authorization", "Bearer " + token);
    }

    private URI resolve(String path) { return base.resolve(path.startsWith("/") ? path.substring(1) : path); }

    private static void requireSuccess(int status, String body) throws IOException {
        if (status == 401 || status == 403) throw new IOException("Нет прав на эту операцию. Переподключитесь или обратитесь к администратору.");
        if (status < 200 || status >= 300) throw new IOException("API ответил HTTP " + status + ": " + safeMessage(body));
    }

    private static String safeMessage(String value) {
        if (value == null || value.isBlank()) return "операция не выполнена";
        return value.length() > 400 ? value.substring(0, 400) : value;
    }
}
