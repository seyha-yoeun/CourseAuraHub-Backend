package com.course_aura_hub.order.payment.sandbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Plays the provider's background part: delivers due webhooks every few seconds and expires payments nobody
 * finished. Safe on several instances at once (rows are claimed with skip locked).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = SandboxPaymentGateway.NAME)
public class SandboxWebhookJob {

    private final SandboxCheckoutService sandbox;

    @Scheduled(fixedDelayString = "${app.payment.sandbox.poll-interval:PT2S}", initialDelayString = "${app.payment.sandbox.poll-interval:PT2S}")
    public void deliver() {
        try {
            sandbox.deliverDue();
        } catch (RuntimeException ex) {
            log.warn("Sandbox webhook round failed cause={}", ex.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${app.payment.sandbox.expiry-interval:PT1M}", initialDelayString = "${app.payment.sandbox.expiry-interval:PT1M}")
    public void expire() {
        try {
            int expired = sandbox.expireStale();
            if (expired > 0) {
                log.info("Expired {} unfinished sandbox payments", expired);
            }
        } catch (RuntimeException ex) {
            log.warn("Sandbox expiry round failed cause={}", ex.getClass().getSimpleName());
        }
    }
}
