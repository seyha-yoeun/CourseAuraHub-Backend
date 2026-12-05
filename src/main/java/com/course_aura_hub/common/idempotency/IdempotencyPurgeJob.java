package com.course_aura_hub.common.idempotency;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Deletes idempotency keys past their time to live, once an hour on one instance. */
@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyPurgeJob {

    private final IdempotencyService idempotency;
    private final ClusterJobLock jobLock;

    @Scheduled(cron = "${app.idempotency.purge-cron:0 23 * * * *}")
    public void purge() {
        jobLock.runExclusively("idempotency-keys-purge", Duration.ofMinutes(10), Duration.ofMinutes(1), () -> {
            int removed = idempotency.purgeExpired();
            if (removed > 0) {
                log.info("Removed {} expired idempotency keys", removed);
            }
        });
    }
}
