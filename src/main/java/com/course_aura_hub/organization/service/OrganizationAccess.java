package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.exception.ForbiddenActionException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.model.Organization;
import com.course_aura_hub.organization.model.OrganizationMember;
import com.course_aura_hub.organization.model.OrganizationRole;
import com.course_aura_hub.organization.repository.OrganizationMemberRepository;
import com.course_aura_hub.organization.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Who may see and manage an organization. */
@Component
@RequiredArgsConstructor
class OrganizationAccess {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository memberRepository;

    Organization requireOrganization(String slug) {
        return organizationRepository.findBySlug(slug).orElseThrow(() -> ResourceNotFoundException.of("Organization", slug));
    }

    /** Admins act as owners of every organization. */
    OrganizationMember requireMembership(Organization organization, Actor actor) {
        return memberRepository.findById(new OrganizationMember.Id(organization.getId(), actor.userId()))
                .or(() -> actor.admin()
                        ? Optional.of(OrganizationMember.builder().role(OrganizationRole.OWNER).build())
                        : Optional.empty())
                // Non-members can't tell an organization exists
                .orElseThrow(() -> ResourceNotFoundException.of("Organization", organization.getSlug()));
    }

    OrganizationRole requireManager(Organization organization, Actor actor) {
        OrganizationRole role = requireMembership(organization, actor).getRole();
        if (!role.canManage()) {
            throw new ForbiddenActionException("Only the organization's managers can do this");
        }
        return role;
    }
}
