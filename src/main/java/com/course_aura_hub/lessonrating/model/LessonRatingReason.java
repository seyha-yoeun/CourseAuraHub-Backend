package com.course_aura_hub.lessonrating.model;

import com.course_aura_hub.common.exception.BusinessRuleException;

import java.util.Locale;

/** Why a lesson wasn't helpful. */
public enum LessonRatingReason {
    UNCLEAR,
    TOO_FAST,
    TOO_SLOW,
    OUTDATED,
    BROKEN,
    OTHER;

    public String apiValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static LessonRatingReason fromValue(String value) {
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException ex) {
            throw new BusinessRuleException("Reason must be unclear, too_fast, too_slow, outdated, broken or other");
        }
    }
}
