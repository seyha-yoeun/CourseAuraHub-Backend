package com.course_aura_hub.announcement.dto;

import com.course_aura_hub.announcement.model.CourseAnnouncement;
import com.course_aura_hub.curriculum.model.Lesson;

public record AudienceResponse(
        String type,
        Integer days,
        // Both null for a stuck audience whose lesson was deleted
        Integer lessonId,
        String lessonTitle
) {

    public static AudienceResponse from(CourseAnnouncement announcement) {
        Lesson lesson = announcement.getAudienceLesson();
        return new AudienceResponse(
                announcement.getAudience().apiValue(),
                announcement.getAudienceDays(),
                lesson == null ? null : lesson.getId(),
                lesson == null ? null : lesson.getTitle()
        );
    }
}
