package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import com.course_aura_hub.organization.config.TrainingReminderProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Reminds members of training deadlines once a day, on one instance at a time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class TrainingReminderJob {

    private static final int MAX_BATCHES = 50;

    private final TrainingDeadlineService trainingDeadlineService;
    private final TrainingReminderProperties properties;
    private final ClusterJobLock jobLock;

    @Scheduled(cron = "${app.training-reminders.cron:0 30 8 * * *}")
    public void run() {
        if (!properties.enabled()) {
            return;
        }
        jobLock.runExclusively("training-reminders", Duration.ofMinutes(30), Duration.ofMinutes(5), () -> {
            for (int batch = 0; batch < MAX_BATCHES; batch++) {
                if (trainingDeadlineService.remindDue() < properties.batchSize()) {
                    return;
                }
            }
            log.warn("Training reminders stopped after {} batches; the rest wait for the next run", MAX_BATCHES);
        });
    }
}
