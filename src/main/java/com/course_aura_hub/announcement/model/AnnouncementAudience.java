package com.course_aura_hub.announcement.model;

import com.course_aura_hub.common.exception.BusinessRuleException;

import java.util.Locale;

/** Which of a course's learners an announcement goes to. */
public enum AnnouncementAudience {
    /** Everyone enrolled. */
    ALL(null),
    /** Not finished, and no activity in the course for a number of days. */
    INACTIVE(14),
    /** Enrolled without opening or completing anything. */
    NOT_STARTED(null),
    /** Next lesson is a given one, and no activity for a number of days. */
    STUCK(7),
    /** Finished the course without reviewing it. */
    FINISHED_NO_REVIEW(null);

    private final Integer defaultDays;

    AnnouncementAudience(Integer defaultDays) {
        this.defaultDays = defaultDays;
    }

    /** Days without activity when none are given, or null when the group doesn't depend on them. */
    public Integer defaultDays() {
        return defaultDays;
    }

    public String apiValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static AnnouncementAudience fromValue(String value) {
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException ex) {
            throw new BusinessRuleException(
                    "Audience must be all, inactive, not_started, stuck or finished_no_review");
        }
    }
}
