package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationDtos;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Deadlines on the courses an organization assigned to its members. */
public interface TrainingDeadlineService {

    /** Managers: sets, moves or (with null) removes the deadline of a course already assigned to a member. */
    void setDeadline(Actor actor, String slug, String courseSlug, UUID memberId, Instant dueAt);

    /** Managers: current members who haven't finished a course by its deadline, longest overdue first. */
    List<OrganizationDtos.OverdueTraining> findOverdue(Actor actor, String slug);

    /** The caller's own unfinished courses with a deadline, soonest first. */
    List<OrganizationDtos.MyTraining> findMine(UUID userId);

    /**
     * Sends one batch of "due soon" and "overdue" reminders.
     *
     * @return the size of the larger batch; a full batch means there may be more
     */
    int remindDue();
}
