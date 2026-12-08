package com.course_aura_hub.config;

import org.springframework.core.env.PropertyResolver;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What a production server must never start with. Each problem names the environment variable to fix, so the
 * deploy log says exactly what to change. Pure: reads settings, changes nothing.
 */
public final class ProductionReadiness {

    /** The sample JWT_SECRET in .env.example. It's public, so anyone could forge tokens signed with it. */
    static final String SAMPLE_JWT_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "0.0.0.0", "[::1]", "::1");
    // Payment providers that move no money
    private static final Set<String> TEST_PROVIDERS = Set.of("fake", "sandbox");

    private ProductionReadiness() {
    }

    /** Every unsafe setting, in a fixed order; empty when the configuration is fit for production. */
    public static List<String> problems(PropertyResolver settings) {
        List<String> problems = new ArrayList<>();

        String jwtSecret = settings.getProperty("jwt.secret", "").trim();
        if (jwtSecret.isEmpty()) {
            problems.add("JWT_SECRET is missing");
        } else if (jwtSecret.equalsIgnoreCase(SAMPLE_JWT_SECRET)) {
            problems.add("JWT_SECRET is the sample value from .env.example, which is public; generate a new one");
        }
        if (settings.getProperty("app.security.auth.mfa.encryption-key", "").isBlank()) {
            problems.add("MFA_ENCRYPTION_KEY is missing, so two-factor secrets can't be encrypted");
        }

        if (flag(settings, "app.demo-data.enabled", false)) {
            problems.add("DEMO_DATA_ENABLED is true: on its first run it empties every table");
        }
        String provider = settings.getProperty("app.payment.provider", "").trim().toLowerCase(Locale.ROOT);
        if (TEST_PROVIDERS.contains(provider) && !flag(settings, "app.payment.allow-fake-in-production", false)) {
            problems.add("PAYMENT_PROVIDER is " + provider + ": test payments move no money and anyone can complete them "
                    + "(set PAYMENT_ALLOW_FAKE_IN_PRODUCTION=true only for a demo server)");
        }

        if (!flag(settings, "app.cookie.secure", false)) {
            problems.add("COOKIE_SECURE is false, so sign-in cookies could travel over plain HTTP");
        }
        problems.addAll(originProblems(settings.getProperty("app.cors.allowed-origins", String[].class, new String[0])));
        if (flag(settings, "springdoc.swagger-ui.enabled", true) || flag(settings, "springdoc.api-docs.enabled", true)) {
            problems.add("SPRINGDOC_ENABLED is true, so Swagger UI and the API description are public");
        }

        if (!flag(settings, "app.rate-limit.enabled", true)) {
            problems.add("RATE_LIMIT_ENABLED is false, so sign-in attempts are unlimited");
        }
        if (!flag(settings, "app.file-scan.enabled", false)) {
            problems.add("FILE_SCAN_ENABLED is false, so uploads aren't checked for viruses");
        }
        if (!flag(settings, "app.mail.enabled", true)) {
            problems.add("MAIL_ENABLED is false, so verification codes and reset links can't be sent");
        }

        String apiPort = settings.getProperty("server.port", "8080").trim();
        String managementPort = settings.getProperty("management.server.port", "").trim();
        if (managementPort.isEmpty() || managementPort.equals(apiPort)) {
            problems.add("MANAGEMENT_PORT must be set and differ from SERVER_PORT, so health checks and metrics stay private");
        }
        return problems;
    }

    private static List<String> originProblems(String[] origins) {
        List<String> problems = new ArrayList<>();
        List<String> listed = new ArrayList<>();
        for (String origin : origins) {
            if (origin != null && !origin.isBlank()) {
                listed.add(origin.trim());
            }
        }
        if (listed.isEmpty()) {
            problems.add("CORS_ALLOWED_ORIGINS is empty, so the frontend can't call the API");
            return problems;
        }
        for (String origin : listed) {
            if (origin.contains("*")) {
                problems.add("CORS_ALLOWED_ORIGINS contains a wildcard (" + origin + ")");
                continue;
            }
            String host;
            try {
                host = URI.create(origin).getHost();
            } catch (IllegalArgumentException ex) {
                host = null;
            }
            if (host == null) {
                problems.add("CORS_ALLOWED_ORIGINS has an invalid origin (" + origin + ")");
            } else if (LOCAL_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
                problems.add("CORS_ALLOWED_ORIGINS includes a local address (" + origin + ")");
            } else if (!origin.toLowerCase(Locale.ROOT).startsWith("https://")) {
                problems.add("CORS_ALLOWED_ORIGINS must use https (" + origin + ")");
            }
        }
        return problems;
    }

    private static boolean flag(PropertyResolver settings, String key, boolean fallback) {
        Boolean value = settings.getProperty(key, Boolean.class);
        return value == null ? fallback : value;
    }
}
