package com.course_aura_hub.common.email.outbox.service;

import com.course_aura_hub.common.email.EmailMessage;
import com.course_aura_hub.common.email.EmailTransport;
import com.course_aura_hub.common.email.outbox.config.EmailOutboxProperties;
import com.course_aura_hub.common.email.outbox.dto.EmailOutboxDtos;
import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.resilience.CircuitBreaker;
import com.course_aura_hub.common.resilience.CircuitBreakers;
import io.micrometer.core.instrument.Metrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The email outbox. Rows are written in the caller's transaction, so an email exists exactly when the change that
 * sends it committed; delivery happens after commit, outside any transaction, and every status change after that
 * runs in a transaction of its own ({@code REQUIRES_NEW}), because after-commit callbacks can't write in the
 * finished one. A send is claimed first (attempts + 1, due again only after the lease), so two instances never
 * send the same email at once; a crash mid-send means it is sent again after the lease (at least once).
 */
@Slf4j
@Service
public class EmailOutboxServiceImpl implements EmailOutboxService {

    private static final Set<String> STATUSES = Set.of("PENDING", "SENT", "FAILED", "EXPIRED");
    private static final int MAX_ROUNDS = 10;
    private static final int MAX_PAGE_SIZE = 100;
    // Expiry is judged by the database clock, the same one the other times in the row come from
    private static final String RETURNED = "id, recipient, subject, text_body, html_body, attempts, expires_at, "
            + "(expires_at is not null and expires_at <= now()) as expired";
    private static final String CLAIM_ONE = """
            update email_outbox set attempts = attempts + 1, next_attempt_at = now() + make_interval(secs => :leaseSeconds),
                                    updated_at = now()
            where id = :id and status = 'PENDING' and next_attempt_at <= now()
            returning\s""" + RETURNED;
    private static final String CLAIM_DUE = """
            update email_outbox set attempts = attempts + 1, next_attempt_at = now() + make_interval(secs => :leaseSeconds),
                                    updated_at = now()
            where id in (select id from email_outbox where status = 'PENDING' and next_attempt_at <= now()
                         order by next_attempt_at, id limit :batch for update skip locked)
            returning\s""" + RETURNED;
    private static final String ENTRY_COLUMNS = """
            id, recipient, subject, status, attempts, last_error, created_at, next_attempt_at, sent_at, expires_at,
            (status = 'FAILED' and text_body is not null and (expires_at is null or expires_at > now())) as can_retry
            """;

    private record Claimed(long id, String to, String subject, String textBody, String htmlBody, int attempts,
                           Instant expiresAt, boolean expired) {
    }

    private static final RowMapper<Claimed> CLAIMED = (rs, row) -> new Claimed(rs.getLong("id"), rs.getString("recipient"),
            rs.getString("subject"), rs.getString("text_body"), rs.getString("html_body"), rs.getInt("attempts"),
            instant(rs, "expires_at"), rs.getBoolean("expired"));
    private static final RowMapper<EmailOutboxDtos.Entry> ENTRY = (rs, row) -> new EmailOutboxDtos.Entry(
            rs.getLong("id"), rs.getString("recipient"), rs.getString("subject"), rs.getString("status"),
            rs.getInt("attempts"), rs.getString("last_error"), instant(rs, "created_at"), instant(rs, "next_attempt_at"),
            instant(rs, "sent_at"), instant(rs, "expires_at"), rs.getBoolean("can_retry"));

    private final NamedParameterJdbcTemplate jdbc;
    private final EmailTransport transport;
    private final EmailOutboxProperties properties;
    private final TransactionTemplate newTransaction;
    // While the mail server is down, emails aren't claimed at all, so their retries aren't used up on an outage
    private final CircuitBreaker mailBreaker;

    public EmailOutboxServiceImpl(NamedParameterJdbcTemplate jdbc, EmailTransport transport, EmailOutboxProperties properties,
                                  PlatformTransactionManager transactionManager, CircuitBreakers breakers) {
        this.jdbc = jdbc;
        this.transport = transport;
        this.properties = properties;
        this.mailBreaker = breakers.get("mail");
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void enqueue(EmailMessage message) {
        Long id = jdbc.queryForObject("""
                insert into email_outbox (recipient, subject, text_body, html_body, expires_at)
                values (:to, :subject, :text, :html, :expiresAt)
                returning id
                """, new MapSqlParameterSource("to", message.to())
                .addValue("subject", message.subject())
                .addValue("text", message.textBody())
                .addValue("html", message.htmlBody())
                .addValue("expiresAt", timestamp(message.expiresAt())), Long.class);
        deliverAfterCommit(id);
    }

    @Override
    public int deliverDue() {
        int attempted = 0;
        for (int round = 0; round < MAX_ROUNDS; round++) {
            if (mailBreaker.isOpen()) {
                break;
            }
            List<Claimed> batch = newTransaction.execute(status -> jdbc.query(CLAIM_DUE, new MapSqlParameterSource()
                    .addValue("leaseSeconds", properties.lease().toSeconds())
                    .addValue("batch", properties.batchSize()), CLAIMED));
            if (batch == null || batch.isEmpty()) {
                break;
            }
            batch.forEach(this::attempt);
            attempted += batch.size();
            if (batch.size() < properties.batchSize()) {
                break;
            }
        }
        return attempted;
    }

    @Override
    @Transactional
    public int purge() {
        return jdbc.update("""
                delete from email_outbox
                where (status in ('SENT', 'EXPIRED') and updated_at < :sentBefore)
                   or (status = 'FAILED' and updated_at < :failedBefore)
                """, new MapSqlParameterSource()
                .addValue("sentBefore", timestamp(Instant.now().minus(properties.sentRetention())))
                .addValue("failedBefore", timestamp(Instant.now().minus(properties.failedRetention()))));
    }

    @Override
    @Transactional(readOnly = true)
    public EmailOutboxDtos.Page list(String status, int page, int size) {
        String wanted = status == null || status.isBlank() || "all".equalsIgnoreCase(status) ? null : status.trim().toUpperCase(Locale.ROOT);
        if (wanted != null && !STATUSES.contains(wanted)) {
            throw new BusinessRuleException("status must be PENDING, SENT, FAILED, EXPIRED or all");
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        String where = wanted == null ? "" : " where status = :status";
        MapSqlParameterSource params = new MapSqlParameterSource("status", wanted)
                .addValue("limit", safeSize)
                .addValue("offset", (long) safePage * safeSize);
        Long total = jdbc.queryForObject("select count(*) from email_outbox" + where, params, Long.class);
        List<EmailOutboxDtos.Entry> items = jdbc.query("select " + ENTRY_COLUMNS + " from email_outbox" + where
                + " order by updated_at desc, id desc limit :limit offset :offset", params, ENTRY);
        return new EmailOutboxDtos.Page(items, total == null ? 0 : total, safePage, safeSize);
    }

    @Override
    @Transactional
    public EmailOutboxDtos.Entry retry(Long id) {
        List<EmailOutboxDtos.Entry> found = jdbc.query("select " + ENTRY_COLUMNS + " from email_outbox where id = :id for update",
                new MapSqlParameterSource("id", id), ENTRY);
        if (found.isEmpty()) {
            throw ResourceNotFoundException.of("Email", id);
        }
        if (!found.getFirst().canRetry()) {
            throw new BusinessRuleException("Only a failed email that hasn't expired can be sent again");
        }
        jdbc.update("""
                update email_outbox set status = 'PENDING', attempts = 0, next_attempt_at = now(), last_error = null,
                                        updated_at = now()
                where id = :id
                """, new MapSqlParameterSource("id", id));
        deliverAfterCommit(id);
        return jdbc.queryForObject("select " + ENTRY_COLUMNS + " from email_outbox where id = :id",
                new MapSqlParameterSource("id", id), ENTRY);
    }

    /** Right after the caller's transaction commits, or now when there is none; the job retries whatever fails. */
    private void deliverAfterCommit(long id) {
        if (TransactionSynchronizationManager.isActualTransactionActive() && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deliverNow(id);
                }
            });
        } else {
            deliverNow(id);
        }
    }

    private void deliverNow(long id) {
        if (mailBreaker.isOpen()) {
            // Left due: the outbox job sends it once the mail server answers again
            return;
        }
        try {
            List<Claimed> claimed = newTransaction.execute(status -> jdbc.query(CLAIM_ONE, new MapSqlParameterSource("id", id)
                    .addValue("leaseSeconds", properties.lease().toSeconds()), CLAIMED));
            if (claimed != null) {
                claimed.forEach(this::attempt);
            }
        } catch (RuntimeException ex) {
            // Never fails the caller: the row is saved, and the outbox job tries again
            log.warn("Email {} not delivered right away; the outbox will retry cause={}", id, ex.getClass().getSimpleName());
        }
    }

    private void attempt(Claimed email) {
        if (email.expired()) {
            finish(email.id(), "EXPIRED", null);
            countOutcome("expired");
            log.info("Email {} expired before it could be delivered", email.id());
            return;
        }
        if (!mailBreaker.tryAcquire()) {
            // The circuit opened after this email was claimed: give the attempt back for when it closes
            release(email.id());
            return;
        }
        try {
            transport.send(new EmailMessage(email.to(), email.subject(), email.textBody(), email.htmlBody(), email.expiresAt()));
            mailBreaker.recordSuccess();
            finish(email.id(), "SENT", null);
            countOutcome("sent");
        } catch (RuntimeException ex) {
            if (isMailOutage(ex)) {
                mailBreaker.recordFailure();
            } else {
                mailBreaker.recordSuccess();
            }
            String error = errorKind(ex);
            if (email.attempts() >= properties.maxAttempts()) {
                finish(email.id(), "FAILED", error);
                countOutcome("failed");
                log.warn("Email {} failed after {} attempts cause={}", email.id(), email.attempts(), error);
            } else {
                Duration wait = properties.retryDelays().get(email.attempts() - 1);
                newTransaction.executeWithoutResult(status -> jdbc.update("""
                        update email_outbox set next_attempt_at = now() + make_interval(secs => :waitSeconds),
                                                last_error = :error, updated_at = now()
                        where id = :id
                        """, new MapSqlParameterSource("id", email.id()).addValue("waitSeconds", wait.toSeconds())
                        .addValue("error", error)));
                countOutcome("retry");
                log.info("Email {} attempt {} failed, retrying in {} cause={}", email.id(), email.attempts(), wait, error);
            }
        }
    }

    /**
     * A final status. Sent and expired emails lose their bodies (codes, links); failed ones keep them for a resend
     * by an admin, unless they carry something that expires.
     */
    private void finish(long id, String status, String error) {
        newTransaction.executeWithoutResult(tx -> jdbc.update("""
                update email_outbox
                set status = :status,
                    last_error = :error,
                    sent_at = case when :status = 'SENT' then now() else sent_at end,
                    text_body = case when :status = 'FAILED' and expires_at is null then text_body end,
                    html_body = case when :status = 'FAILED' and expires_at is null then html_body end,
                    updated_at = now()
                where id = :id
                """, new MapSqlParameterSource("id", id).addValue("status", status).addValue("error", error)));
    }

    /** Un-claims an email (its attempt didn't happen), due again once the mail circuit may have closed. */
    private void release(long id) {
        newTransaction.executeWithoutResult(status -> jdbc.update("""
                update email_outbox set attempts = greatest(attempts - 1, 0),
                                        next_attempt_at = now() + make_interval(secs => :waitSeconds), updated_at = now()
                where id = :id
                """, new MapSqlParameterSource("id", id).addValue("waitSeconds", mailBreaker.openFor().toSeconds())));
    }

    /**
     * The mail server itself is out (no connection, a timeout, refused login), as opposed to one email being
     * refused, which says nothing about the next.
     */
    private static boolean isMailOutage(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof IOException || cause instanceof MailAuthenticationException) {
                return true;
            }
        }
        return false;
    }

    /** email_outbox_deliveries_total{outcome=sent|retry|failed|expired} in Prometheus. */
    private static void countOutcome(String outcome) {
        Metrics.counter("email.outbox.deliveries", "outcome", outcome).increment();
    }

    /** The kind of failure only: provider messages can echo addresses and server details. */
    private static String errorKind(RuntimeException ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        return cause.getClass().getSimpleName();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
