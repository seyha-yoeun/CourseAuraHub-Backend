package com.course_aura_hub.common.email.outbox.dto;

import java.time.Instant;
import java.util.List;

/** What admins see of the email outbox. Bodies are never returned: they can hold codes and reset links. */
public final class EmailOutboxDtos {

    private EmailOutboxDtos() {
    }

    /**
     * @param lastError the kind of the last failure (an exception class), never the provider's message
     * @param canRetry  a failed email that still has its body and hasn't expired
     */
    public record Entry(
            Long id,
            String recipient,
            String subject,
            String status,
            int attempts,
            String lastError,
            Instant createdAt,
            Instant nextAttemptAt,
            Instant sentAt,
            Instant expiresAt,
            boolean canRetry
    ) {
    }

    public record Page(List<Entry> items, long total, int page, int size) {
    }
}
