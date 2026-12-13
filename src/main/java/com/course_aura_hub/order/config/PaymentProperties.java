package com.course_aura_hub.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param provider       active gateway; blank disables paid checkout
 * @param currency       ISO 4217 code that orders are charged in
 * @param webhookSecret  shared secret used to authenticate provider webhooks
 * @param checkoutExpiry how long a checkout stays open before the order expires
 */
@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(String provider, String currency, String webhookSecret, Duration checkoutExpiry) {

    private static final Duration DEFAULT_CHECKOUT_EXPIRY = Duration.ofMinutes(30);

    public PaymentProperties {
        currency = currency == null || currency.isBlank() ? "USD" : currency.trim().toUpperCase();
        if (checkoutExpiry == null || checkoutExpiry.isZero() || checkoutExpiry.isNegative()) {
            checkoutExpiry = DEFAULT_CHECKOUT_EXPIRY;
        }
    }
}
