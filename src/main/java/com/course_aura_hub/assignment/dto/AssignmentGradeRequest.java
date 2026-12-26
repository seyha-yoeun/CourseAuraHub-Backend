package com.course_aura_hub.assignment.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AssignmentGradeRequest(

        // Required without a rubric. With one, the score is worked out from the points and this is ignored.
        @Min(value = 0, message = "Score must be between 0 and 100")
        @Max(value = 100, message = "Score must be between 0 and 100")
        Integer score,

        @Size(max = 2000, message = "Keep feedback under 2000 characters")
        String feedback,

        // One entry per criterion when the assignment has a rubric
        @Size(max = 20, message = "A rubric can have up to 20 criteria")
        List<@NotNull(message = "Criterion is required") @Valid RubricScoreRequest> rubricScores
) {
}
