package com.course_aura_hub.announcement.repository;

import com.course_aura_hub.announcement.model.AnnouncementStatus;
import com.course_aura_hub.announcement.model.CourseAnnouncement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CourseAnnouncementRepository extends JpaRepository<CourseAnnouncement, Long> {

    Page<CourseAnnouncement> findByCourseIdOrderByCreatedAtDescIdDesc(Integer courseId, Pageable pageable);

    Page<CourseAnnouncement> findByCourseIdAndStatusOrderBySentAtDescIdDesc(
            Integer courseId, AnnouncementStatus status, Pageable pageable);

    /** Sent to everyone, or to a group this learner was in. */
    @Query("""
            select a from CourseAnnouncement a
            where a.course.id = :courseId
              and a.status = com.course_aura_hub.announcement.model.AnnouncementStatus.SENT
              and (a.audience = com.course_aura_hub.announcement.model.AnnouncementAudience.ALL
                or :studentId member of a.recipientIds)
            order by a.sentAt desc, a.id desc
            """)
    Page<CourseAnnouncement> findSentToLearner(
            @Param("courseId") Integer courseId, @Param("studentId") Integer studentId, Pageable pageable);

    Optional<CourseAnnouncement> findByIdAndCourseId(Long id, Integer courseId);

    /**
     * Announcements that go out in {@code (from, to]}: sent then, or scheduled for then. Leaves out
     * {@code excludeId}, the one being rescheduled.
     */
    @Query("""
            select count(a) from CourseAnnouncement a
            where a.course.id = :courseId and a.id <> :excludeId
              and ((a.status = com.course_aura_hub.announcement.model.AnnouncementStatus.SENT
                        and a.sentAt > :from and a.sentAt <= :to)
                or (a.status = com.course_aura_hub.announcement.model.AnnouncementStatus.SCHEDULED
                        and a.publishAt > :from and a.publishAt <= :to))
            """)
    long countGoingOutBetween(
            @Param("courseId") Integer courseId,
            @Param("excludeId") Long excludeId,
            @Param("from") Instant from,
            @Param("to") Instant to
    );

    /** Scheduled announcements whose time has come, oldest first. */
    @EntityGraph(attributePaths = "course")
    @Query("""
            select a from CourseAnnouncement a
            where a.status = com.course_aura_hub.announcement.model.AnnouncementStatus.SCHEDULED
              and a.publishAt <= :now
            order by a.publishAt, a.id
            """)
    List<CourseAnnouncement> findDue(@Param("now") Instant now, Pageable page);
}
