package com.course_aura_hub.announcement.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record AudienceRequest(
        // all, inactive, not_started, stuck or finished_no_review
        @NotBlank(message = "Audience is required")
        String type,
        // Days without activity: inactive (14 when left out) and stuck (7) only
        @Min(value = 1, message = "Days must be between 1 and 365")
        @Max(value = 365, message = "Days must be between 1 and 365")
        Integer days,
        // The lesson learners are stuck on; required for stuck
        Integer lessonId
) {
}
