package com.course_aura_hub.recommendation.dto;

import com.course_aura_hub.course.dto.CourseResponse;

import java.util.List;

/** Recommendation shapes beyond a plain list of courses. */
public final class RecommendationDtos {

    private RecommendationDtos() {
    }

    /**
     * Courses that follow on from one the learner finished.
     *
     * @param course  the finished course the suggestions are based on
     * @param courses the suggestions, best match first; never empty
     */
    public record BecauseYouFinished(FinishedCourse course, List<CourseResponse> courses) {
    }

    public record FinishedCourse(String slug, String title) {
    }
}
