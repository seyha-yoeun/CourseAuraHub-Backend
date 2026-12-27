package com.course_aura_hub.announcement.dto;

import com.course_aura_hub.announcement.model.CourseAnnouncement;

import java.time.Instant;

public record AnnouncementResponse(
        Long id,
        String courseSlug,
        String title,
        String body,
        String authorName,
        // draft, scheduled or sent
        String status,
        Instant publishAt,
        Instant sentAt,
        Instant createdAt,
        // Who it goes to, and how many got it once sent. For staff only: null in a learner's own list
        AudienceResponse audience,
        Integer recipients
) {

    public static AnnouncementResponse from(CourseAnnouncement announcement) {
        return build(announcement, AudienceResponse.from(announcement), announcement.getRecipientCount());
    }

    /** Leaves out the audience, so nobody reads that they were picked for being inactive. */
    public static AnnouncementResponse forLearner(CourseAnnouncement announcement) {
        return build(announcement, null, null);
    }

    private static AnnouncementResponse build(
            CourseAnnouncement announcement, AudienceResponse audience, Integer recipients) {
        return new AnnouncementResponse(
                announcement.getId(),
                announcement.getCourse().getSlug(),
                announcement.getTitle(),
                announcement.getBody(),
                announcement.getAuthorName(),
                announcement.getStatus().apiValue(),
                announcement.getPublishAt(),
                announcement.getSentAt(),
                announcement.getCreatedAt(),
                audience,
                recipients
        );
    }
}
