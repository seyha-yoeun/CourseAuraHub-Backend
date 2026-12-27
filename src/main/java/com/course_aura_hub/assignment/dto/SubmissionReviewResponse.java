package com.course_aura_hub.assignment.dto;

import com.course_aura_hub.assignment.model.RubricCriterion;

import java.util.List;

/** A submission as staff see it. No contact details, because instructors aren't admins. */
public record SubmissionReviewResponse(
        String studentName,
        Integer lessonId,
        String lessonTitle,
        String courseSlug,
        String courseTitle,
        Integer passScore,
        // The criteria to grade against, empty without a rubric
        List<RubricCriterion> rubric,
        SubmissionResponse submission
) {
}
