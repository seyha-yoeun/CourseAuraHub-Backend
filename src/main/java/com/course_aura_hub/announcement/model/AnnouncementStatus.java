package com.course_aura_hub.announcement.model;

import java.util.Locale;

/** Only SENT announcements reach learners. */
public enum AnnouncementStatus {
    DRAFT,
    SCHEDULED,
    SENT;

    public String apiValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
