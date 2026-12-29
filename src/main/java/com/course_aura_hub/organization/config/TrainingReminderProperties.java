package com.course_aura_hub.organization.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param enabled      whether members are reminded of training deadlines at all
 * @param remindBefore how long before the deadline the first reminder goes out
 * @param batchSize    the most reminders of each kind in one transaction
 */
@ConfigurationProperties(prefix = "app.training-reminders")
public record TrainingReminderProperties(boolean enabled, Duration remindBefore, int batchSize) {

    public TrainingReminderProperties {
        if (remindBefore == null || remindBefore.isNegative() || remindBefore.isZero()) {
            remindBefore = Duration.ofDays(3);
        }
        if (batchSize <= 0) {
            batchSize = 200;
        }
    }
}
