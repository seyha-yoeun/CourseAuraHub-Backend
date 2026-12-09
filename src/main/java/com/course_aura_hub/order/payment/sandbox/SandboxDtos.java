package com.course_aura_hub.order.payment.sandbox;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the sandbox's hosted page and its admin webhook log exchange. */
public final class SandboxDtos {

    private SandboxDtos() {
    }

    /**
     * @param status           open, pending, paid, declined, expired or refunded
     * @param webhookDelivered the result reached the app (the order or subscription now knows)
     * @param returnPath       where the buyer goes back to in the app
     */
    public record Checkout(
            UUID id,
            String paymentNumber,
            String description,
            BigDecimal amount,
            String currency,
            String status,
            Instant expiresAt,
            boolean webhookDelivered,
            String returnPath
    ) {
    }

    /**
     * @param outcome   paid, declined, pending (decide later) or expired
     * @param sendTwice deliver the webhook twice, as providers sometimes do, to show it's handled once
     */
    public record CompleteRequest(@NotBlank(message = "Choose an outcome") String outcome, boolean sendTwice) {
    }

    public record Webhook(
            Long id,
            UUID paymentId,
            String paymentNumber,
            String outcome,
            String status,
            int attempts,
            Integer responseStatus,
            String lastError,
            Instant deliverAt,
            Instant deliveredAt,
            Long duplicateOf,
            Instant createdAt
    ) {
    }

    public record WebhookPage(List<Webhook> items, long total, int page, int size) {
    }
}
