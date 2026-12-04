package com.course_aura_hub.common.email.outbox.config;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gauges for the email outbox: how many emails are pending, sent, failed or expired right now
 * ({@code email_outbox_emails{status=...}} in Prometheus). A growing pending or failed count means mail isn't
 * getting through. The counts come from one grouped query, run at most every ten seconds however often it's read.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailOutboxMetrics implements MeterBinder {

    private static final List<String> STATUSES = List.of("PENDING", "SENT", "FAILED", "EXPIRED");
    private static final long REFRESH_MILLIS = 10_000;

    private final JdbcTemplate jdbc;
    private volatile Map<String, Long> counts = Map.of();
    private volatile long countedAt;

    @Override
    public void bindTo(MeterRegistry registry) {
        for (String status : STATUSES) {
            Gauge.builder("email.outbox.emails", this, metrics -> metrics.count(status))
                    .tag("status", status.toLowerCase(Locale.ROOT))
                    .description("Emails in the outbox by status")
                    .register(registry);
        }
    }

    private double count(String status) {
        refreshIfStale();
        Long value = counts.get(status);
        return value == null ? 0 : value;
    }

    private synchronized void refreshIfStale() {
        long now = System.currentTimeMillis();
        if (now - countedAt < REFRESH_MILLIS) {
            return;
        }
        countedAt = now;
        try {
            Map<String, Long> fresh = new HashMap<>();
            jdbc.query("select status, count(*) from email_outbox group by status",
                    rs -> { fresh.put(rs.getString(1), rs.getLong(2)); });
            counts = fresh;
        } catch (RuntimeException ex) {
            // Keep the last counts; a scrape must never fail because the database is busy
            log.debug("Email outbox counts not refreshed cause={}", ex.getClass().getSimpleName());
        }
    }
}
