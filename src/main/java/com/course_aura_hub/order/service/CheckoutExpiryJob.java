package com.course_aura_hub.order.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Expires orders left unpaid past {@code app.payment.checkout-expiry}, once a minute on one instance. Each batch
 * commits on its own, so a large backlog never holds locks for long.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CheckoutExpiryJob {

    static final int BATCH_SIZE = 200;
    private static final int MAX_BATCHES = 25;

    private final OrderService orderService;
    private final ClusterJobLock jobLock;

    @Scheduled(
            fixedDelayString = "${app.payment.checkout-expiry-interval:PT1M}",
            initialDelayString = "${app.payment.checkout-expiry-interval:PT1M}"
    )
    public void expire() {
        jobLock.runExclusively("checkout-expiry", Duration.ofMinutes(5), Duration.ofSeconds(20), () -> {
            for (int batch = 0; batch < MAX_BATCHES; batch++) {
                if (orderService.expireStale(BATCH_SIZE) < BATCH_SIZE) {
                    return;
                }
            }
            log.warn("Checkout expiry stopped after {} batches; the rest wait for the next run", MAX_BATCHES);
        });
    }
}
