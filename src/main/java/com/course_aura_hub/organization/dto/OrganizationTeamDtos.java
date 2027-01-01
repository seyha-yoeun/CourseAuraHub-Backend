package com.course_aura_hub.organization.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrganizationTeamDtos {

    private OrganizationTeamDtos() {
    }

    public record Team(Integer id, String name, List<UUID> memberIds) {
    }

    /** @param memberIds everyone in the team; on an update this replaces the current list */
    public record TeamRequest(
            @NotBlank @Size(max = 80, message = "Team name must not exceed 80 characters") String name,
            @NotNull @Size(max = 500, message = "A team can have at most 500 members") List<@NotNull UUID> memberIds
    ) {
    }

    /** @param dueAt when the team should finish the course; null for no deadline */
    public record AssignRequest(@Future(message = "The deadline must be in the future") Instant dueAt) {
    }

    /** @param alreadyEnrolled team members who had the course before, so they got no seat and no new deadline */
    public record Assigned(int assigned, int alreadyEnrolled, OrganizationDtos.Seat seat) {
    }
}
