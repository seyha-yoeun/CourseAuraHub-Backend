package com.course_aura_hub.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

/** The production checklist, one rule at a time, starting from a configuration that passes. */
class ProductionReadinessTest {

    private static MockEnvironment safe() {
        return new MockEnvironment()
                .withProperty("jwt.secret", "Kq7vX2pL9mN4rT8wY1zB6cD3fG5hJ0aE2sU7iO9pQ4=")
                .withProperty("app.security.auth.mfa.encryption-key", "Q8p+J5ZW1zgtx2SwDOi8Fv9t9IlbYeunPBZ03kGvepI=")
                .withProperty("app.demo-data.enabled", "false")
                .withProperty("app.payment.provider", "")
                .withProperty("app.cookie.secure", "true")
                .withProperty("app.cors.allowed-origins", "https://courseaurahub.com,https://www.courseaurahub.com")
                .withProperty("springdoc.swagger-ui.enabled", "false")
                .withProperty("springdoc.api-docs.enabled", "false")
                .withProperty("app.rate-limit.enabled", "true")
                .withProperty("app.file-scan.enabled", "true")
                .withProperty("app.mail.enabled", "true")
                .withProperty("server.port", "8080")
                .withProperty("management.server.port", "8081");
    }

    @Test
    void aSafeConfiguration_hasNoProblems() {
        assertThat(ProductionReadiness.problems(safe())).isEmpty();
    }

    @Test
    void secrets_mustBeRealAndPresent() {
        assertThat(ProductionReadiness.problems(safe().withProperty("jwt.secret", ProductionReadiness.SAMPLE_JWT_SECRET)))
                .singleElement().asString().startsWith("JWT_SECRET is the sample value");
        assertThat(ProductionReadiness.problems(safe().withProperty("jwt.secret", "")))
                .singleElement().asString().startsWith("JWT_SECRET is missing");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.security.auth.mfa.encryption-key", " ")))
                .singleElement().asString().startsWith("MFA_ENCRYPTION_KEY");
    }

    @Test
    void demoDataAndTheFakeProvider_areRefused_unlessTheDemoServerFlagIsSet() {
        assertThat(ProductionReadiness.problems(safe().withProperty("app.demo-data.enabled", "true")))
                .singleElement().asString().startsWith("DEMO_DATA_ENABLED");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.payment.provider", "fake")))
                .singleElement().asString().startsWith("PAYMENT_PROVIDER is fake");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.payment.provider", "sandbox")))
                .singleElement().asString().startsWith("PAYMENT_PROVIDER is sandbox");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.payment.provider", "fake")
                .withProperty("app.payment.allow-fake-in-production", "true"))).isEmpty();
    }

    @Test
    void browserFacingSettings_mustBeLockedDown() {
        assertThat(ProductionReadiness.problems(safe().withProperty("app.cookie.secure", "false")))
                .singleElement().asString().startsWith("COOKIE_SECURE");
        assertThat(ProductionReadiness.problems(safe().withProperty("springdoc.swagger-ui.enabled", "true")))
                .singleElement().asString().startsWith("SPRINGDOC_ENABLED");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.cors.allowed-origins", "*")))
                .singleElement().asString().contains("wildcard");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.cors.allowed-origins", "http://localhost:3000")))
                .singleElement().asString().contains("local address");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.cors.allowed-origins", "http://courseaurahub.com")))
                .singleElement().asString().contains("https");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.cors.allowed-origins", "")))
                .singleElement().asString().contains("empty");
    }

    @Test
    void protections_mustBeOn() {
        assertThat(ProductionReadiness.problems(safe().withProperty("app.rate-limit.enabled", "false")))
                .singleElement().asString().startsWith("RATE_LIMIT_ENABLED");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.file-scan.enabled", "false")))
                .singleElement().asString().startsWith("FILE_SCAN_ENABLED");
        assertThat(ProductionReadiness.problems(safe().withProperty("app.mail.enabled", "false")))
                .singleElement().asString().startsWith("MAIL_ENABLED");
    }

    @Test
    void theManagementPort_mustBeSeparate() {
        assertThat(ProductionReadiness.problems(safe().withProperty("management.server.port", "8080")))
                .singleElement().asString().startsWith("MANAGEMENT_PORT");
    }

    @Test
    void everyProblem_isReportedAtOnce() {
        MockEnvironment bad = safe()
                .withProperty("app.demo-data.enabled", "true")
                .withProperty("app.cookie.secure", "false")
                .withProperty("app.file-scan.enabled", "false");

        assertThat(ProductionReadiness.problems(bad)).hasSize(3);
    }
}
