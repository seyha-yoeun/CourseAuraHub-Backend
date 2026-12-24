package com.course_aura_hub.follow.dto;

import java.time.Instant;

/** Shapes for following instructors. */
public final class FollowDtos {

    private FollowDtos() {
    }

    /** @param following false when nobody is signed in */
    public record FollowStatus(String handle, boolean following, long followers) {
    }

    public record FollowedInstructor(String handle, String name, String headline, String avatarUrl, Instant followedAt) {
    }
}
