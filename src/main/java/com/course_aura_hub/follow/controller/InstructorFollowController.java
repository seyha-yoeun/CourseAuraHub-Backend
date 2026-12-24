package com.course_aura_hub.follow.controller;

import com.course_aura_hub.auth.security.AuthUserPrincipal;
import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.follow.dto.FollowDtos;
import com.course_aura_hub.follow.service.InstructorFollowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Following", description = "Follow instructors to hear about their new courses and live classes")
public class InstructorFollowController {

    private final InstructorFollowService followService;

    @GetMapping("/api/v1/instructors/{handle}/followers")
    @Operation(
            summary = "An instructor's follower count",
            description = "Public. following says whether the signed-in user follows them; false when signed out."
    )
    public ResponseEntity<ApiResponse<FollowDtos.FollowStatus>> status(
            @PathVariable String handle,
            @AuthenticationPrincipal AuthUserPrincipal user
    ) {
        return ResponseEntity.ok(ApiResponse.success(followService.status(user == null ? null : user.getUserId(), handle)));
    }

    @GetMapping("/api/v1/me/following")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Instructors I follow", description = "Newest follow first.")
    public ResponseEntity<ApiResponse<List<FollowDtos.FollowedInstructor>>> following(
            @AuthenticationPrincipal AuthUserPrincipal user
    ) {
        return ResponseEntity.ok(ApiResponse.success(followService.findFollowed(user.getUserId())));
    }

    @PutMapping("/api/v1/me/following/{handle}")
    @PreAuthorize("isAuthenticated()")
    @Operation(
            summary = "Follow an instructor",
            description = "Idempotent. I'm told when they publish a course or schedule a live class."
    )
    public ResponseEntity<ApiResponse<FollowDtos.FollowStatus>> follow(
            @PathVariable String handle,
            @AuthenticationPrincipal AuthUserPrincipal user
    ) {
        return ResponseEntity.ok(ApiResponse.success("Following", followService.follow(user.getUserId(), handle)));
    }

    @DeleteMapping("/api/v1/me/following/{handle}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Unfollow an instructor", description = "Idempotent.")
    public ResponseEntity<ApiResponse<FollowDtos.FollowStatus>> unfollow(
            @PathVariable String handle,
            @AuthenticationPrincipal AuthUserPrincipal user
    ) {
        return ResponseEntity.ok(ApiResponse.success("Unfollowed", followService.unfollow(user.getUserId(), handle)));
    }
}
