package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.export.service.CsvWriter;
import com.course_aura_hub.organization.dto.OrganizationAnalytics;
import com.course_aura_hub.organization.model.Organization;
import com.course_aura_hub.organization.repository.OrganizationMemberRepository;
import com.course_aura_hub.organization.repository.OrganizationTeamRepository;
import com.course_aura_hub.organization.repository.TrainingReportRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.Writer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationAnalyticsServiceImpl implements OrganizationAnalyticsService {

    private static final Duration ACTIVE_WITHIN = Duration.ofDays(30);
    private static final String[] COLUMNS = {"member_name", "member_email", "role", "teams", "course_slug", "course_title",
            "assigned_at", "due_at", "status", "completed_lessons", "total_lessons", "progress_percent",
            "estimated_minutes_learned", "last_lesson_at", "completed_at", "certificate_number"};

    private final OrganizationAccess access;
    private final OrganizationMemberRepository memberRepository;
    private final OrganizationTeamRepository teamRepository;
    private final TrainingReportRepository reportRepository;

    @Override
    public OrganizationAnalytics analytics(Actor actor, String slug, Integer teamId) {
        Organization organization = managed(actor, slug, teamId);
        TrainingReportRepository.Totals totals =
                reportRepository.totals(organization.getId(), teamId, Instant.now().minus(ACTIVE_WITHIN));
        return new OrganizationAnalytics(
                teamId == null ? memberRepository.countByIdOrganizationId(organization.getId())
                        : teamRepository.memberIds(organization.getId(), teamId).size(),
                totals.learners(),
                totals.activeLearners(),
                totals.assignments(),
                totals.completed(),
                percent(totals.completed(), totals.assignments()),
                totals.overdue(),
                totals.minutes(),
                reportRepository.courses(organization.getId(), teamId)
        );
    }

    @Override
    public void requireReport(Actor actor, String slug, Integer teamId) {
        managed(actor, slug, teamId);
    }

    @Override
    public void writeTraining(Writer out, Actor actor, String slug, Integer teamId) {
        Organization organization = managed(actor, slug, teamId);
        CsvWriter csv = new CsvWriter(out).row((Object[]) COLUMNS);
        reportRepository.forEachMemberCourse(organization.getId(), teamId, rs -> {
            Object[] cells = new Object[COLUMNS.length];
            for (int i = 0; i < cells.length; i++) {
                cells[i] = rs.getObject(i + 1);
            }
            csv.row(cells);
        });
        // The admin audit log covers staff routes only, so the download leaves its trail here
        log.info("Organization training exported organizationId={} teamId={} userId={}", organization.getId(), teamId, actor.userId());
    }

    private Organization managed(Actor actor, String slug, Integer teamId) {
        Organization organization = access.requireOrganization(slug);
        access.requireManager(organization, actor);
        if (teamId != null && !teamRepository.exists(organization.getId(), teamId)) {
            throw ResourceNotFoundException.of("Team", teamId);
        }
        return organization;
    }

    private static BigDecimal percent(long part, long whole) {
        return whole == 0 ? BigDecimal.ZERO.setScale(1)
                : BigDecimal.valueOf(100 * part).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }
}
