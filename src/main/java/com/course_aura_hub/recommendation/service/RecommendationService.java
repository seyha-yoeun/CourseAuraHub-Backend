package com.course_aura_hub.recommendation.service;

import com.course_aura_hub.course.dto.CourseResponse;
import com.course_aura_hub.recommendation.dto.RecommendationDtos;

import java.util.List;

public interface RecommendationService {

    int DEFAULT_LIMIT = 6;
    int MAX_LIMIT = 20;
    int DEFAULT_SECTIONS = 2;
    int MAX_SECTIONS = 5;

    /** Published courses similar to the given published course, best match first. */
    List<CourseResponse> related(String slug, Integer limit);

    /**
     * Published courses for the learner, excluding ones they are enrolled in or have wishlisted and ones whose hard
     * prerequisites they haven't completed. New learners get trending courses mixed in.
     */
    List<CourseResponse> forLearner(String email, Integer limit);

    /** For each of the learner's most recently finished courses, the courses that follow on from it. */
    List<RecommendationDtos.BecauseYouFinished> becauseYouFinished(String email, Integer courses, Integer limit);
}
