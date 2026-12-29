package com.course_aura_hub.instructor.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.instructor.dto.CourseAnalyticsResponse;
import com.course_aura_hub.instructor.dto.VideoDropOffResponse;

public interface InstructorAnalyticsService {

    /** Funnel, quiz, assignment, review and monthly figures for a course the actor manages. */
    CourseAnalyticsResponse courseAnalytics(Actor actor, String slug);

    /** Where learners stop watching one video of a course the actor manages. */
    VideoDropOffResponse videoDropOff(Actor actor, String slug, Integer lessonId);
}
