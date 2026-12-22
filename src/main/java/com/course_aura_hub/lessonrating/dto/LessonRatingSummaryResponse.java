package com.course_aura_hub.lessonrating.dto;

import java.util.List;
import java.util.Map;

/**
 * How a course's rated lessons are doing, the least helpful first.
 *
 * @param helpfulPercent share of thumbs up, rounded
 * @param needsAttention enough ratings to trust, and too few of them helpful
 * @param reasons        how often each reason was given, by API value, most common first
 * @param recentComments the newest comments left with a thumbs down, without who wrote them
 */
public record LessonRatingSummaryResponse(
        Integer lessonId,
        String title,
        String sectionTitle,
        long helpful,
        long notHelpful,
        int helpfulPercent,
        boolean needsAttention,
        Map<String, Long> reasons,
        List<String> recentComments
) {
}
