package com.course_aura_hub.common.email.outbox.service;

import com.course_aura_hub.common.email.EmailMessage;
import com.course_aura_hub.common.email.outbox.dto.EmailOutboxDtos;

/** Saves emails, delivers them after commit, retries failures and lets admins see and resend failed ones. */
public interface EmailOutboxService {

    /** Saves the email (inside the caller's transaction when there is one) and delivers it once that commits. */
    void enqueue(EmailMessage message);

    /** Delivers every email that is due now; returns how many were attempted. */
    int deliverDue();

    /** Deletes sent and expired rows past their retention, and failed ones past theirs. */
    int purge();

    /** status PENDING, SENT, FAILED or EXPIRED; null for all. Newest change first. */
    EmailOutboxDtos.Page list(String status, int page, int size);

    /** Queues a failed email again from its first attempt. */
    EmailOutboxDtos.Entry retry(Long id);
}
