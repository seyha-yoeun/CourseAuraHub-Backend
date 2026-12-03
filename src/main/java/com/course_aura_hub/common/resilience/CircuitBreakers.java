package com.course_aura_hub.common.resilience;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Metrics;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One circuit breaker per outside service, by name: storage, mail, code-runner, assistant, telegram, and
 * web-push:{host} (one per push service). Each publishes circuit_breaker_open{name} (1 while open) and
 * circuit_breaker_rejected_total{name}. Names must come from a small fixed set, never from user input.
 */
@Configuration
@EnableConfigurationProperties(CircuitBreakerProperties.class)
public class CircuitBreakers {

    private final CircuitBreakerProperties properties;
    private final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();

    public CircuitBreakers(CircuitBreakerProperties properties) {
        this.properties = properties;
    }

    /** The defaults (5 outages, open for 30 seconds), for code built outside Spring such as unit tests. */
    public static CircuitBreakers withDefaults() {
        return new CircuitBreakers(new CircuitBreakerProperties(5, Duration.ofSeconds(30)));
    }

    /** Every breaker created so far, by name (a service gets one the first time it's called). */
    public List<CircuitBreaker> all() {
        return breakers.values().stream().sorted(Comparator.comparing(CircuitBreaker::name)).toList();
    }

    public CircuitBreaker get(String name) {
        return breakers.computeIfAbsent(name, key -> {
            CircuitBreaker breaker = new CircuitBreaker(key, properties.failureThreshold(), properties.openFor());
            Gauge.builder("circuit.breaker.open", breaker, b -> b.isOpen() ? 1 : 0)
                    .tag("name", key)
                    .description("1 while the circuit to this outside service is open")
                    .register(Metrics.globalRegistry);
            return breaker;
        });
    }
}
