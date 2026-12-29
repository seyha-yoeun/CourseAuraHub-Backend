package com.course_aura_hub.organization.repository;

import com.course_aura_hub.organization.model.SeatAssignment;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SeatAssignmentRepository extends JpaRepository<SeatAssignment, SeatAssignment.Id> {

    /**
     * Assignments that still matter: an enabled account that is still in the organization, still has the course and
     * hasn't completed it. Every deadline query starts from here.
     */
    String UNFINISHED = """
            from SeatAssignment a
            join OrganizationSeat seat on seat.id = a.id.seatId
            join Organization o on o.id = seat.organizationId
            join OrganizationMember m on m.id.organizationId = o.id and m.id.userId = a.id.userId
            join User u on u.id = a.id.userId
            join seat.course c
            join Student st on st.user.id = u.id
            join StudentCourse sc on sc.student.id = st.id and sc.course.id = c.id
            where a.dueAt is not null and sc.completed = false and u.enabled = true
            """;

    String LESSON_COUNTS = """
            (select count(lp.lesson.id) from LessonProgress lp
              where lp.student.id = st.id and lp.lesson.section.course.id = c.id) as completedLessons,
            (select count(l.id) from Lesson l where l.section.course.id = c.id) as totalLessons
            """;

    String DUE_TRAINING = """
            select a.id.seatId as seatId, a.id.userId as userId, c.slug as courseSlug, c.title as courseTitle, a.dueAt as dueAt
            """;

    long countByIdSeatId(Integer seatId);

    List<SeatAssignment> findByIdSeatIdIn(Collection<Integer> seatIds);

    @Query("select u.id as userId, u.firstName as firstName, u.lastName as lastName, u.email as email, c.slug as courseSlug, "
            + "c.title as courseTitle, a.dueAt as dueAt, " + LESSON_COUNTS + UNFINISHED
            + " and o.id = :organizationId and a.dueAt < :now order by a.dueAt asc, u.id asc")
    List<OverdueRow> findOverdue(@Param("organizationId") Integer organizationId, @Param("now") Instant now);

    @Query("select o.name as organizationName, c.slug as courseSlug, c.title as courseTitle, a.dueAt as dueAt, "
            + LESSON_COUNTS + UNFINISHED + " and u.id = :userId order by a.dueAt asc, c.id asc")
    List<MyTrainingRow> findUnfinishedWithDeadline(@Param("userId") UUID userId);

    @Query(DUE_TRAINING + UNFINISHED + " and a.dueSoonNotifiedAt is null and a.dueAt > :now and a.dueAt <= :until "
            + "order by a.dueAt asc, a.id.userId asc")
    List<DueTraining> findDueSoon(@Param("now") Instant now, @Param("until") Instant until, Limit limit);

    @Query(DUE_TRAINING + UNFINISHED + " and a.overdueNotifiedAt is null and a.dueAt <= :now "
            + "order by a.dueAt asc, a.id.userId asc")
    List<DueTraining> findNewlyOverdue(@Param("now") Instant now, Limit limit);

    /** Matches the deadline that was read, so one moved in the meantime isn't marked. */
    @Modifying
    @Query("update SeatAssignment a set a.dueSoonNotifiedAt = :now where a.id.seatId = :seatId and a.id.userId = :userId "
            + "and a.dueAt = :dueAt and a.dueSoonNotifiedAt is null")
    int markDueSoonNotified(@Param("seatId") Integer seatId, @Param("userId") UUID userId,
                            @Param("dueAt") Instant dueAt, @Param("now") Instant now);

    @Modifying
    @Query("update SeatAssignment a set a.overdueNotifiedAt = :now where a.id.seatId = :seatId and a.id.userId = :userId "
            + "and a.dueAt = :dueAt and a.overdueNotifiedAt is null")
    int markOverdueNotified(@Param("seatId") Integer seatId, @Param("userId") UUID userId,
                            @Param("dueAt") Instant dueAt, @Param("now") Instant now);

    interface DueTraining {
        Integer getSeatId();

        UUID getUserId();

        String getCourseSlug();

        String getCourseTitle();

        Instant getDueAt();
    }

    interface OverdueRow {
        UUID getUserId();

        String getFirstName();

        String getLastName();

        String getEmail();

        String getCourseSlug();

        String getCourseTitle();

        Instant getDueAt();

        Long getCompletedLessons();

        Long getTotalLessons();
    }

    interface MyTrainingRow {
        String getOrganizationName();

        String getCourseSlug();

        String getCourseTitle();

        Instant getDueAt();

        Long getCompletedLessons();

        Long getTotalLessons();
    }
}
