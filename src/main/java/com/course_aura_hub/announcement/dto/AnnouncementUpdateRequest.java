package com.course_aura_hub.announcement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Edits a draft or scheduled announcement; null fields stay as they are. {@code draft: true} turns a scheduled one
 * back into a draft, {@code draft: false} schedules a draft for its publish time.
 */
public record AnnouncementUpdateRequest(
        @Size(max = 150, message = "Title must not exceed 150 characters")
        @Pattern(regexp = "(?s).*\\S.*", message = "Title must not be blank")
        String title,
        @Size(max = 5000, message = "Message must not exceed 5000 characters")
        @Pattern(regexp = "(?s).*\\S.*", message = "Message must not be blank")
        String body,
        Boolean draft,
        Instant publishAt,
        // Replaces the whole audience, days and lesson included
        @Valid AudienceRequest audience
) {
}
