package com.course_aura_hub.assignment.dto;

import com.course_aura_hub.assignment.model.RubricScore;

import java.time.Instant;
import java.util.List;

public record SubmissionResponse(
        Integer id,
        // A short-lived signed link
        String fileUrl,
        String fileName,
        String comment,
        String status,
        Integer score,
        boolean passed,
        String feedback,
        // The breakdown by criterion, or null when not graded with a rubric
        List<RubricScore> rubricScores,
        Instant submittedAt,
        Instant gradedAt
) {
}
