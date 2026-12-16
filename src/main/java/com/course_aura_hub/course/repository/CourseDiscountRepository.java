package com.course_aura_hub.course.repository;

import com.course_aura_hub.course.model.CourseDiscount;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface CourseDiscountRepository extends JpaRepository<CourseDiscount, Integer> {

    @EntityGraph(attributePaths = "course")
    List<CourseDiscount> findAllByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = "course")
    List<CourseDiscount> findByCourseSlugOrderByCreatedAtDescIdDesc(String slug);

    List<CourseDiscount> findByCourseIdAndActiveTrue(Integer courseId);

    /** Switched-on sales that have started but weren't announced to the wishlist yet, oldest start first. */
    @EntityGraph(attributePaths = "course")
    @Query("""
            select d from CourseDiscount d
            where d.active = true and d.wishlistNotifiedAt is null and d.startsAt <= :now
            order by d.startsAt, d.id
            """)
    List<CourseDiscount> findUnannouncedStartedBy(@Param("now") Instant now, Pageable page);

    @Modifying
    @Query(value = "update course_discounts set wishlist_notified_at = :at where id in (:ids)", nativeQuery = true)
    int markWishlistNotified(@Param("ids") Collection<Integer> ids, @Param("at") Instant at);
}
