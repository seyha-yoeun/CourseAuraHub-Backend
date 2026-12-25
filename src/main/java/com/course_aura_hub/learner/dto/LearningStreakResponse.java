package com.course_aura_hub.learner.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "Consecutive days with at least one completed lesson, in the requested time zone. "
        + "One missed day a week (Monday to Sunday) is covered by a streak freeze.")
public record LearningStreakResponse(

        @Schema(description = "Current streak in study days; still counts when the learner studied yesterday but "
                + "not yet today, or when a freeze covered yesterday", example = "4")
        int currentDays,

        @Schema(description = "Longest streak ever, in study days", example = "9")
        int longestDays,

        @Schema(description = "Whether a lesson was completed today", example = "true")
        boolean activeToday,

        @Schema(description = "Whether this week's freeze is still unused", example = "true")
        boolean freezeAvailable,

        @Schema(description = "Missed days a freeze covered within the current streak, oldest first")
        List<LocalDate> frozenDays
) {

    public static final LearningStreakResponse NONE = new LearningStreakResponse(0, 0, false, true, List.of());
}
