package com.course_aura_hub.recommendation.repository;

import com.course_aura_hub.course.model.Course;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

/**
 * Ranks published courses for recommendations. Scores are computed in SQL so only ids travel back:
 * 3 points per shared tag, 2 for a shared category and up to 5 for learners who took both courses.
 * Ties fall back to rating and popularity, so a course with no signal still gets popular suggestions.
 *
 * <p>A learner's own queries use {@link #SEEDS} and {@link #OPEN_TO_LEARNER}: the courses they are enrolled in or have
 * saved are never suggested back, and neither is a course whose hard prerequisites they haven't completed. A visitor,
 * or a learner with no student row, passes student id -1, which matches no one.</p>
 */
@org.springframework.stereotype.Repository
public interface RecommendationRepository extends Repository<Course, Integer> {

    /** The learner's enrolled and wishlisted courses. */
    String SEEDS = """
            seeds as (
                select course_id from student_courses where student_id = :studentId
                union
                select course_id from wishlist_items where student_id = :studentId
            )
            """;

    /**
     * Course {@code c} is published, not one of the learner's seeds, and its hard prerequisites are all completed.
     * It starts with a space because text blocks drop the trailing space of the {@code where} it follows.
     */
    String OPEN_TO_LEARNER = " " + """
            c.status = 'PUBLISHED'
            and c.id not in (select course_id from seeds)
            and not exists (
                select 1 from course_prerequisites p
                where p.course_id = c.id and p.hard
                  and not exists (select 1 from student_courses d
                                  where d.student_id = :studentId and d.course_id = p.required_course_id and d.completed)
            )
            """;

    @Query(value = """
            with seed_tags as (
                select distinct lower(tag) as tag from course_tags where course_id = :courseId
            ),
            co as (
                select b.course_id, count(*) as learners
                from student_courses a
                join student_courses b on b.student_id = a.student_id and b.course_id <> a.course_id
                where a.course_id = :courseId
                group by b.course_id
            )
            select c.id
            from courses c
            left join co on co.course_id = c.id
            where c.status = 'PUBLISHED' and c.id <> :courseId
            order by (
                3 * (select count(distinct lower(t.tag)) from course_tags t
                     where t.course_id = c.id and lower(t.tag) in (select tag from seed_tags))
                + case when lower(c.category) = lower(:category) then 2 else 0 end
                + least(coalesce(co.learners, 0), 5)
            ) desc, c.rating desc, c.total_students desc, c.id
            limit :limit
            """, nativeQuery = true)
    List<Integer> findRelatedCourseIds(
            @Param("courseId") Integer courseId,
            @Param("category") String category,
            @Param("limit") int limit
    );

    /**
     * Seeds are the learner's enrolled and wishlisted courses. A course that builds on one they finished (it lists
     * that course as a prerequisite) gets 4 more points. A learner with no seeds gets the most popular courses.
     */
    @Query(value = "with " + SEEDS + """
            ,
            seed_tags as (
                select distinct lower(t.tag) as tag from course_tags t join seeds s on s.course_id = t.course_id
            ),
            seed_categories as (
                select distinct lower(c.category) as category from courses c join seeds s on s.course_id = c.id
            ),
            finished as (
                select course_id from student_courses where student_id = :studentId and completed
            ),
            co as (
                select b.course_id, count(distinct b.student_id) as learners
                from student_courses a
                join student_courses b on b.student_id = a.student_id
                where a.course_id in (select course_id from seeds) and a.student_id <> :studentId
                group by b.course_id
            )
            select c.id
            from courses c
            left join co on co.course_id = c.id
            where """ + OPEN_TO_LEARNER + """
            order by (
                3 * (select count(distinct lower(t.tag)) from course_tags t
                     where t.course_id = c.id and lower(t.tag) in (select tag from seed_tags))
                + case when lower(c.category) in (select category from seed_categories) then 2 else 0 end
                + least(coalesce(co.learners, 0), 5)
                + case when exists (select 1 from course_prerequisites p
                                    where p.course_id = c.id and p.required_course_id in (select course_id from finished))
                       then 4 else 0 end
            ) desc, c.rating desc, c.total_students desc, c.id
            limit :limit
            """, nativeQuery = true)
    List<Integer> findCourseIdsForStudent(@Param("studentId") Integer studentId, @Param("limit") int limit);

    /** How many courses the learner is enrolled in or has saved, counting each course once. */
    @Query(value = "with " + SEEDS + " select count(*) from seeds", nativeQuery = true)
    long countSeeds(@Param("studentId") Integer studentId);

    /**
     * Courses with the most activity since {@code since}: 2 points per learner who completed a lesson in it and 1 per
     * catalog visitor who looked at it. Courses with no activity are left out.
     */
    @Query(value = "with " + SEEDS + """
            ,
            active as (
                select s.course_id, count(distinct lp.student_id) as learners
                from lesson_progress lp
                join lessons l on l.id = lp.lesson_id
                join course_sections s on s.id = l.section_id
                where lp.completed_at >= :since
                group by s.course_id
            ),
            visits as (
                select course_id, count(distinct visitor_hash) as visitors
                from catalog_events
                where created_at >= :since
                group by course_id
            ),
            scored as (
                select c.id, c.rating, c.total_students,
                       2 * coalesce(a.learners, 0) + coalesce(v.visitors, 0) as score
                from courses c
                left join active a on a.course_id = c.id
                left join visits v on v.course_id = c.id
                where """ + OPEN_TO_LEARNER + """
            )
            select id from scored
            where score > 0
            order by score desc, rating desc, total_students desc, id
            limit :limit
            """, nativeQuery = true)
    List<Integer> findTrendingCourseIds(
            @Param("studentId") Integer studentId,
            @Param("since") Instant since,
            @Param("limit") int limit
    );

    /** The learner's finished, published courses, most recently finished (by certificate) first. */
    @Query(value = """
            select sc.course_id
            from student_courses sc
            join courses c on c.id = sc.course_id
            left join course_certificates cc on cc.student_id = sc.student_id and cc.course_id = sc.course_id
            where sc.student_id = :studentId and sc.completed and c.status = 'PUBLISHED'
            order by cc.issued_at desc nulls last, sc.course_id desc
            limit :limit
            """, nativeQuery = true)
    List<Integer> findFinishedCourseIds(@Param("studentId") Integer studentId, @Param("limit") int limit);

    /**
     * Courses that follow on from one the learner finished: the related-course score, plus 6 points when the course
     * lists the finished one as a prerequisite. Only courses with some connection are returned, never filler.
     */
    @Query(value = "with " + SEEDS + """
            ,
            seed_tags as (
                select distinct lower(tag) as tag from course_tags where course_id = :courseId
            ),
            co as (
                select b.course_id, count(*) as learners
                from student_courses a
                join student_courses b on b.student_id = a.student_id and b.course_id <> a.course_id
                where a.course_id = :courseId and a.student_id <> :studentId
                group by b.course_id
            ),
            scored as (
                select c.id, c.rating, c.total_students,
                       3 * (select count(distinct lower(t.tag)) from course_tags t
                            where t.course_id = c.id and lower(t.tag) in (select tag from seed_tags))
                       + case when lower(c.category) = lower(:category) then 2 else 0 end
                       + least(coalesce(co.learners, 0), 5)
                       + case when exists (select 1 from course_prerequisites p
                                           where p.course_id = c.id and p.required_course_id = :courseId)
                              then 6 else 0 end as score
                from courses c
                left join co on co.course_id = c.id
                where """ + OPEN_TO_LEARNER + """
            )
            select id from scored
            where score > 0
            order by score desc, rating desc, total_students desc, id
            limit :limit
            """, nativeQuery = true)
    List<Integer> findCourseIdsFollowingOn(
            @Param("studentId") Integer studentId,
            @Param("courseId") Integer courseId,
            @Param("category") String category,
            @Param("limit") int limit
    );

    /** The learner's ranking from the nightly run, if computed since {@code since}, with today's filters applied. */
    @Query(value = "with " + SEEDS + """
            select c.id
            from learner_recommendations r
            join courses c on c.id = r.course_id
            where r.student_id = :studentId and r.computed_at >= :since
              and """ + OPEN_TO_LEARNER + """
            order by r.rank
            limit :limit
            """, nativeQuery = true)
    List<Integer> findPrecomputedCourseIds(
            @Param("studentId") Integer studentId,
            @Param("since") Instant since,
            @Param("limit") int limit
    );

    /** Learners with any enrolled or saved course, by id after {@code afterId}: the nightly run's batches. */
    @Query(value = """
            select student_id from (
                select student_id from student_courses
                union
                select student_id from wishlist_items
            ) learners
            where student_id > :afterId
            order by student_id
            limit :limit
            """, nativeQuery = true)
    List<Integer> findStudentIdsWithSeeds(@Param("afterId") int afterId, @Param("limit") int limit);
}
