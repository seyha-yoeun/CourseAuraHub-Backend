package com.course_aura_hub.organization.controller;

import com.course_aura_hub.auth.security.AuthUserPrincipal;
import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.export.service.CsvDownload;
import com.course_aura_hub.organization.dto.OrganizationAnalytics;
import com.course_aura_hub.organization.service.OrganizationAnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
@RequiredArgsConstructor
@Tag(name = "Organization reports", description = "Progress on assigned training, for an organization's managers")
public class OrganizationAnalyticsController {

    private final OrganizationAnalyticsService analyticsService;

    @GetMapping("/api/v1/me/organizations/{slug}/analytics")
    @Operation(summary = "Organization analytics",
            description = "Managers. Completion, overdue training and estimated learning time, in total and per course. teamId limits it to one team.")
    public ResponseEntity<ApiResponse<OrganizationAnalytics>> analytics(
            @PathVariable String slug, @RequestParam(required = false) Integer teamId, @AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.success(analyticsService.analytics(Actor.of(user), slug, teamId)));
    }

    @GetMapping("/api/v1/me/organizations/{slug}/exports/training.csv")
    @Operation(summary = "Training report CSV",
            description = "Managers. One row per member and assigned course: deadline, status, progress and certificate. teamId limits it to one team.")
    public void training(@PathVariable String slug, @RequestParam(required = false) Integer teamId,
                         @AuthenticationPrincipal AuthUserPrincipal user,
                         HttpServletResponse response) throws IOException {
        Actor actor = Actor.of(user);
        analyticsService.requireReport(actor, slug, teamId);
        CsvDownload.write(response, slug + "-training", out -> analyticsService.writeTraining(out, actor, slug, teamId));
    }
}
