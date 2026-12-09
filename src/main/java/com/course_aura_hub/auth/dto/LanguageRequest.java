package com.course_aura_hub.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record LanguageRequest(
        @Schema(description = "en or km", example = "km")
        @NotBlank(message = "Language is required")
        @Pattern(regexp = "en|km", message = "Language must be en or km")
        String language
) {
}
