package com.course_aura_hub.lessonrating.dto;

import com.course_aura_hub.lessonrating.model.LessonRating;

import java.time.Instant;

public record LessonRatingResponse(
        Integer lessonId,
        boolean helpful,
        String reason,
        String comment,
        Instant updatedAt
) {

    public static LessonRatingResponse from(LessonRating rating) {
        return new LessonRatingResponse(
                rating.getLessonId(),
                rating.isHelpful(),
                rating.getReason() == null ? null : rating.getReason().apiValue(),
                rating.getComment(),
                rating.getUpdatedAt()
        );
    }
}
