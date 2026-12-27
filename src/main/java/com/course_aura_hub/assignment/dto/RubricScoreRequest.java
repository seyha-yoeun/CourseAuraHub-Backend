package com.course_aura_hub.assignment.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RubricScoreRequest(

        @NotBlank(message = "Criterion is required")
        String criterionId,

        @NotNull(message = "Points are required")
        @Min(value = 0, message = "Points can't be negative")
        Integer points,

        @Size(max = 500, message = "Keep criterion comments under 500 characters")
        String comment
) {
}
