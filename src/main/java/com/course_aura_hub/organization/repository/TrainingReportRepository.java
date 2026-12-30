package com.course_aura_hub.organization.repository;

import com.course_aura_hub.organization.dto.OrganizationAnalytics.CourseTotals;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/** Reports on the courses an organization assigned. */
@Repository
@RequiredArgsConstructor
public class TrainingReportRepository {

    private static final int FETCH_SIZE = 500;

    /**
     * One row per current member and assigned course they still have. The same people as
     * {@link SeatAssignmentRepository#UNFINISHED}, plus those who finished. Takes the organization id.
     */
    private static final String TRAINING = """
            with training as (
                select seat.id as seat_id, u.id as user_id, trim(concat(u.first_name, ' ', u.last_name)) as name, u.email,
                       lower(m.role) as role, c.slug, c.title, a.assigned_at, a.due_at, sc.completed,
                       done.lessons as done, coalesce(done.minutes, 0) as minutes, done.last_at, course.lessons as total,
                       cc.issued_at, cc.certificate_number,
                       (not sc.completed and a.due_at is not null and a.due_at < now()) as overdue,
                       case when course.lessons = 0 then 0
                            else round(100.0 * done.lessons / course.lessons, 1) end as progress
                from organization_seat_assignments a
                join organization_seats seat on seat.id = a.seat_id
                join organization_members m on m.organization_id = seat.organization_id and m.user_id = a.user_id
                join users u on u.id = a.user_id and u.enabled
                join courses c on c.id = seat.course_id
                join students s on s.user_id = u.id
                join student_courses sc on sc.student_id = s.id and sc.course_id = c.id
                left join course_certificates cc on cc.student_id = s.id and cc.course_id = c.id
                cross join lateral (
                    select count(*) as lessons, sum(l.duration_minutes) as minutes, max(lp.completed_at) as last_at
                    from lesson_progress lp
                    join lessons l on l.id = lp.lesson_id
                    join course_sections cs on cs.id = l.section_id
                    where lp.student_id = s.id and cs.course_id = c.id) done
                cross join lateral (
                    select count(*) as lessons from lessons l
                    join course_sections cs on cs.id = l.section_id
                    where cs.course_id = c.id) course
                where seat.organization_id = ?
            )
            """;

    private final JdbcTemplate jdbc;

    public record Totals(long learners, long activeLearners, long assignments, long completed, long overdue, long minutes) {
    }

    public Totals totals(Integer organizationId, Instant activeSince) {
        return jdbc.queryForObject(TRAINING + """
                select count(distinct user_id) as learners,
                       count(distinct user_id) filter (where last_at >= ?) as active,
                       count(*) as assignments, count(*) filter (where completed) as completed,
                       count(*) filter (where overdue) as overdue, coalesce(sum(minutes), 0) as minutes
                from training
                """, (rs, row) -> new Totals(rs.getLong("learners"), rs.getLong("active"), rs.getLong("assignments"),
                rs.getLong("completed"), rs.getLong("overdue"), rs.getLong("minutes")),
                organizationId, Timestamp.from(activeSince));
    }

    /** Every course the organization has seats for, also those nobody was given yet. */
    public List<CourseTotals> courses(Integer organizationId) {
        return jdbc.query(TRAINING + """
                select c.slug, c.title, seat.total as seats,
                       (select count(*) from organization_seat_assignments a where a.seat_id = seat.id) as used,
                       count(t.user_id) as assigned, count(*) filter (where t.done > 0) as started,
                       count(*) filter (where t.completed) as completed, coalesce(avg(t.progress), 0) as progress,
                       count(*) filter (where t.overdue) as overdue, coalesce(sum(t.minutes), 0) as minutes
                from organization_seats seat
                join courses c on c.id = seat.course_id
                left join training t on t.seat_id = seat.id
                where seat.organization_id = ?
                group by seat.id, c.id
                order by seat.id
                """, (rs, row) -> new CourseTotals(rs.getString("slug"), rs.getString("title"), rs.getInt("seats"),
                rs.getLong("used"), rs.getLong("assigned"), rs.getLong("started"), rs.getLong("completed"),
                scaled(rs.getBigDecimal("progress")), rs.getLong("overdue"), rs.getLong("minutes")),
                organizationId, organizationId);
    }

    /** Columns in the order of the CSV report. Read in batches, so a big organization never sits in memory whole. */
    public void forEachMemberCourse(Integer organizationId, RowCallbackHandler handler) {
        jdbc.query(connection -> {
            var statement = connection.prepareStatement(TRAINING + """
                    select name, email, role, slug, title, assigned_at, due_at,
                           case when completed then 'completed' when overdue then 'overdue'
                                when done > 0 then 'in_progress' else 'not_started' end as status,
                           done, total, progress, minutes, last_at, issued_at, certificate_number
                    from training
                    order by name, user_id, title, seat_id
                    """);
            statement.setFetchSize(FETCH_SIZE);
            statement.setInt(1, organizationId);
            return statement;
        }, handler);
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(1, RoundingMode.HALF_UP);
    }
}
