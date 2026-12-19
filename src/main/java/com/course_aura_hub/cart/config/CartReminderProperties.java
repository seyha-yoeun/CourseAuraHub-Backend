package com.course_aura_hub.cart.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param enabled   whether abandoned carts are reminded at all
 * @param idleAfter how long a cart sits untouched before the reminder
 * @param repeat    the shortest gap between two reminders to the same learner
 * @param batchSize the most reminders in one run; the rest wait for the next run
 */
@ConfigurationProperties(prefix = "app.cart-reminders")
public record CartReminderProperties(boolean enabled, Duration idleAfter, Duration repeat, int batchSize) {

    public CartReminderProperties {
        if (idleAfter == null || idleAfter.isNegative() || idleAfter.isZero()) {
            idleAfter = Duration.ofHours(24);
        }
        if (repeat == null || repeat.isNegative()) {
            repeat = Duration.ofDays(7);
        }
        if (batchSize <= 0) {
            batchSize = 500;
        }
    }
}
