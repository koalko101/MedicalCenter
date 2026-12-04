package com.medical.trustedapp;

import java.awt.Desktop;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;

final class OidcLogin {
    private static final int CALLBACK_PORT = 18473;
    private static final String CALLBACK_PATH = "/callback";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String issuer;
    private final String clientId;

    OidcLogin(String issuer, String clientId) {
        this.issuer = issuer.replaceAll("/$", "");
        this.clientId = clientId;
    }

    CompletableFuture<String> signIn() {
        CompletableFuture<String> result = new CompletableFuture<>();
        try {
            String state = randomUrlSafe(32);
            String verifier = randomUrlSafe(48);
            var authorizationCodes = new LinkedBlockingQueue<String>();
            String challenge = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            URI redirect = URI.create("http://127.0.0.1:" + CALLBACK_PORT + CALLBACK_PATH);
            HttpServer callback = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), CALLBACK_PORT), 0);
            callback.createContext(CALLBACK_PATH, exchange -> {
                try (exchange) {
                    var rawQuery = exchange.getRequestURI().getRawQuery() == null
                            ? "" : exchange.getRequestURI().getRawQuery();
                    var params = java.util.Arrays.stream(rawQuery.split("&"))
                            .map(part -> part.split("=", 2))
                            .filter(pair -> pair.length == 2)
                            .collect(java.util.stream.Collectors.toMap(
                                    pair -> java.net.URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                                    pair -> java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8),
                                    (a, b) -> a));
                    if (!state.equals(params.get("state"))) {
                        respond(exchange, 400, "Вход не подтверждён. Закройте окно и повторите попытку.");
                        authorizationCodes.offer("");
                        result.completeExceptionally(new SecurityException("OIDC state mismatch"));
                        return;
                    }
                    if (params.containsKey("error")) {
                        respond(exchange, 401, "Вход отменён. Вернитесь в приложение.");
                        authorizationCodes.offer("");
                        result.completeExceptionally(new SecurityException("OIDC authorization was rejected"));
                        return;
                    }
                    respond(exchange, 200, "Вход выполнен. Можно вернуться в Med Center.");
                    if (params.get("code") == null || !authorizationCodes.offer(params.get("code"))) {
                        authorizationCodes.offer("");
                        result.completeExceptionally(new IOException("Authorization code was missing"));
                        return;
                    }
                    exchange.getHttpContext().getServer().stop(1);
                }
            });
            callback.start();
            URI auth = URI.create(issuer + "/protocol/openid-connect/auth?response_type=code"
                    + "&client_id=" + enc(clientId)
                    + "&redirect_uri=" + enc(redirect.toString())
                    + "&scope=" + enc("openid profile")
                    + "&state=" + enc(state)
                    + "&code_challenge=" + enc(challenge)
                    + "&code_challenge_method=S256");
            Desktop.getDesktop().browse(auth);
            CompletableFuture.runAsync(() -> exchangeCode(callback, redirect, verifier, result, authorizationCodes));
        } catch (Exception exception) {
            result.completeExceptionally(exception);
        }
        return result;
    }

    private void exchangeCode(HttpServer server, URI redirect, String verifier, CompletableFuture<String> result,
            LinkedBlockingQueue<String> authorizationCodes) {
        try {
            String code = authorizationCodes.poll(3, TimeUnit.MINUTES);
            if (code == null || code.isBlank()) throw new IOException("No valid authorization response received");
            String form = "grant_type=authorization_code&client_id=" + enc(clientId)
                    + "&code=" + enc(code) + "&redirect_uri=" + enc(redirect.toString())
                    + "&code_verifier=" + enc(verifier);
            HttpRequest request = HttpRequest.newBuilder(URI.create(issuer + "/protocol/openid-connect/token"))
                    .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IOException("Keycloak token exchange failed");
            String token = json.readTree(response.body()).path("access_token").asString("");
            if (token.isBlank()) throw new IOException("Keycloak did not return an access token");
            result.complete(token);
        } catch (Exception exception) {
            result.completeExceptionally(exception);
        } finally {
            server.stop(0);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = ("<!doctype html><meta charset=utf-8><title>Med Center</title><p>" + message + "</p>")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    private static String randomUrlSafe(int size) {
        byte[] value = new byte[size];
        new SecureRandom().nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
