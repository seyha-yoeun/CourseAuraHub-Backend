package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationTeamDtos;

import java.util.List;

/** Teams inside an organization. Only its managers see and change them. */
public interface OrganizationTeamService {

    List<OrganizationTeamDtos.Team> findAll(Actor actor, String slug);

    OrganizationTeamDtos.Team create(Actor actor, String slug, OrganizationTeamDtos.TeamRequest request);

    /** Renames the team and replaces its members. */
    OrganizationTeamDtos.Team update(Actor actor, String slug, Integer teamId, OrganizationTeamDtos.TeamRequest request);

    /** The people stay in the organization and keep their courses. */
    void delete(Actor actor, String slug, Integer teamId);
}
