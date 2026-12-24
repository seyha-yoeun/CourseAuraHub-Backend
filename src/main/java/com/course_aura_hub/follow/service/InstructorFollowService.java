package com.course_aura_hub.follow.service;

import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.follow.dto.FollowDtos;

import java.util.List;
import java.util.UUID;

/** Following instructors, and telling followers what they do. */
public interface InstructorFollowService {

    /** Idempotent. Nobody can follow themselves. */
    FollowDtos.FollowStatus follow(UUID userId, String handle);

    /** Idempotent. */
    FollowDtos.FollowStatus unfollow(UUID userId, String handle);

    /** @param userId null when nobody is signed in */
    FollowDtos.FollowStatus status(UUID userId, String handle);

    List<FollowDtos.FollowedInstructor> findFollowed(UUID userId);

    /** Tells the owner's followers the course is published. Runs in the caller's transaction. */
    void announceCourse(Course course);

    /**
     * Tells the owner's followers about a new live class, except those enrolled in the course, who hear about it
     * already. Runs in the caller's transaction.
     */
    void announceLiveSession(Course course, String sessionTitle, String when);
}
