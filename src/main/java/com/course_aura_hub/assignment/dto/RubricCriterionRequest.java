package com.course_aura_hub.assignment.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RubricCriterionRequest(

        @NotBlank(message = "Give every criterion a title")
        @Size(max = 120, message = "Keep criterion titles under 120 characters")
        String title,

        @Size(max = 500, message = "Keep criterion descriptions under 500 characters")
        String description,

        @NotNull(message = "Points are required")
        @Min(value = 1, message = "Points must be between 1 and 100")
        @Max(value = 100, message = "Points must be between 1 and 100")
        Integer maxPoints
) {
}
