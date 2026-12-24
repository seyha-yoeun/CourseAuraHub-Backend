package com.course_aura_hub.follow.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Who follows which instructor. Plain SQL: the table is two ids and a date. */
@Repository
@RequiredArgsConstructor
public class InstructorFollowRepository {

    private final NamedParameterJdbcTemplate jdbc;

    /** @return true when this is a new follow */
    public boolean follow(UUID userId, UUID instructorId) {
        return jdbc.update("""
                insert into instructor_follows (user_id, instructor_id) values (:userId, :instructorId)
                on conflict do nothing
                """, params(userId, instructorId)) > 0;
    }

    public boolean unfollow(UUID userId, UUID instructorId) {
        return jdbc.update("delete from instructor_follows where user_id = :userId and instructor_id = :instructorId",
                params(userId, instructorId)) > 0;
    }

    public boolean isFollowing(UUID userId, UUID instructorId) {
        Boolean exists = jdbc.queryForObject("""
                select exists (select 1 from instructor_follows where user_id = :userId and instructor_id = :instructorId)
                """, params(userId, instructorId), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public long countFollowers(UUID instructorId) {
        Long count = jdbc.queryForObject("select count(*) from instructor_follows where instructor_id = :instructorId",
                new MapSqlParameterSource("instructorId", instructorId), Long.class);
        return count == null ? 0 : count;
    }

    /** Followers with an enabled account, optionally leaving out those enrolled in a course. */
    public List<UUID> findFollowerIds(UUID instructorId, Integer exceptEnrolledInCourseId) {
        return jdbc.queryForList("""
                select f.user_id
                from instructor_follows f
                join users u on u.id = f.user_id
                where f.instructor_id = :instructorId
                  and u.enabled
                  and (cast(:courseId as integer) is null or not exists (
                      select 1 from student_courses sc join students s on s.id = sc.student_id
                      where s.user_id = f.user_id and sc.course_id = cast(:courseId as integer)))
                order by f.user_id
                """, new MapSqlParameterSource("instructorId", instructorId).addValue("courseId", exceptEnrolledInCourseId),
                UUID.class);
    }

    /** Instructors this user follows, newest follow first, with what a list needs to show them. */
    public List<FollowedInstructor> findFollowed(UUID userId) {
        return jdbc.query("""
                select p.handle, trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')) as name,
                       p.headline, u.image_url, f.created_at
                from instructor_follows f
                join users u on u.id = f.instructor_id
                join instructor_profiles p on p.user_id = f.instructor_id
                where f.user_id = :userId
                order by f.created_at desc
                """, new MapSqlParameterSource("userId", userId), (rs, row) -> new FollowedInstructor(
                rs.getString("handle"),
                rs.getString("name"),
                rs.getString("headline"),
                rs.getString("image_url"),
                rs.getTimestamp("created_at").toInstant()));
    }

    public record FollowedInstructor(String handle, String name, String headline, String avatarUrl, Instant followedAt) {
    }

    private static MapSqlParameterSource params(UUID userId, UUID instructorId) {
        return new MapSqlParameterSource("userId", userId).addValue("instructorId", instructorId);
    }
}
