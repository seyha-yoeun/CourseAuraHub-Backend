package com.course_aura_hub.lessonrating.repository;

import com.course_aura_hub.lessonrating.model.LessonRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LessonRatingRepository extends JpaRepository<LessonRating, LessonRating.Key> {

    /** Counts per rated lesson of a course, in curriculum order; the service ranks them. */
    @Query(nativeQuery = true, value = """
            select l.id as lessonId, l.title as title, s.title as sectionTitle,
                   count(*) filter (where r.helpful) as helpful,
                   count(*) filter (where not r.helpful) as notHelpful
            from lesson_ratings r
            join lessons l on l.id = r.lesson_id
            join course_sections s on s.id = l.section_id
            where s.course_id = :courseId
            group by l.id, l.title, s.title, s.position, l.position
            order by s.position, l.position, l.id
            """)
    List<LessonTotals> findTotalsByCourseId(@Param("courseId") Integer courseId);

    /** How often each reason was given per lesson of a course. */
    @Query(nativeQuery = true, value = """
            select r.lesson_id as lessonId, r.reason as reason, count(*) as count
            from lesson_ratings r
            join lessons l on l.id = r.lesson_id
            join course_sections s on s.id = l.section_id
            where s.course_id = :courseId and r.reason is not null
            group by r.lesson_id, r.reason
            """)
    List<ReasonCount> findReasonCountsByCourseId(@Param("courseId") Integer courseId);

    /** The newest comments left with a thumbs down, a few per lesson, without who wrote them. */
    @Query(nativeQuery = true, value = """
            select lessonId, comment from (
                select r.lesson_id as lessonId, r.comment as comment,
                       row_number() over (partition by r.lesson_id order by r.updated_at desc) as rn
                from lesson_ratings r
                join lessons l on l.id = r.lesson_id
                join course_sections s on s.id = l.section_id
                where s.course_id = :courseId and not r.helpful and r.comment is not null
            ) recent
            where rn <= :perLesson
            order by lessonId
            """)
    List<RecentComment> findRecentCommentsByCourseId(@Param("courseId") Integer courseId, @Param("perLesson") int perLesson);

    interface LessonTotals {
        Integer getLessonId();

        String getTitle();

        String getSectionTitle();

        long getHelpful();

        long getNotHelpful();
    }

    interface ReasonCount {
        Integer getLessonId();

        String getReason();

        long getCount();
    }

    interface RecentComment {
        Integer getLessonId();

        String getComment();
    }
}
