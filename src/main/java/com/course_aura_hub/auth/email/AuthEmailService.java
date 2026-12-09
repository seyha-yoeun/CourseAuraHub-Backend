package com.course_aura_hub.auth.email;

import com.course_aura_hub.auth.model.AuditEventType;
import com.course_aura_hub.auth.model.AuditOutcome;
import com.course_aura_hub.auth.service.AuthAuditEntry;
import com.course_aura_hub.auth.service.AuthAuditService;
import com.course_aura_hub.common.email.EmailDeliveryException;
import com.course_aura_hub.common.email.EmailSender;
import com.course_aura_hub.common.i18n.UserLanguages;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Sends auth emails. Must be called outside database transactions so a slow SMTP server never
 * holds row locks or connections.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthEmailService {

    private final EmailSender emailSender;
    private final AuthEmailRenderer renderer;
    private final AuthAuditService auditService;
    private final UserLanguages userLanguages;

    /**
     * Queues the email in the outbox, which retries failed deliveries.
     *
     * @throws EmailDeliveryException when it can't be queued (mail switched off, database down); callers decide
     *                                whether that is fatal
     */
    public void send(AuthEmail email) {
        try {
            // In the account's language; an address with no account yet gets the platform default
            emailSender.send(renderer.render(email, userLanguages.ofEmail(email.to())));
        } catch (EmailDeliveryException ex) {
            auditService.record(AuthAuditEntry.builder()
                    .type(AuditEventType.EMAIL_DELIVERY_FAILED)
                    .outcome(AuditOutcome.FAILURE)
                    .email(email.to())
                    .reason(email.getClass().getSimpleName())
                    .metadata(Map.of("template", email.getClass().getSimpleName()))
                    .build());
            throw ex;
        }
    }

    /** For notifications whose failure must not change the API response (and must not reveal anything). */
    public void sendQuietly(AuthEmail email) {
        try {
            send(email);
        } catch (EmailDeliveryException ex) {
            log.warn("Notification email not delivered template={}", email.getClass().getSimpleName());
        }
    }
}
