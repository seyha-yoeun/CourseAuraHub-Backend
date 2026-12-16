package com.course_aura_hub.learner.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Tells wishlists about sales that have just started, every few minutes on one instance. Polling, rather than
 * announcing when an admin saves a sale, also covers sales scheduled to start later.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PriceAlertJob {

    static final int BATCH_SIZE = 50;
    private static final int MAX_BATCHES = 20;

    private final PriceAlertService priceAlertService;
    private final ClusterJobLock jobLock;

    @Scheduled(
            fixedDelayString = "${app.wishlist.price-alert-interval:PT5M}",
            initialDelayString = "${app.wishlist.price-alert-interval:PT5M}"
    )
    public void run() {
        jobLock.runExclusively("wishlist-price-alerts", Duration.ofMinutes(10), Duration.ofSeconds(30), () -> {
            for (int batch = 0; batch < MAX_BATCHES; batch++) {
                if (priceAlertService.announceStartedSales(BATCH_SIZE) < BATCH_SIZE) {
                    return;
                }
            }
            log.warn("Price alerts stopped after {} batches; the rest wait for the next run", MAX_BATCHES);
        });
    }
}
