package com.course_aura_hub.common.email;

import java.time.Instant;

/**
 * Provider-agnostic email. {@code htmlBody} is optional; {@code textBody} is always sent.
 *
 * @param expiresAt when what the email carries (a code, a link) stops working; an email still unsent by then is
 *                  dropped instead of sent late. Null for emails that never go stale.
 */
public record EmailMessage(
        String to,
        String subject,
        String textBody,
        String htmlBody,
        Instant expiresAt
) {

    public EmailMessage(String to, String subject, String textBody, String htmlBody) {
        this(to, subject, textBody, htmlBody, null);
    }
}
