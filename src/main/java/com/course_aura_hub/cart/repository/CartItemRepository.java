package com.course_aura_hub.cart.repository;

import com.course_aura_hub.cart.model.CartItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface CartItemRepository extends JpaRepository<CartItem, Integer> {

    @EntityGraph(attributePaths = "course")
    List<CartItem> findByStudentIdOrderByAddedAtDescIdDesc(Integer studentId);

    boolean existsByStudentIdAndCourseId(Integer studentId, Integer courseId);

    void deleteByStudentIdAndCourseId(Integer studentId, Integer courseId);

    /**
     * One row per learner whose cart is worth a reminder: nothing added since {@code idleSince}, something added
     * since the last reminder, no reminder since {@code remindedSince}, and no checkout in progress. Only courses
     * that are on sale to them count: published, and not already theirs.
     */
    @Query(nativeQuery = true, value = """
            select ci.student_id as studentId,
                   count(*) as items,
                   (array_agg(c.title order by ci.added_at desc, ci.id desc))[1] as latestTitle
            from cart_items ci
            join students s on s.id = ci.student_id
            join users u on u.id = s.user_id
            join courses c on c.id = ci.course_id
            where u.enabled
              and c.status = 'PUBLISHED'
              and not exists (
                  select 1 from student_courses sc where sc.student_id = ci.student_id and sc.course_id = ci.course_id)
              and (s.cart_reminded_at is null or s.cart_reminded_at < :remindedSince)
              and not exists (
                  select 1 from orders o where o.student_id = ci.student_id and o.status = 'PENDING')
            group by ci.student_id
            having max(ci.added_at) < :idleSince
               and bool_or(s.cart_reminded_at is null or ci.added_at > s.cart_reminded_at)
            order by ci.student_id
            limit :limit
            """)
    List<AbandonedCart> findAbandoned(
            @Param("idleSince") Instant idleSince,
            @Param("remindedSince") Instant remindedSince,
            @Param("limit") int limit
    );

    @Modifying
    @Query(nativeQuery = true, value = "update students set cart_reminded_at = :at where id in (:studentIds)")
    int markCartReminded(@Param("studentIds") Collection<Integer> studentIds, @Param("at") Instant at);

    interface AbandonedCart {
        Integer getStudentId();

        long getItems();

        String getLatestTitle();
    }
}
