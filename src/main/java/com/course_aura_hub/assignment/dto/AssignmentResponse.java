package com.course_aura_hub.assignment.dto;

import com.course_aura_hub.assignment.model.RubricCriterion;

import java.util.List;

public record AssignmentResponse(
        Integer id,
        Integer lessonId,
        String instructions,
        Integer passScore,
        boolean required,
        // Empty without a rubric
        List<RubricCriterion> rubric,
        // The caller's own submission, or null
        SubmissionResponse submission
) {
}
