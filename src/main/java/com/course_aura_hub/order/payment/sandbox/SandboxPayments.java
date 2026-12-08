package com.course_aura_hub.order.payment.sandbox;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The sandbox "provider's" own records of the payments it hosts. */
@Component
@RequiredArgsConstructor
public class SandboxPayments {

    public record Payment(UUID id, String number, BigDecimal amount, String currency, String status, Instant createdAt,
                          Instant expiresAt, Instant completedAt) {

        public boolean open() {
            return "OPEN".equals(status) || "PENDING".equals(status);
        }
    }

    static final RowMapper<Payment> PAYMENT = (rs, row) -> new Payment(rs.getObject("id", UUID.class),
            rs.getString("payment_number"), rs.getBigDecimal("amount"), rs.getString("currency"), rs.getString("status"),
            instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("expires_at")), instant(rs.getTimestamp("completed_at")));

    private final NamedParameterJdbcTemplate jdbc;
    private final SandboxProperties properties;

    /** A new hosted payment for this ORD-, GRP- or SUB- number. */
    public UUID open(String number, BigDecimal amount, String currency) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into sandbox_payments (id, payment_number, amount, currency, expires_at)
                values (:id, :number, :amount, :currency, now() + make_interval(secs => :ttlSeconds))
                """, new MapSqlParameterSource("id", id).addValue("number", number).addValue("amount", amount)
                .addValue("currency", currency).addValue("ttlSeconds", properties.sessionTtl().toSeconds()));
        return id;
    }

    public Optional<Payment> find(UUID id) {
        List<Payment> found = jdbc.query("select * from sandbox_payments where id = :id", new MapSqlParameterSource("id", id), PAYMENT);
        return found.stream().findFirst();
    }

    /** Refunds the paid sandbox payments for this number (the money "goes back"). */
    public void markRefunded(String number) {
        jdbc.update("update sandbox_payments set status = 'REFUNDED' where payment_number = :number and status = 'PAID'",
                new MapSqlParameterSource("number", number));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
