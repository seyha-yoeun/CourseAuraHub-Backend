package com.course_aura_hub.cart.service;

import com.course_aura_hub.cart.config.CartReminderProperties;
import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Reminds abandoned carts once an hour, on one instance at a time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CartReminderJob {

    private final CartReminderService cartReminderService;
    private final CartReminderProperties properties;
    private final ClusterJobLock jobLock;

    @Scheduled(cron = "${app.cart-reminders.cron:0 20 * * * *}")
    public void run() {
        if (properties.enabled()) {
            jobLock.runExclusively("cart-reminders", Duration.ofMinutes(20), Duration.ofMinutes(1), () -> {
                int sent = cartReminderService.sendDue();
                if (sent > 0) {
                    log.info("Sent {} abandoned cart reminders", sent);
                }
            });
        }
    }
}
