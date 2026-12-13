package com.course_aura_hub.curriculum.model;

import java.util.Locale;

/** When learners may take ungraded practice rounds of a quiz. */
public enum QuizPractice {
    /** No practice. */
    OFF,
    /** Once the learner has passed, when the correct answers are already theirs to see. */
    AFTER_PASS,
    /** From the start; the correct answers stay hidden until the learner passes. */
    ALWAYS;

    public String apiValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** "off", "after_pass" or "always"; null or blank gives the default, {@link #AFTER_PASS}. */
    public static QuizPractice parse(String value) {
        return value == null || value.isBlank() ? AFTER_PASS : valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
