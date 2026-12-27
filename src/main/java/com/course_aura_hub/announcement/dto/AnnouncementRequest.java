package com.course_aura_hub.announcement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record AnnouncementRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 150, message = "Title must not exceed 150 characters")
        String title,
        @NotBlank(message = "Message is required")
        @Size(max = 5000, message = "Message must not exceed 5000 characters")
        String body,
        // True saves it without sending
        Boolean draft,
        // A future time schedules it; omit to send now
        Instant publishAt,
        // Omit to reach everyone enrolled
        @Valid AudienceRequest audience
) {

    public AnnouncementRequest(String title, String body) {
        this(title, body, null, null, null);
    }

    public boolean isDraft() {
        return Boolean.TRUE.equals(draft);
    }
}
