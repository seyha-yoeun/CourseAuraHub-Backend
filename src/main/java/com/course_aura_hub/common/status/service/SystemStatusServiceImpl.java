package com.course_aura_hub.common.status.service;

import com.course_aura_hub.common.email.EmailTransport;
import com.course_aura_hub.common.resilience.CircuitBreaker;
import com.course_aura_hub.common.resilience.CircuitBreakers;
import com.course_aura_hub.common.status.dto.SystemStatusDtos;
import com.course_aura_hub.file.config.StorageProperties;
import com.course_aura_hub.file.storage.ObjectStore;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Checks each dependency the cheap way: one query, one storage HEAD (through the storage circuit breaker), and the
 * mail server judged from the outbox and its breaker, so loading the page never opens an SMTP connection. Runs
 * outside any transaction, so a slow dependency holds no database connection while it's checked.
 */
@Service
@RequiredArgsConstructor
public class SystemStatusServiceImpl implements SystemStatusService {

    // A key that never exists: a HEAD on it proves storage answers without reading anything
    private static final String STORAGE_PROBE_KEY = "health/system-status-probe";
    private static final Duration MAIL_BACKLOG = Duration.ofMinutes(15);

    private final JdbcTemplate jdbc;
    private final ObjectStore objectStore;
    private final StorageProperties storageProperties;
    private final EmailTransport mailTransport;
    private final CircuitBreakers breakers;

    @Override
    public SystemStatusDtos.SystemStatus check() {
        SystemStatusDtos.Component database = database();
        SystemStatusDtos.Outbox outbox = database.status().equals("up") ? outbox() : null;
        List<SystemStatusDtos.Component> components = List.of(database, storage(), mail(outbox));
        List<SystemStatusDtos.Circuit> circuits = breakers.all().stream()
                .map(breaker -> new SystemStatusDtos.Circuit(breaker.name(), breaker.state().name().toLowerCase(Locale.ROOT)))
                .toList();
        List<SystemStatusDtos.Job> jobs = database.status().equals("up") ? jobs() : List.of();
        return new SystemStatusDtos.SystemStatus(overall(components, circuits, outbox), Instant.now(), components,
                circuits, outbox, jobs);
    }

    private SystemStatusDtos.Component database() {
        long started = System.nanoTime();
        try {
            jdbc.queryForObject("select 1", Integer.class);
            return new SystemStatusDtos.Component("database", "up", "Answering queries", millisSince(started));
        } catch (RuntimeException ex) {
            return new SystemStatusDtos.Component("database", "down", "Not answering (" + ex.getClass().getSimpleName() + ")",
                    millisSince(started));
        }
    }

    private SystemStatusDtos.Component storage() {
        if (!storageProperties.enabled()) {
            return new SystemStatusDtos.Component("storage", "disabled", "File uploads are switched off", null);
        }
        if (breakers.get("storage").isOpen()) {
            return new SystemStatusDtos.Component("storage", "down", "Calls paused after repeated failures", null);
        }
        long started = System.nanoTime();
        try {
            objectStore.size(STORAGE_PROBE_KEY);
            return new SystemStatusDtos.Component("storage", "up", "Answering requests", millisSince(started));
        } catch (RuntimeException ex) {
            return new SystemStatusDtos.Component("storage", "down", "Not answering", millisSince(started));
        }
    }

    private SystemStatusDtos.Component mail(SystemStatusDtos.Outbox outbox) {
        if (!mailTransport.enabled()) {
            return new SystemStatusDtos.Component("mail", "disabled", "Email is switched off; nothing is sent", null);
        }
        CircuitBreaker breaker = breakers.get("mail");
        if (breaker.isOpen()) {
            return new SystemStatusDtos.Component("mail", "down", "Mail server unreachable; emails wait in the outbox", null);
        }
        if (outbox != null && outbox.oldestPendingAt() != null
                && outbox.oldestPendingAt().isBefore(Instant.now().minus(MAIL_BACKLOG))) {
            return new SystemStatusDtos.Component("mail", "degraded", "Emails have been waiting more than 15 minutes", null);
        }
        if (outbox != null && outbox.failedLastDay() > 0) {
            return new SystemStatusDtos.Component("mail", "degraded",
                    outbox.failedLastDay() + " email(s) gave up in the last day; resend them from Emails", null);
        }
        return new SystemStatusDtos.Component("mail", "up", "Emails are being delivered", null);
    }

    private SystemStatusDtos.Outbox outbox() {
        Map<String, Object> row = jdbc.queryForMap("""
                select count(*) filter (where status = 'PENDING') as pending,
                       count(*) filter (where status = 'FAILED') as failed,
                       count(*) filter (where status = 'FAILED' and updated_at > now() - interval '1 day') as failed_last_day,
                       min(created_at) filter (where status = 'PENDING') as oldest_pending
                from email_outbox
                """);
        return new SystemStatusDtos.Outbox(number(row.get("pending")), number(row.get("failed")),
                number(row.get("failed_last_day")), instant(row.get("oldest_pending")));
    }

    private List<SystemStatusDtos.Job> jobs() {
        return jdbc.query("select name, locked_at, locked_until from scheduled_job_locks order by name",
                (rs, row) -> new SystemStatusDtos.Job(rs.getString("name"), instant(rs.getTimestamp("locked_at")),
                        instant(rs.getTimestamp("locked_until"))));
    }

    /** Down only when the database is; degraded when anything else needs a look. */
    private static String overall(List<SystemStatusDtos.Component> components, List<SystemStatusDtos.Circuit> circuits,
                                  SystemStatusDtos.Outbox outbox) {
        boolean databaseDown = components.stream().anyMatch(c -> c.name().equals("database") && c.status().equals("down"));
        if (databaseDown) {
            return "down";
        }
        List<String> attention = new ArrayList<>();
        components.stream().filter(c -> c.status().equals("down") || c.status().equals("degraded")).forEach(c -> attention.add(c.name()));
        circuits.stream().filter(c -> !c.state().equals("closed")).forEach(c -> attention.add(c.name()));
        if (outbox != null && outbox.failedLastDay() > 0) {
            attention.add("email-outbox");
        }
        return attention.isEmpty() ? "ok" : "degraded";
    }

    private static long millisSince(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }

    private static long number(Object value) {
        return value instanceof Number number ? number.longValue() : 0;
    }

    private static Instant instant(Object value) {
        return value instanceof Timestamp timestamp ? timestamp.toInstant() : null;
    }
}
