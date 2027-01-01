package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationDtos;
import com.course_aura_hub.organization.dto.OrganizationTeamDtos;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OrganizationService {

    OrganizationDtos.Detail create(OrganizationDtos.CreateRequest request, UUID adminId);

    List<OrganizationDtos.Summary> findAll();

    /** Admin: sets how many seats an organization has for a course; never fewer than are in use. */
    OrganizationDtos.Seat setSeats(String slug, OrganizationDtos.SeatRequest request);

    List<OrganizationDtos.Summary> findMine(UUID userId);

    OrganizationDtos.Detail find(Actor actor, String slug);

    OrganizationDtos.Invite invite(Actor actor, String slug, OrganizationDtos.InviteRequest request);

    OrganizationDtos.Summary accept(Actor actor, String token);

    /** @param dueAt when the member should finish the course; null for no deadline */
    OrganizationDtos.Seat assignSeat(Actor actor, String slug, String courseSlug, UUID memberId, Instant dueAt);

    /**
     * Gives a seat to everyone in the team who doesn't have the course yet, or to nobody when there aren't enough.
     *
     * @param dueAt when they should finish it; null for no deadline
     */
    OrganizationTeamDtos.Assigned assignTeam(Actor actor, String slug, String courseSlug, Integer teamId, Instant dueAt);

    void removeMember(Actor actor, String slug, UUID memberId);

    List<OrganizationDtos.MemberProgress> progress(Actor actor, String slug);
}
