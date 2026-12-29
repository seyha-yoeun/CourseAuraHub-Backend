package com.course_aura_hub.organization.controller;

import com.course_aura_hub.auth.security.AuthUserPrincipal;
import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationDtos;
import com.course_aura_hub.organization.service.TrainingDeadlineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Assigned training", description = "Deadlines on courses an organization assigned to its members")
public class TrainingController {

    private final TrainingDeadlineService trainingDeadlineService;

    @PutMapping("/api/v1/me/organizations/{slug}/seats/{courseSlug}/assignments/{userId}/deadline")
    @Operation(summary = "Set a training deadline",
            description = "Managers. Sets or moves the deadline and tells the member; a null dueAt removes it.")
    public ResponseEntity<ApiResponse<Void>> setDeadline(
            @PathVariable String slug, @PathVariable String courseSlug, @PathVariable UUID userId,
            @Valid @RequestBody OrganizationDtos.DeadlineRequest request, @AuthenticationPrincipal AuthUserPrincipal user) {
        trainingDeadlineService.setDeadline(Actor.of(user), slug, courseSlug, userId, request.dueAt());
        return ResponseEntity.ok(ApiResponse.success(request.dueAt() == null ? "Deadline removed" : "Deadline saved", null));
    }

    @GetMapping("/api/v1/me/organizations/{slug}/overdue")
    @Operation(summary = "Overdue training", description = "Managers. Members past a deadline who haven't finished, longest overdue first.")
    public ResponseEntity<ApiResponse<List<OrganizationDtos.OverdueTraining>>> overdue(
            @PathVariable String slug, @AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.success(trainingDeadlineService.findOverdue(Actor.of(user), slug)));
    }

    @GetMapping("/api/v1/me/training")
    @Operation(summary = "My assigned training", description = "My unfinished courses with a deadline from an organization, soonest first.")
    public ResponseEntity<ApiResponse<List<OrganizationDtos.MyTraining>>> mine(@AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.success(trainingDeadlineService.findMine(user.getUserId())));
    }
}
