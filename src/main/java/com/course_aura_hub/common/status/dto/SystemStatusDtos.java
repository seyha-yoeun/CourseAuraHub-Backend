package com.course_aura_hub.common.status.dto;

import java.time.Instant;
import java.util.List;

/** What the admin System status page shows. Statuses and states are lowercase words, for the UI to label. */
public final class SystemStatusDtos {

    private SystemStatusDtos() {
    }

    /**
     * @param overall ok, degraded (something needs attention, the app still works) or down (the database is out)
     */
    public record SystemStatus(
            String overall,
            Instant checkedAt,
            List<Component> components,
            List<Circuit> circuits,
            Outbox emailOutbox,
            List<Job> jobs
    ) {
    }

    /**
     * @param name      database, storage or mail
     * @param status    up, degraded, down or disabled
     * @param detail    one plain sentence about it (never a provider's error message)
     * @param latencyMs how long the check took, when one was made
     */
    public record Component(String name, String status, String detail, Long latencyMs) {
    }

    /** @param state closed (calls go through), open (failing fast) or half_open (the next call is a trial) */
    public record Circuit(String name, String state) {
    }

    /**
     * @param failedLastDay emails that gave up in the last 24 hours (resend them from the Emails page)
     * @param oldestPendingAt when the oldest email still waiting was queued; null when none waits
     */
    public record Outbox(long pending, long failed, long failedLastDay, Instant oldestPendingAt) {
    }

    /** A scheduled job that takes the cluster lock: when an instance last started it, and when its lease ends. */
    public record Job(String name, Instant lastStartedAt, Instant leaseEndsAt) {
    }
}
