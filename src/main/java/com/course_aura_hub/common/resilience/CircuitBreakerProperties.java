package com.course_aura_hub.common.resilience;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param failureThreshold outages in a row that open a circuit
 * @param openFor          how long an open circuit refuses calls before one trial call
 */
@ConfigurationProperties(prefix = "app.resilience.circuit-breaker")
public record CircuitBreakerProperties(
        @DefaultValue("5") int failureThreshold,
        @DefaultValue("30s") Duration openFor
) {
}
