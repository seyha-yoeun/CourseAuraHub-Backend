package com.course_aura_hub.organization.controller;

import com.course_aura_hub.auth.security.AuthUserPrincipal;
import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationTeamDtos;
import com.course_aura_hub.organization.service.OrganizationService;
import com.course_aura_hub.organization.service.OrganizationTeamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Organization teams", description = "Groups of members for assigning courses and reporting. Managers only")
public class OrganizationTeamController {

    private static final String TEAMS = "/api/v1/me/organizations/{slug}/teams";

    private final OrganizationTeamService teamService;
    private final OrganizationService organizationService;

    @GetMapping(TEAMS)
    @Operation(summary = "Teams", description = "Managers. Every team with its members.")
    public ResponseEntity<ApiResponse<List<OrganizationTeamDtos.Team>>> all(
            @PathVariable String slug, @AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.success(teamService.findAll(Actor.of(user), slug)));
    }

    @PostMapping(TEAMS)
    @Operation(summary = "Create a team", description = "Managers. Names are unique in the organization.")
    public ResponseEntity<ApiResponse<OrganizationTeamDtos.Team>> create(
            @PathVariable String slug, @Valid @RequestBody OrganizationTeamDtos.TeamRequest request,
            @AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Team created", teamService.create(Actor.of(user), slug, request)));
    }

    @PutMapping(TEAMS + "/{teamId}")
    @Operation(summary = "Update a team", description = "Managers. Renames it and replaces its members.")
    public ResponseEntity<ApiResponse<OrganizationTeamDtos.Team>> update(
            @PathVariable String slug, @PathVariable Integer teamId,
            @Valid @RequestBody OrganizationTeamDtos.TeamRequest request, @AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.success("Team saved", teamService.update(Actor.of(user), slug, teamId, request)));
    }

    @DeleteMapping(TEAMS + "/{teamId}")
    @Operation(summary = "Delete a team", description = "Managers. Its people stay in the organization and keep their courses.")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable String slug, @PathVariable Integer teamId, @AuthenticationPrincipal AuthUserPrincipal user) {
        teamService.delete(Actor.of(user), slug, teamId);
        return ResponseEntity.ok(ApiResponse.success("Team deleted", null));
    }

    @PostMapping(TEAMS + "/{teamId}/courses/{courseSlug}")
    @Operation(summary = "Assign a course to a team",
            description = "Managers. Gives a seat to everyone in the team who doesn't have the course yet, or to nobody when "
                    + "there aren't enough seats. People who join the team later are not assigned.")
    public ResponseEntity<ApiResponse<OrganizationTeamDtos.Assigned>> assign(
            @PathVariable String slug, @PathVariable Integer teamId, @PathVariable String courseSlug,
            @Valid @RequestBody OrganizationTeamDtos.AssignRequest request, @AuthenticationPrincipal AuthUserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.success("Seats assigned",
                organizationService.assignTeam(Actor.of(user), slug, courseSlug, teamId, request.dueAt())));
    }
}
