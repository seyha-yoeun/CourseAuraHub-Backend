package com.course_aura_hub.common.email.outbox.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/**
 * How the email outbox retries and how long it keeps rows.
 *
 * @param batchSize       emails claimed per round of the delivery job
 * @param lease           how long a claimed email is left alone before it counts as due again (a crashed send)
 * @param retryDelays     waits after the 1st, 2nd, ... failed attempt; one attempt more than delays, then FAILED
 * @param sentRetention   sent and expired rows are deleted after this
 * @param failedRetention failed rows (kept so an admin can send them again) are deleted after this
 */
@ConfigurationProperties(prefix = "app.mail.outbox")
public record EmailOutboxProperties(
        @DefaultValue("50") int batchSize,
        @DefaultValue("2m") Duration lease,
        @DefaultValue({"1m", "5m", "30m", "2h", "6h"}) List<Duration> retryDelays,
        @DefaultValue("14d") Duration sentRetention,
        @DefaultValue("30d") Duration failedRetention
) {

    public EmailOutboxProperties {
        if (batchSize < 1 || lease == null || lease.isNegative() || lease.isZero()) {
            throw new IllegalArgumentException("app.mail.outbox needs a positive batch-size and lease");
        }
        retryDelays = retryDelays == null ? List.of() : List.copyOf(retryDelays);
    }

    /** Attempts before an email is marked FAILED. */
    public int maxAttempts() {
        return retryDelays.size() + 1;
    }
}
