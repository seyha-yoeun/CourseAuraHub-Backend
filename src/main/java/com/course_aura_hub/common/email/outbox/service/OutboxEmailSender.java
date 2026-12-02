package com.course_aura_hub.common.email.outbox.service;

import com.course_aura_hub.common.email.EmailDeliveryException;
import com.course_aura_hub.common.email.EmailMessage;
import com.course_aura_hub.common.email.EmailSender;
import com.course_aura_hub.common.email.EmailTransport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** The {@link EmailSender} everything uses: every email goes through the outbox. */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxEmailSender implements EmailSender {

    private final EmailTransport transport;
    private final EmailOutboxService outbox;

    @Override
    public void send(EmailMessage message) {
        // Nothing could ever deliver it, so say so now instead of queueing it forever
        if (!transport.enabled()) {
            log.warn("Email delivery is disabled (app.mail.enabled=false); dropped subject=\"{}\"", message.subject());
            throw new EmailDeliveryException("Email delivery is disabled");
        }
        try {
            outbox.enqueue(message);
        } catch (DataAccessException ex) {
            throw new EmailDeliveryException("The email could not be queued", ex);
        }
    }
}
