package com.course_aura_hub.learner.dto;

import jakarta.validation.constraints.NotNull;

public record PriceAlertPreferenceRequest(
        @NotNull(message = "Say whether price alerts are on")
        Boolean enabled
) {
}
