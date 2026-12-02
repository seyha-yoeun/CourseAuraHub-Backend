package com.course_aura_hub.common.email.outbox.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Delivers due emails (retries, and any whose after-commit delivery didn't happen) and deletes old rows. Every
 * instance may deliver at once: emails are claimed with {@code skip locked}, so none is sent twice.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailOutboxJob {

    private final EmailOutboxService outbox;
    private final ClusterJobLock jobLock;

    @Scheduled(fixedDelayString = "${app.mail.outbox.poll-interval:PT15S}", initialDelayString = "${app.mail.outbox.poll-interval:PT15S}")
    public void deliverDue() {
        try {
            int attempted = outbox.deliverDue();
            if (attempted > 0) {
                log.info("Email outbox attempted {} due emails", attempted);
            }
        } catch (RuntimeException ex) {
            log.warn("Email outbox delivery round failed cause={}", ex.getClass().getSimpleName());
        }
    }

    @Scheduled(cron = "${app.mail.outbox.purge-cron:0 41 4 * * *}")
    public void purge() {
        jobLock.runExclusively("email-outbox-purge", Duration.ofMinutes(10), Duration.ofMinutes(1),
                () -> log.info("Email outbox purge removed {} rows", outbox.purge()));
    }
}
