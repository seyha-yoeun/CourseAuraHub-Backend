package com.course_aura_hub.common.email;

/**
 * The provider that actually hands an email over (SMTP, or nothing when mail is off). Only the email outbox calls
 * it; everything else sends through {@link EmailSender}, which queues first. Implementations must never log message
 * bodies, which can contain one-time codes and reset links.
 */
public interface EmailTransport {

    /**
     * Delivers the message synchronously.
     *
     * @throws EmailDeliveryException when the provider rejects or cannot accept the message
     */
    void send(EmailMessage message);

    /** False when delivery is switched off, so nothing is queued that could never be sent. */
    default boolean enabled() {
        return true;
    }
}
