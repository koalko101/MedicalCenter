package com.medical.trustedapp;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Properties;

/** Resolves the desktop app's API and OIDC endpoints from one baked-in root domain. */
record DesktopConfig(String apiBaseUrl, String oidcIssuer) {
    private static final String LOCAL_API = "http://localhost:8084";
    private static final String LOCAL_ISSUER = "http://localhost:8080/realms/clinic";

    static DesktopConfig load() {
        Properties properties = new Properties();
        try (InputStream input = DesktopConfig.class.getResourceAsStream("/med-center.properties")) {
            if (input != null) properties.load(input);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read application configuration", exception);
        }

        String domain = System.getenv("MED_CENTER_DOMAIN");
        if (domain == null || domain.isBlank()) domain = properties.getProperty("domain", "");
        domain = domain.trim();
        if (domain.isEmpty()) return new DesktopConfig(LOCAL_API, LOCAL_ISSUER);

        URI host = validateDomain(domain);
        String normalizedDomain = host.getHost();
        return new DesktopConfig("https://api." + normalizedDomain,
                "https://auth." + normalizedDomain + "/realms/clinic");
    }

    private static URI validateDomain(String domain) {
        if (domain.contains("://") || domain.contains("/") || domain.contains("?") || domain.contains("#")
                || domain.contains("@") || domain.contains(" ")) {
            throw new IllegalArgumentException("Provide only the domain, for example clinic.example.org");
        }
        URI uri;
        try {
            uri = URI.create("https://" + domain);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid domain: " + domain, exception);
        }
        if (uri.getHost() == null || uri.getPort() != -1 || uri.getRawPath() != null && !uri.getRawPath().isEmpty()) {
            throw new IllegalArgumentException("Provide a domain without scheme, port, or path");
        }
        return uri;
    }
}
