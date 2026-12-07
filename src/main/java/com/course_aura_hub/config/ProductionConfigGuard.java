package com.course_aura_hub.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import java.util.List;
import java.util.Locale;

/**
 * With APP_ENVIRONMENT=production, refuses to start when any setting is unsafe ({@link ProductionReadiness}),
 * listing them all. Runs before any bean is created (it's added in main), so Flyway, jobs and the web server never
 * start on a bad configuration. Any other environment only logs, at debug.
 */
@Slf4j
public class ProductionConfigGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        check(context.getEnvironment());
    }

    static void check(Environment environment) {
        String name = environment.getProperty("app.environment", "development").trim().toLowerCase(Locale.ROOT);
        if (!name.equals("production")) {
            log.debug("Production configuration checks skipped: APP_ENVIRONMENT={}", name);
            return;
        }
        List<String> problems = ProductionReadiness.problems(environment);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Refusing to start with APP_ENVIRONMENT=production. Fix these settings:\n  - "
                    + String.join("\n  - ", problems));
        }
        log.info("Production configuration checks passed");
    }
}
