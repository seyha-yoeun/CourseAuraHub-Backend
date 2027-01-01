package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.organization.dto.OrganizationAnalytics;

import java.io.Writer;

/** Reports on assigned training, for an organization's managers. A null team id reports on everyone. */
public interface OrganizationAnalyticsService {

    OrganizationAnalytics analytics(Actor actor, String slug, Integer teamId);

    /** Checks access and the team before any bytes are written, so a refusal is a normal error response. */
    void requireReport(Actor actor, String slug, Integer teamId);

    /** One CSV row per member and assigned course, with names and emails. */
    void writeTraining(Writer out, Actor actor, String slug, Integer teamId);
}
