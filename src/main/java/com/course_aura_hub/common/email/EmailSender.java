package com.course_aura_hub.common.email;

/**
 * Sends transactional email through the outbox: the email is saved (inside the caller's transaction when there is
 * one) and delivered after commit, then retried with growing delays if the provider fails. Call it inside the
 * business transaction, never from an after-commit callback: the outbox already waits for the commit, and a row
 * written after commit can be lost.
 */
public interface EmailSender {

    /**
     * Queues the message for delivery.
     *
     * @throws EmailDeliveryException when it can't be queued (mail is switched off, or the database failed)
     */
    void send(EmailMessage message);
}
