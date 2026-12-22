package com.course_aura_hub.lessonrating.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.lessonrating.dto.LessonRatingRequest;
import com.course_aura_hub.lessonrating.dto.LessonRatingResponse;
import com.course_aura_hub.lessonrating.dto.LessonRatingSummaryResponse;

import java.util.List;
import java.util.Optional;

public interface LessonRatingService {

    /** Ratings needed before a lesson can be flagged, so one unhappy learner doesn't flag it. */
    int MIN_RATINGS_TO_FLAG = 3;

    /** A lesson with fewer helpful ratings than this share, in percent, is flagged. */
    int FLAG_BELOW_PERCENT = 70;

    Optional<LessonRatingResponse> findMine(String email, Integer lessonId);

    /** Rates the lesson, replacing any earlier rating. Enrolled learners only. */
    LessonRatingResponse rate(String email, Integer lessonId, LessonRatingRequest request);

    void delete(String email, Integer lessonId);

    /** Rated lessons of a course, the least helpful first. Course managers only. */
    List<LessonRatingSummaryResponse> summary(Actor actor, String slug);
}
