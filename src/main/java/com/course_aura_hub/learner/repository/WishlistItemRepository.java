package com.course_aura_hub.learner.repository;

import com.course_aura_hub.learner.model.WishlistItem;
import com.course_aura_hub.learner.model.WishlistItemId;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WishlistItemRepository extends JpaRepository<WishlistItem, WishlistItemId> {

    @EntityGraph(attributePaths = {"course"})
    List<WishlistItem> findByStudentIdOrderByCreatedAtDesc(Integer studentId);

    Optional<WishlistItem> findByStudentIdAndCourseId(Integer studentId, Integer courseId);

    /** Learners with an account who saved this course, haven't turned price alerts off and aren't enrolled in it. */
    @Query(value = """
            select w.student_id
            from wishlist_items w
            join students s on s.id = w.student_id
            where w.course_id = :courseId
              and s.price_alerts_enabled
              and s.user_id is not null
              and not exists (
                  select 1 from student_courses sc where sc.student_id = w.student_id and sc.course_id = w.course_id)
            order by w.student_id
            """, nativeQuery = true)
    List<Integer> findPriceAlertRecipients(@Param("courseId") Integer courseId);
}
