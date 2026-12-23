package com.course_aura_hub.lessonrating.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record LessonRatingRequest(
        @NotNull(message = "Say whether the lesson was helpful")
        Boolean helpful,
        // unclear, too_fast, too_slow, outdated, broken or other; only with helpful false
        String reason,
        @Size(max = 500, message = "Comment must not exceed 500 characters")
        String comment
) {
}
