package com.course_aura_hub.announcement.repository;

import com.course_aura_hub.announcement.model.AnnouncementAudience;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/** Finds the learners in an announcement's audience. */
@Repository
@RequiredArgsConstructor
public class AnnouncementAudienceRepository {

    private static final String MEMBERS = """
            select sc.student_id from student_courses sc
            join students s on s.id = sc.student_id
            where sc.course_id = :courseId and s.user_id is not null
            """;

    /** Nothing done in the course since :since, and enrolled before then. */
    private static final String QUIET = """
             and not sc.completed
             and not exists (
                 select 1 from enrollments e
                 where e.student_id = sc.student_id and e.course_id = sc.course_id and e.enrolled_at > :sinceDate)
             and not exists (
                 select 1 from lessons l
                 join course_sections cs on cs.id = l.section_id
                 where cs.course_id = sc.course_id and (
                     exists (select 1 from lesson_progress p
                             where p.student_id = sc.student_id and p.lesson_id = l.id and p.completed_at >= :since)
                     or exists (select 1 from lesson_watch_positions w
                             where w.student_id = sc.student_id and w.lesson_id = l.id and w.updated_at >= :since)
                     or exists (select 1 from quiz_attempts q
                             where q.student_id = sc.student_id and q.lesson_id = l.id and q.submitted_at >= :since)
                     or exists (select 1 from code_submissions c
                             where c.student_id = sc.student_id and c.lesson_id = l.id and c.created_at >= :since)
                     or exists (select 1 from assignment_submissions sub
                             join assignments a on a.id = sub.assignment_id
                             where sub.student_id = sc.student_id and a.lesson_id = l.id and sub.submitted_at >= :since)))
            """;

    /** The first lesson they haven't completed, in curriculum order, is :lessonId. */
    private static final String NEXT_LESSON = """
             and :lessonId = (
                 select l.id from lessons l
                 join course_sections cs on cs.id = l.section_id
                 where cs.course_id = sc.course_id
                   and not exists (select 1 from lesson_progress p
                                   where p.student_id = sc.student_id and p.lesson_id = l.id)
                 order by cs.position, cs.id, l.position, l.id
                 limit 1)
            """;

    private static final String NOT_STARTED = """
             and not sc.completed
             and not exists (
                 select 1 from lessons l
                 join course_sections cs on cs.id = l.section_id
                 where cs.course_id = sc.course_id and (
                     exists (select 1 from lesson_progress p
                             where p.student_id = sc.student_id and p.lesson_id = l.id)
                     or exists (select 1 from lesson_watch_positions w
                             where w.student_id = sc.student_id and w.lesson_id = l.id)
                     or exists (select 1 from quiz_attempts q
                             where q.student_id = sc.student_id and q.lesson_id = l.id)
                     or exists (select 1 from code_submissions c
                             where c.student_id = sc.student_id and c.lesson_id = l.id)
                     or exists (select 1 from assignment_submissions sub
                             join assignments a on a.id = sub.assignment_id
                             where sub.student_id = sc.student_id and a.lesson_id = l.id)))
            """;

    private static final String FINISHED_NO_REVIEW = """
             and sc.completed
             and not exists (
                 select 1 from course_reviews r where r.student_id = sc.student_id and r.course_id = sc.course_id)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    /**
     * @param days     days without activity, for INACTIVE and STUCK
     * @param lessonId the lesson, for STUCK
     */
    public List<Integer> findStudentIds(
            AnnouncementAudience audience, Integer courseId, Integer days, Integer lessonId, Instant now) {
        MapSqlParameterSource params = new MapSqlParameterSource("courseId", courseId);
        if (audience.defaultDays() != null) {
            Instant since = now.minus(Duration.ofDays(days));
            params.addValue("since", Timestamp.from(since));
            params.addValue("sinceDate", LocalDate.ofInstant(since, ZoneId.systemDefault()));
        }
        String segment = switch (audience) {
            case ALL -> "";
            case INACTIVE -> QUIET;
            case NOT_STARTED -> NOT_STARTED;
            case STUCK -> {
                params.addValue("lessonId", lessonId);
                yield QUIET + NEXT_LESSON;
            }
            case FINISHED_NO_REVIEW -> FINISHED_NO_REVIEW;
        };
        return jdbc.queryForList(MEMBERS + segment, params, Integer.class);
    }
}
