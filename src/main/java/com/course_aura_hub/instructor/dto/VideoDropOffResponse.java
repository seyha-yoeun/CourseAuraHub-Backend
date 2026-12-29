package com.course_aura_hub.instructor.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Where learners stop watching one video. Aggregates only, never learner identities.
 *
 * @param finished      enrolled learners who completed the lesson
 * @param stopped       learners who left it unfinished and haven't been back for {@code idleDays}
 * @param stillWatching learners who left off more recently, so they may well continue; not in the segments
 * @param segments      the video cut into equal stretches, in order; empty when its length is unknown
 */
public record VideoDropOffResponse(
        Integer lessonId,
        String title,
        int lengthSeconds,
        int idleDays,
        long finished,
        long stopped,
        long stillWatching,
        List<Segment> segments
) {

    /**
     * @param stopped       learners whose last position is in this stretch
     * @param remainingRate percentage of finished and stopped learners who got past it
     */
    public record Segment(int startSeconds, int endSeconds, long stopped, BigDecimal remainingRate) {
    }
}
