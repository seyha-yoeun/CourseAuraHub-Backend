package com.course_aura_hub.export.service;

import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.service.CourseAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.Writer;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Streams rows straight from the database to the response, one row at a time, so a large export never sits in
 * memory. Date filters are whole UTC days, both ends inclusive.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExportServiceImpl implements ExportService {

    private static final int FETCH_SIZE = 500;
    // A submitted assignment still waiting for its grade
    private static final String PENDING = "pending";
    private static final Set<String> ORDER_STATUSES = Set.of("PENDING", "PAID", "FAILED", "CANCELLED", "REFUNDED", "EXPIRED");
    private static final Timestamp EARLIEST = Timestamp.valueOf("1970-01-01 00:00:00");
    private static final Timestamp LATEST = Timestamp.valueOf("9999-12-31 00:00:00");

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccess courseAccess;

    @Override
    public void validateOrderStatus(String status) {
        if (StringUtils.hasText(status) && !ORDER_STATUSES.contains(status.trim().toUpperCase(Locale.ROOT))) {
            throw new BusinessRuleException("Unknown order status: " + status);
        }
    }

    @Override
    public void requireCourseManager(Actor actor, String slug) {
        managed(actor, slug);
    }

    @Override
    public void orders(Writer out, LocalDate from, LocalDate to, String status) {
        validateOrderStatus(status);
        String filter = StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null;
        CsvWriter csv = new CsvWriter(out).row("order_number", "created_at", "paid_at", "refunded_at", "status", "provider",
                "course_slug", "course_title", "learner_name", "learner_email", "list_amount", "discount_amount", "amount",
                "currency", "coupon_code");
        stream("""
                select o.order_number, o.created_at, o.paid_at, o.refunded_at, o.status, o.provider, c.slug, c.title,
                       s.name, s.email, o.list_amount, o.discount_amount, o.amount, o.currency, cp.code
                from orders o
                join courses c on c.id = o.course_id
                join students s on s.id = o.student_id
                left join coupons cp on cp.id = o.coupon_id
                where o.created_at >= ? and o.created_at < ? and (cast(? as text) is null or o.status = ?)
                order by o.created_at, o.id
                """, csv, 15, start(from), end(to), filter, filter);
    }

    @Override
    public void enrollments(Writer out, LocalDate from, LocalDate to) {
        CsvWriter csv = new CsvWriter(out).row("enrollment_id", "enrolled_at", "course_slug", "course_title", "learner_name",
                "learner_email", "amount");
        stream("""
                select e.id, e.enrolled_at, c.slug, c.title, s.name, s.email, e.amount
                from enrollments e
                join courses c on c.id = e.course_id
                join students s on s.id = e.student_id
                where e.enrolled_at >= ? and e.enrolled_at <= ?
                order by e.enrolled_at, e.id
                """, csv, 7, from == null ? LocalDate.of(1970, 1, 1) : from, to == null ? LocalDate.of(9999, 12, 31) : to);
    }

    @Override
    public void learners(Writer out) {
        CsvWriter csv = new CsvWriter(out).row("student_id", "name", "email", "country", "status", "joined_at", "last_active",
                "total_spent", "courses", "completed_courses", "has_account");
        stream("""
                select s.id, s.name, s.email, s.country, s.status, s.joined_at, s.last_active, s.total_spent,
                       (select count(*) from student_courses sc where sc.student_id = s.id),
                       (select count(*) from student_courses sc where sc.student_id = s.id and sc.completed),
                       s.user_id is not null
                from students s
                order by s.id
                """, csv, 11);
    }

    @Override
    public void memberCardLedger(Writer out, LocalDate from, LocalDate to) {
        CsvWriter csv = new CsvWriter(out).row("created_at", "card_number", "holder_name", "type", "amount", "balance_after",
                "reference", "note");
        stream("""
                select t.created_at, c.card_number, c.holder_name, t.type, t.amount, t.balance_after, t.reference, t.note
                from member_card_transactions t
                join member_cards c on c.id = t.card_id
                where t.created_at >= ? and t.created_at < ?
                order by t.created_at, t.id
                """, csv, 8, start(from), end(to));
    }

    @Override
    public void auditLog(Writer out, LocalDate from, LocalDate to) {
        CsvWriter csv = new CsvWriter(out).row("created_at", "actor_email", "actor_role", "action", "http_method", "path",
                "resource", "resource_id", "status", "outcome", "request_id", "ip_address");
        stream("""
                select created_at, actor_email, actor_role, action, http_method, path_pattern, resource, resource_id,
                       status, outcome, request_id, ip_address
                from admin_audit_events
                where created_at >= ? and created_at < ?
                order by created_at, id
                """, csv, 12, start(from), end(to));
    }

    @Override
    public void payouts(Writer out, LocalDate from, LocalDate to) {
        CsvWriter csv = new CsvWriter(out).row("payout_id", "created_at", "status", "instructor_name", "instructor_email",
                "amount", "currency", "method", "earnings", "reviewed_at", "paid_at", "payment_reference");
        stream("""
                select p.id, p.created_at, p.status, trim(u.first_name || ' ' || u.last_name), u.email, p.amount,
                       p.currency, p.method, (select count(*) from instructor_earnings e where e.payout_id = p.id),
                       p.reviewed_at, p.paid_at, p.payment_reference
                from payout_requests p
                join users u on u.id = p.instructor_id
                where p.created_at >= ? and p.created_at < ?
                order by p.created_at, p.id
                """, csv, 12, start(from), end(to));
    }

    @Override
    public void courseLearners(Writer out, Actor actor, String slug) {
        Course course = managed(actor, slug);
        CsvWriter csv = new CsvWriter(out).row("learner_name", "enrolled_at", "completed_lessons", "total_lessons",
                "progress_percent", "completed", "certificate_number");
        stream("""
                select s.name, e.enrolled_at,
                       (select count(*) from lesson_progress lp join lessons l on l.id = lp.lesson_id
                        join course_sections cs on cs.id = l.section_id
                        where lp.student_id = s.id and cs.course_id = sc.course_id) as done,
                       t.total,
                       case when t.total = 0 then 0 else round(100.0 * (select count(*) from lesson_progress lp
                            join lessons l on l.id = lp.lesson_id join course_sections cs on cs.id = l.section_id
                            where lp.student_id = s.id and cs.course_id = sc.course_id) / t.total) end,
                       sc.completed,
                       cc.certificate_number
                from student_courses sc
                join students s on s.id = sc.student_id
                left join enrollments e on e.student_id = sc.student_id and e.course_id = sc.course_id
                left join course_certificates cc on cc.student_id = sc.student_id and cc.course_id = sc.course_id
                cross join (select count(*) as total from lessons l join course_sections cs on cs.id = l.section_id
                            where cs.course_id = ?) t
                where sc.course_id = ?
                order by s.name, s.id
                """, csv, 7, course.getId(), course.getId());
    }

    @Override
    public void courseGrades(Writer out, Actor actor, String slug) {
        Course course = managed(actor, slug);
        CsvWriter csv = new CsvWriter(out).row("learner_name", "lesson", "status", "score", "pass_score", "submitted_at",
                "graded_at");
        stream("""
                select s.name, l.title, sub.status, sub.score, a.pass_score, sub.submitted_at, sub.graded_at
                from assignment_submissions sub
                join assignments a on a.id = sub.assignment_id
                join lessons l on l.id = a.lesson_id
                join course_sections cs on cs.id = l.section_id
                join students s on s.id = sub.student_id
                where cs.course_id = ?
                order by l.title, s.name, sub.id
                """, csv, 7, course.getId());
    }

    @Override
    public void courseGradebook(Writer out, Actor actor, String slug) {
        Course course = managed(actor, slug);
        Integer courseId = course.getId();
        List<GradedItem> items = gradedItems(courseId);
        Map<Integer, Map<String, String>> scores = scoresByLearner(courseId);

        List<Object> header = new ArrayList<>(List.of("learner_name", "enrolled_at", "progress_percent",
                "completed_lessons", "total_lessons", "completed", "completed_at", "certificate_number"));
        Set<String> labels = new HashSet<>();
        for (GradedItem item : items) {
            header.add(uniqueLabel(item.label(), labels));
        }
        header.add("average_score");
        CsvWriter csv = new CsvWriter(out).row(header.toArray());

        forEachRow("""
                with total as (
                    select count(*) as n from lessons l join course_sections cs on cs.id = l.section_id
                    where cs.course_id = ?
                ),
                done as (
                    select lp.student_id, count(*) as n
                    from lesson_progress lp
                    join lessons l on l.id = lp.lesson_id
                    join course_sections cs on cs.id = l.section_id
                    where cs.course_id = ?
                    group by lp.student_id
                )
                select s.id, s.name, e.enrolled_at,
                       case when t.n = 0 then 0 else round(100.0 * coalesce(d.n, 0) / t.n) end,
                       coalesce(d.n, 0), t.n, sc.completed,
                       case when sc.completed then cc.issued_at end,
                       cc.certificate_number
                from student_courses sc
                join students s on s.id = sc.student_id
                left join enrollments e on e.student_id = sc.student_id and e.course_id = sc.course_id
                left join course_certificates cc on cc.student_id = sc.student_id and cc.course_id = sc.course_id
                left join done d on d.student_id = sc.student_id
                cross join total t
                where sc.course_id = ?
                order by s.name, s.id
                """, rs -> {
            Map<String, String> mine = scores.getOrDefault(rs.getInt(1), Map.of());
            List<Object> cells = new ArrayList<>(header.size());
            for (int column = 2; column <= 9; column++) {
                cells.add(rs.getObject(column));
            }
            long total = 0;
            int scored = 0;
            for (GradedItem item : items) {
                String value = mine.get(item.key());
                cells.add(value);
                if (value != null && !PENDING.equals(value)) {
                    total += Integer.parseInt(value);
                    scored++;
                }
            }
            // The mean of the items this learner has a score for; pending and untried items don't count
            cells.add(scored == 0 ? null : Math.round((double) total / scored));
            csv.row(cells.toArray());
        }, courseId, courseId, courseId);
    }

    /**
     * One gradebook column: a quiz with questions, an assignment, or a lesson's coding exercise. A lesson with both a
     * quiz and an assignment gets a column for each.
     */
    private record GradedItem(int lessonId, String kind, String title) {

        String key() {
            return kind + ":" + lessonId;
        }

        String label() {
            return switch (kind) {
                case "quiz" -> "Quiz: " + title + " (best %)";
                case "assignment" -> "Assignment: " + title + " (score)";
                default -> "Code: " + title + " (best % of tests)";
            };
        }
    }

    private List<GradedItem> gradedItems(Integer courseId) {
        return jdbcTemplate.query("""
                select l.id, g.kind, l.title
                from lessons l
                join course_sections cs on cs.id = l.section_id
                join lateral (
                    select 'quiz' as kind, 1 as rank
                    where l.type = 'QUIZ' and exists (select 1 from quiz_questions q where q.lesson_id = l.id)
                    union all
                    select 'assignment', 2 where exists (select 1 from assignments a where a.lesson_id = l.id)
                    union all
                    select 'code', 3
                    where l.type = 'CODE' and exists (select 1 from code_exercises x where x.lesson_id = l.id)
                ) g on true
                where cs.course_id = ?
                order by cs.position, l.position, l.id, g.rank
                """, (rs, row) -> new GradedItem(rs.getInt(1), rs.getString(2), rs.getString(3)), courseId);
    }

    /**
     * Each learner's result per graded item: the best quiz score, the assignment's grade ({@value #PENDING} while it
     * waits for one) and the best share of a coding exercise's tests passed, all out of 100.
     */
    private Map<Integer, Map<String, String>> scoresByLearner(Integer courseId) {
        Map<Integer, Map<String, String>> scores = new HashMap<>();
        forEachRow("""
                select qa.student_id, 'quiz:' || qa.lesson_id, max(qa.score_percent)::text
                from quiz_attempts qa
                join lessons l on l.id = qa.lesson_id
                join course_sections cs on cs.id = l.section_id
                where cs.course_id = ?
                group by qa.student_id, qa.lesson_id
                union all
                select sub.student_id, 'assignment:' || a.lesson_id,
                       case when sub.status = 'GRADED' and sub.score is not null then sub.score::text else 'pending' end
                from assignment_submissions sub
                join assignments a on a.id = sub.assignment_id
                join lessons l on l.id = a.lesson_id
                join course_sections cs on cs.id = l.section_id
                where cs.course_id = ?
                union all
                select c.student_id, 'code:' || c.lesson_id,
                       max(round(100.0 * c.passed_tests / nullif(c.total_tests, 0)))::int::text
                from code_submissions c
                join lessons l on l.id = c.lesson_id
                join course_sections cs on cs.id = l.section_id
                where cs.course_id = ?
                group by c.student_id, c.lesson_id
                """, rs -> {
            String value = rs.getString(3);
            if (value != null) {
                scores.computeIfAbsent(rs.getInt(1), id -> new HashMap<>()).put(rs.getString(2), value);
            }
        }, courseId, courseId, courseId);
        return scores;
    }

    /** Two lessons may share a title; their columns become "Title", "Title #2" and so on. */
    private static String uniqueLabel(String label, Set<String> used) {
        String unique = label;
        for (int copy = 2; !used.add(unique); copy++) {
            unique = label + " #" + copy;
        }
        return unique;
    }

    private Course managed(Actor actor, String slug) {
        Course course = courseAccess.requireCourse(slug);
        courseAccess.requireManager(course, actor);
        return course;
    }

    private void stream(String sql, CsvWriter csv, int columns, Object... args) {
        forEachRow(sql, rs -> {
            Object[] cells = new Object[columns];
            for (int i = 0; i < columns; i++) {
                cells[i] = rs.getObject(i + 1);
            }
            csv.row(cells);
        }, args);
    }

    /** Runs the query in batches of {@link #FETCH_SIZE} rows, so a big export never sits in memory whole. */
    private void forEachRow(String sql, RowCallbackHandler handler, Object... args) {
        jdbcTemplate.query(connection -> {
            var statement = connection.prepareStatement(sql);
            statement.setFetchSize(FETCH_SIZE);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, handler);
    }

    private static Timestamp start(LocalDate from) {
        return from == null ? EARLIEST : Timestamp.from(from.atStartOfDay().toInstant(ZoneOffset.UTC));
    }

    private static Timestamp end(LocalDate to) {
        return to == null ? LATEST : Timestamp.from(to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
    }
}
