package com.course_aura_hub.order.payment.sandbox;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * The payment sandbox (PAYMENT_PROVIDER=sandbox).
 *
 * @param pageUrl        the frontend's sandbox payment page; checkout sends the buyer to {pageUrl}/{id}
 * @param sessionTtl     an unfinished sandbox payment expires after this, and its order is told it failed
 * @param webhookDelay   how long after the buyer's choice the webhook goes out (real ones are never instant)
 * @param webhookBaseUrl where webhooks are sent; empty means this server itself
 * @param maxAttempts    delivery attempts before a webhook is marked FAILED
 */
@ConfigurationProperties(prefix = "app.payment.sandbox")
public record SandboxProperties(
        @DefaultValue("http://localhost:3000/payments/sandbox") String pageUrl,
        @DefaultValue("30m") Duration sessionTtl,
        @DefaultValue("3s") Duration webhookDelay,
        @DefaultValue("") String webhookBaseUrl,
        @DefaultValue("5") int maxAttempts
) {

    public SandboxProperties {
        pageUrl = pageUrl.replaceAll("/+$", "");
        webhookBaseUrl = webhookBaseUrl == null ? "" : webhookBaseUrl.replaceAll("/+$", "");
    }
}
