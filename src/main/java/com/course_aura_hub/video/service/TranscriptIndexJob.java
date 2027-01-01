package com.course_aura_hub.video.service;

import com.course_aura_hub.common.scheduling.ClusterJobLock;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Makes new captions searchable within about a minute, on one instance at a time. */
@Component
@RequiredArgsConstructor
public class TranscriptIndexJob {

    private final TranscriptIndexer indexer;
    private final ClusterJobLock jobLock;

    @Scheduled(fixedDelayString = "${app.video.transcript-index-interval:60000}")
    public void run() {
        jobLock.runExclusively("transcript-index", Duration.ofMinutes(15), Duration.ZERO, indexer::indexPending);
    }
}
