package com.course_aura_hub.lessonrating.controller;

import com.course_aura_hub.auth.security.AuthUserPrincipal;
import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.lessonrating.dto.LessonRatingRequest;
import com.course_aura_hub.lessonrating.dto.LessonRatingResponse;
import com.course_aura_hub.lessonrating.dto.LessonRatingSummaryResponse;
import com.course_aura_hub.lessonrating.service.LessonRatingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Lesson ratings", description = "Thumbs up or down on a lesson, and how a course's lessons are rated")
public class LessonRatingController {

    private static final String MINE = "/api/v1/me/lessons/{lessonId}/rating";

    private final LessonRatingService ratingService;

    @GetMapping(MINE)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "My rating of a lesson", description = "Null when I haven't rated it.")
    public ResponseEntity<ApiResponse<LessonRatingResponse>> mine(
            @PathVariable Integer lessonId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                ratingService.findMine(authentication.getName(), lessonId).orElse(null)));
    }

    @PutMapping(MINE)
    @PreAuthorize("isAuthenticated()")
    @Operation(
            summary = "Rate a lesson",
            description = "Enrolled learners only; replaces any earlier rating. With helpful false, a reason "
                    + "(unclear, too_fast, too_slow, outdated, broken or other) and a comment of up to 500 characters "
                    + "may say why. Instructors see the counts and comments, never who rated."
    )
    public ResponseEntity<ApiResponse<LessonRatingResponse>> rate(
            @PathVariable Integer lessonId,
            @Valid @RequestBody LessonRatingRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                "Thanks for rating this lesson", ratingService.rate(authentication.getName(), lessonId, request)));
    }

    @DeleteMapping(MINE)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Take back my rating", description = "Idempotent.")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Integer lessonId, Authentication authentication) {
        ratingService.delete(authentication.getName(), lessonId);
        return ResponseEntity.ok(ApiResponse.success("Rating removed", null));
    }

    @GetMapping("/api/v1/instructor/courses/{slug}/lesson-ratings")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(
            summary = "How a course's lessons are rated",
            description = "Rated lessons only, the least helpful first. needsAttention marks lessons with at least "
                    + LessonRatingService.MIN_RATINGS_TO_FLAG + " ratings, fewer than "
                    + LessonRatingService.FLAG_BELOW_PERCENT + "% of them helpful."
    )
    public ResponseEntity<ApiResponse<List<LessonRatingSummaryResponse>>> summary(
            @PathVariable String slug,
            @AuthenticationPrincipal AuthUserPrincipal user
    ) {
        return ResponseEntity.ok(ApiResponse.success(ratingService.summary(Actor.of(user), slug)));
    }
}
