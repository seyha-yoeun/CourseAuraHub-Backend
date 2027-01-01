package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.DuplicateResourceException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationTeamDtos;
import com.course_aura_hub.organization.model.Organization;
import com.course_aura_hub.organization.repository.OrganizationTeamRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizationTeamServiceImpl implements OrganizationTeamService {

    private final OrganizationAccess access;
    private final OrganizationTeamRepository teamRepository;

    @Override
    @Transactional(readOnly = true)
    public List<OrganizationTeamDtos.Team> findAll(Actor actor, String slug) {
        return teamRepository.findAll(managed(actor, slug).getId());
    }

    @Override
    @Transactional
    public OrganizationTeamDtos.Team create(Actor actor, String slug, OrganizationTeamDtos.TeamRequest request) {
        Organization organization = managed(actor, slug);
        String name = request.name().trim();
        requireFreeName(organization, name, 0);
        Integer teamId = teamRepository.insert(organization.getId(), name);
        List<UUID> members = setMembers(organization, teamId, request.memberIds());
        log.info("Organization team created organizationId={} teamId={} members={}", organization.getId(), teamId, members.size());
        return new OrganizationTeamDtos.Team(teamId, name, members);
    }

    @Override
    @Transactional
    public OrganizationTeamDtos.Team update(Actor actor, String slug, Integer teamId, OrganizationTeamDtos.TeamRequest request) {
        Organization organization = managed(actor, slug);
        String name = request.name().trim();
        requireFreeName(organization, name, teamId);
        // The update also locks the team, so two managers saving at once don't mix their member lists
        if (teamRepository.rename(organization.getId(), teamId, name) == 0) {
            throw ResourceNotFoundException.of("Team", teamId);
        }
        List<UUID> members = setMembers(organization, teamId, request.memberIds());
        log.info("Organization team updated organizationId={} teamId={} members={}", organization.getId(), teamId, members.size());
        return new OrganizationTeamDtos.Team(teamId, name, members);
    }

    @Override
    @Transactional
    public void delete(Actor actor, String slug, Integer teamId) {
        Organization organization = managed(actor, slug);
        if (teamRepository.delete(organization.getId(), teamId) == 0) {
            throw ResourceNotFoundException.of("Team", teamId);
        }
        log.info("Organization team deleted organizationId={} teamId={}", organization.getId(), teamId);
    }

    private List<UUID> setMembers(Organization organization, Integer teamId, List<UUID> requested) {
        Set<UUID> wanted = new LinkedHashSet<>(requested);
        teamRepository.removeOthers(organization.getId(), teamId, wanted);
        teamRepository.addMembers(organization.getId(), teamId, wanted);
        List<UUID> members = teamRepository.memberIds(organization.getId(), teamId);
        if (members.size() != wanted.size()) {
            throw new BusinessRuleException("Only members of this organization can be in a team");
        }
        return members;
    }

    private void requireFreeName(Organization organization, String name, Integer exceptTeamId) {
        if (teamRepository.nameTaken(organization.getId(), name, exceptTeamId)) {
            throw new DuplicateResourceException("A team with this name already exists");
        }
    }

    private Organization managed(Actor actor, String slug) {
        Organization organization = access.requireOrganization(slug);
        access.requireManager(organization, actor);
        return organization;
    }
}
