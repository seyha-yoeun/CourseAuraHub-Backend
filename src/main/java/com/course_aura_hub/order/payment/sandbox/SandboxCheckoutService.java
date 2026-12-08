package com.course_aura_hub.order.payment.sandbox;

import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.order.payment.PaymentEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The sandbox "provider's" side: its hosted page (show a payment, take the buyer's choice), its webhook delivery
 * (signed, over real HTTP to our own webhook endpoint, retried with backoff) and the expiry of payments nobody
 * finished. Delivery and expiry claim rows with skip locked, so several instances can run them at once.
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = SandboxPaymentGateway.NAME)
public class SandboxCheckoutService {

    private static final String WEBHOOK_PATH = "/api/v1/payments/webhooks/" + SandboxPaymentGateway.NAME;
    private static final Duration DUPLICATE_GAP = Duration.ofSeconds(2);
    private static final Duration CLAIM_LEASE = Duration.ofMinutes(1);
    private static final int BATCH = 20;
    private static final String WEBHOOK_COLUMNS = """
            w.id, w.payment_id, p.payment_number, w.outcome, w.status, w.attempts, w.response_status, w.last_error,
            w.deliver_at, w.delivered_at, w.duplicate_of, w.created_at
            """;

    private record Due(long id, String payload, String signature, int attempts) {
    }

    private static final RowMapper<SandboxDtos.Webhook> WEBHOOK = (rs, row) -> new SandboxDtos.Webhook(rs.getLong("id"),
            rs.getObject("payment_id", UUID.class), rs.getString("payment_number"), rs.getString("outcome").toLowerCase(Locale.ROOT),
            rs.getString("status").toLowerCase(Locale.ROOT), rs.getInt("attempts"), (Integer) rs.getObject("response_status"),
            rs.getString("last_error"), instant(rs.getTimestamp("deliver_at")), instant(rs.getTimestamp("delivered_at")),
            (Long) rs.getObject("duplicate_of"), instant(rs.getTimestamp("created_at")));

    private final NamedParameterJdbcTemplate jdbc;
    private final SandboxPayments payments;
    private final SandboxPaymentGateway gateway;
    private final SandboxProperties properties;
    private final Environment environment;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public SandboxCheckoutService(NamedParameterJdbcTemplate jdbc, SandboxPayments payments, SandboxPaymentGateway gateway,
                                  SandboxProperties properties, Environment environment) {
        this.jdbc = jdbc;
        this.payments = payments;
        this.gateway = gateway;
        this.properties = properties;
        this.environment = environment;
    }

    /** The hosted page's view of a payment. An unfinished one past its time is expired first. */
    @Transactional
    public SandboxDtos.Checkout view(UUID id) {
        SandboxPayments.Payment payment = lock(id);
        if (payment.open() && payment.expiresAt().isBefore(Instant.now())) {
            payment = finish(payment, "EXPIRED", PaymentEvent.Outcome.FAILED, false);
        }
        return toView(payment);
    }

    /**
     * The buyer's choice on the hosted page. Refusals come before any write, except a payment found expired: that
     * one is expired (and the app told) even though the request is refused, hence no rollback on refusals.
     */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public SandboxDtos.Checkout complete(UUID id, SandboxDtos.CompleteRequest request) {
        SandboxPayments.Payment payment = lock(id);
        if (!payment.open()) {
            throw new BusinessRuleException("This test payment is already " + payment.status().toLowerCase(Locale.ROOT));
        }
        if (payment.expiresAt().isBefore(Instant.now())) {
            finish(payment, "EXPIRED", PaymentEvent.Outcome.FAILED, false);
            throw new BusinessRuleException("This test payment expired. Start the checkout again.");
        }
        String outcome = request.outcome() == null ? "" : request.outcome().trim().toLowerCase(Locale.ROOT);
        SandboxPayments.Payment result = switch (outcome) {
            case "paid" -> finish(payment, "PAID", PaymentEvent.Outcome.PAID, request.sendTwice());
            case "declined" -> finish(payment, "DECLINED", PaymentEvent.Outcome.FAILED, request.sendTwice());
            case "expired" -> finish(payment, "EXPIRED", PaymentEvent.Outcome.FAILED, false);
            case "pending" -> {
                if (!"OPEN".equals(payment.status())) {
                    throw new BusinessRuleException("This test payment is already pending");
                }
                jdbc.update("update sandbox_payments set status = 'PENDING' where id = :id", new MapSqlParameterSource("id", id));
                yield lock(id);
            }
            default -> throw new BusinessRuleException("outcome must be paid, declined, pending or expired");
        };
        log.info("Sandbox payment {} for {}: {}", id, payment.number(), outcome);
        return toView(result);
    }

    /** Sends every webhook that is due; returns how many were attempted. */
    public int deliverDue() {
        List<Due> due = jdbc.query("""
                update sandbox_webhooks set attempts = attempts + 1, deliver_at = now() + make_interval(secs => :leaseSeconds)
                where id in (select id from sandbox_webhooks where status = 'SCHEDULED' and deliver_at <= now()
                             order by deliver_at, id limit :batch for update skip locked)
                returning id, payload, signature, attempts
                """, new MapSqlParameterSource("leaseSeconds", CLAIM_LEASE.toSeconds()).addValue("batch", BATCH),
                (rs, row) -> new Due(rs.getLong("id"), rs.getString("payload"), rs.getString("signature"), rs.getInt("attempts")));
        due.forEach(this::deliver);
        return due.size();
    }

    /** Expires unfinished payments past their time, telling the app they failed. */
    @Transactional
    public int expireStale() {
        List<SandboxPayments.Payment> stale = jdbc.query("""
                select * from sandbox_payments where status in ('OPEN', 'PENDING') and expires_at < now()
                order by expires_at limit :batch for update skip locked
                """, new MapSqlParameterSource("batch", BATCH), SandboxPayments.PAYMENT);
        stale.forEach(payment -> finish(payment, "EXPIRED", PaymentEvent.Outcome.FAILED, false));
        return stale.size();
    }

    @Transactional(readOnly = true)
    public SandboxDtos.WebhookPage webhooks(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Long total = jdbc.queryForObject("select count(*) from sandbox_webhooks", new MapSqlParameterSource(), Long.class);
        List<SandboxDtos.Webhook> items = jdbc.query("select " + WEBHOOK_COLUMNS
                        + " from sandbox_webhooks w join sandbox_payments p on p.id = w.payment_id"
                        + " order by w.created_at desc, w.id desc limit :limit offset :offset",
                new MapSqlParameterSource("limit", safeSize).addValue("offset", (long) safePage * safeSize), WEBHOOK);
        return new SandboxDtos.WebhookPage(items, total == null ? 0 : total, safePage, safeSize);
    }

    /** Sends a webhook again, exactly as before (same payload and signature), to show a repeat is handled once. */
    @Transactional
    public SandboxDtos.Webhook replay(Long webhookId) {
        List<Long> created = jdbc.queryForList("""
                insert into sandbox_webhooks (payment_id, outcome, payload, signature, deliver_at, duplicate_of)
                select payment_id, outcome, payload, signature, now(), id from sandbox_webhooks where id = :id
                returning id
                """, new MapSqlParameterSource("id", webhookId), Long.class);
        if (created.isEmpty()) {
            throw ResourceNotFoundException.of("Sandbox webhook", webhookId);
        }
        return jdbc.queryForObject("select " + WEBHOOK_COLUMNS
                + " from sandbox_webhooks w join sandbox_payments p on p.id = w.payment_id where w.id = :id",
                new MapSqlParameterSource("id", created.getFirst()), WEBHOOK);
    }

    private SandboxPayments.Payment lock(UUID id) {
        List<SandboxPayments.Payment> found = jdbc.query("select * from sandbox_payments where id = :id for update",
                new MapSqlParameterSource("id", id), SandboxPayments.PAYMENT);
        if (found.isEmpty()) {
            throw ResourceNotFoundException.of("Test payment", id);
        }
        return found.getFirst();
    }

    /** Ends a payment and schedules the webhook that tells the app, after the usual delay (twice if asked). */
    private SandboxPayments.Payment finish(SandboxPayments.Payment payment, String status, PaymentEvent.Outcome outcome,
                                           boolean sendTwice) {
        jdbc.update("update sandbox_payments set status = :status, completed_at = now() where id = :id",
                new MapSqlParameterSource("id", payment.id()).addValue("status", status));
        String payload = SandboxSignature.payload(payment.number(), outcome, payment.amount(), payment.currency());
        Long first = schedule(payment.id(), outcome, payload, properties.webhookDelay(), null);
        if (sendTwice) {
            schedule(payment.id(), outcome, payload, properties.webhookDelay().plus(DUPLICATE_GAP), first);
        }
        return lock(payment.id());
    }

    private Long schedule(UUID paymentId, PaymentEvent.Outcome outcome, String payload, Duration delay, Long duplicateOf) {
        return jdbc.queryForObject("""
                insert into sandbox_webhooks (payment_id, outcome, payload, signature, deliver_at, duplicate_of)
                values (:paymentId, :outcome, :payload, :signature, now() + make_interval(secs => :delaySeconds), :duplicateOf)
                returning id
                """, new MapSqlParameterSource("paymentId", paymentId).addValue("outcome", outcome.name())
                .addValue("payload", payload).addValue("signature", gateway.sign(payload))
                .addValue("delaySeconds", delay.toMillis() / 1000.0).addValue("duplicateOf", duplicateOf), Long.class);
    }

    /** One delivery attempt, outside any transaction; failures are retried with growing waits. */
    private void deliver(Due webhook) {
        Integer status = null;
        String error = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(webhookUrl()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "text/plain")
                    .header("X-Payment-Signature", webhook.signature())
                    .POST(HttpRequest.BodyPublishers.ofString(webhook.payload()))
                    .build();
            status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException ex) {
            error = ex.getClass().getSimpleName();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            error = "Interrupted";
        }
        MapSqlParameterSource params = new MapSqlParameterSource("id", webhook.id()).addValue("status", status)
                .addValue("error", error != null ? error : status != null && status >= 300 ? "HTTP " + status : null);
        try {
            if (status != null && status < 300) {
                jdbc.update("""
                        update sandbox_webhooks set status = 'DELIVERED', delivered_at = now(), response_status = :status,
                                                    last_error = null
                        where id = :id
                        """, params);
            } else if (webhook.attempts() >= properties.maxAttempts()) {
                jdbc.update("update sandbox_webhooks set status = 'FAILED', response_status = :status, last_error = :error where id = :id",
                        params);
                log.warn("Sandbox webhook {} gave up after {} attempts ({})", webhook.id(), webhook.attempts(), params.getValue("error"));
            } else {
                // 2s, 4s, 8s... like a provider backing off
                jdbc.update("""
                        update sandbox_webhooks set deliver_at = now() + make_interval(secs => :waitSeconds),
                                                    response_status = :status, last_error = :error
                        where id = :id
                        """, params.addValue("waitSeconds", Math.pow(2, webhook.attempts())));
            }
        } catch (DataAccessException ex) {
            log.warn("Sandbox webhook {} result not saved cause={}", webhook.id(), ex.getClass().getSimpleName());
        }
    }

    /** This server's own webhook endpoint, unless app.payment.sandbox.webhook-base-url points elsewhere. */
    private String webhookUrl() {
        String base = properties.webhookBaseUrl();
        if (base.isEmpty()) {
            String port = environment.getProperty("local.server.port", environment.getProperty("server.port", "8080"));
            base = "http://localhost:" + port;
        }
        return base + WEBHOOK_PATH;
    }

    private SandboxDtos.Checkout toView(SandboxPayments.Payment payment) {
        Boolean delivered = jdbc.queryForObject(
                "select exists (select 1 from sandbox_webhooks where payment_id = :id and status = 'DELIVERED')",
                new MapSqlParameterSource("id", payment.id()), Boolean.class);
        return new SandboxDtos.Checkout(payment.id(), payment.number(), describe(payment.number()), payment.amount(),
                payment.currency(), payment.status().toLowerCase(Locale.ROOT), payment.expiresAt(), Boolean.TRUE.equals(delivered),
                payment.number().startsWith("SUB-") ? "/subscription" : "/orders");
    }

    /** What is being paid for, in the buyer's words: a course, a cart, or a subscription plan. */
    private String describe(String number) {
        try {
            if (number.startsWith("GRP-")) {
                Long courses = jdbc.queryForObject("""
                        select count(*) from orders o join order_groups g on g.id = o.group_id where g.group_number = :number
                        """, new MapSqlParameterSource("number", number), Long.class);
                return "Cart: " + courses + (courses != null && courses == 1 ? " course" : " courses");
            }
            if (number.startsWith("SUB-")) {
                List<String> plan = jdbc.queryForList("""
                        select pl.name from subscription_payments sp
                        join subscriptions s on s.id = sp.subscription_id
                        join subscription_plans pl on pl.id = s.plan_id
                        where sp.payment_number = :number
                        """, new MapSqlParameterSource("number", number), String.class);
                return plan.isEmpty() ? "Subscription" : "Subscription: " + plan.getFirst();
            }
            List<String> course = jdbc.queryForList("""
                    select c.title from orders o join courses c on c.id = o.course_id where o.order_number = :number
                    """, new MapSqlParameterSource("number", number), String.class);
            return course.isEmpty() ? "Payment " + number : course.getFirst();
        } catch (DataAccessException ex) {
            return "Payment " + number;
        }
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
