package com.course_aura_hub.announcement.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Sends scheduled announcements once a minute, on one instance at a time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnnouncementPublishJob {

    static final int BATCH_SIZE = 50;
    private static final int MAX_BATCHES = 10;

    private final AnnouncementService announcementService;
    private final ClusterJobLock jobLock;

    @Scheduled(
            fixedDelayString = "${app.announcements.publish-interval:PT1M}",
            initialDelayString = "${app.announcements.publish-interval:PT1M}"
    )
    public void run() {
        jobLock.runExclusively("scheduled-announcements", Duration.ofMinutes(5), Duration.ofSeconds(20), () -> {
            for (int batch = 0; batch < MAX_BATCHES; batch++) {
                if (announcementService.sendDue(BATCH_SIZE) < BATCH_SIZE) {
                    return;
                }
            }
            log.warn("Scheduled announcements stopped after {} batches; the rest wait for the next run", MAX_BATCHES);
        });
    }
}
