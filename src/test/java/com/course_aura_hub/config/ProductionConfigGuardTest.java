package com.course_aura_hub.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The guard only judges production, and then lists every problem in one error. */
class ProductionConfigGuardTest {

    @Test
    void development_isNeverStopped() {
        MockEnvironment development = new MockEnvironment().withProperty("app.demo-data.enabled", "true");

        assertThatCode(() -> ProductionConfigGuard.check(development)).doesNotThrowAnyException();
    }

    @Test
    void production_withUnsafeSettings_refusesToStart_andSaysWhatToFix() {
        MockEnvironment production = new MockEnvironment()
                .withProperty("app.environment", "Production")
                .withProperty("app.demo-data.enabled", "true")
                .withProperty("app.cookie.secure", "false");

        assertThatThrownBy(() -> ProductionConfigGuard.check(production))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENVIRONMENT=production")
                .hasMessageContaining("DEMO_DATA_ENABLED")
                .hasMessageContaining("COOKIE_SECURE")
                .hasMessageContaining("JWT_SECRET is missing");
    }

    @Test
    void production_withSafeSettings_starts() {
        MockEnvironment production = new MockEnvironment()
                .withProperty("app.environment", "production")
                .withProperty("jwt.secret", "Kq7vX2pL9mN4rT8wY1zB6cD3fG5hJ0aE2sU7iO9pQ4=")
                .withProperty("app.security.auth.mfa.encryption-key", "Q8p+J5ZW1zgtx2SwDOi8Fv9t9IlbYeunPBZ03kGvepI=")
                .withProperty("app.cookie.secure", "true")
                .withProperty("app.cors.allowed-origins", "https://courseaurahub.com")
                .withProperty("springdoc.swagger-ui.enabled", "false")
                .withProperty("springdoc.api-docs.enabled", "false")
                .withProperty("app.file-scan.enabled", "true")
                .withProperty("management.server.port", "8081");

        assertThatCode(() -> ProductionConfigGuard.check(production)).doesNotThrowAnyException();
    }
}
