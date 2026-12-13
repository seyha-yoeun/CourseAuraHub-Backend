package com.course_aura_hub.recommendation.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Ranks learners' recommendations nightly, on one instance at a time. */
@Component
@RequiredArgsConstructor
public class RecommendationPrecomputeJob {

    private final RecommendationPrecomputer precomputer;
    private final ClusterJobLock jobLock;

    @Scheduled(cron = "${app.recommendations.precompute-cron:0 15 2 * * *}")
    public void run() {
        jobLock.runExclusively("recommendations-precompute", Duration.ofHours(2), Duration.ofMinutes(5),
                precomputer::precompute);
    }
}
