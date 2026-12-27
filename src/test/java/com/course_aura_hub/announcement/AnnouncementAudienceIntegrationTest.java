package com.course_aura_hub.announcement;

import com.course_aura_hub.announcement.service.AnnouncementService;
import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Announcements to part of a course. The course has two article lessons, "One" and "Two". */
class AnnouncementAudienceIntegrationTest extends LearnerIntegrationTestSupport {

    @Autowired
    private AnnouncementService announcementService;

    private TestUser admin;
    private String slug;
    private int first;
    private int second;

    @BeforeEach
    void createACourse() throws Exception {
        admin = registerAdmin();
        String course = mockMvc.perform(asJson(admin, post("/api/v1/courses"),
                        Map.of("title", "Audience " + System.nanoTime(), "status", "published")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        slug = JsonPath.read(course, "$.data.slug");
        String section = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections"), Map.of("title", "Start")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int sectionId = JsonPath.read(section, "$.data.id");
        first = addLesson(sectionId, "One");
        second = addLesson(sectionId, "Two");
    }

    @Test
    void onlyTheGroupIsNotified_andOnlyTheySeeIt() throws Exception {
        TestUser quiet = enrolled();
        enrolledDaysAgo(quiet, 20);
        TestUser fresh = enrolled();

        size("type=inactive", 1);
        size("type=inactive&days=30", 0);
        size("type=all", 2);

        mockMvc.perform(asJson(admin, post(manage()), message("We miss you", Map.of("type", "inactive"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.audience.type").value("inactive"))
                .andExpect(jsonPath("$.data.audience.days").value(14))
                .andExpect(jsonPath("$.data.recipients").value(1));

        assertThat(notifications(quiet)).isEqualTo(1);
        assertThat(notifications(fresh)).isZero();
        // They read the message, not that they were picked for being inactive
        mockMvc.perform(as(quiet, get(learnerFeed())))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].title").value("We miss you"))
                .andExpect(jsonPath("$.data.content[0].audience").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].recipients").doesNotExist());
        mockMvc.perform(as(fresh, get(learnerFeed())))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mockMvc.perform(as(admin, get(learnerFeed())))
                .andExpect(jsonPath("$.data.totalElements").value(1));

        // One to everyone also reaches those who join later
        mockMvc.perform(asJson(admin, post(manage()), message("Hello all", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.audience.type").value("all"))
                .andExpect(jsonPath("$.data.recipients").value(2));
        mockMvc.perform(as(enrolled(), get(learnerFeed())))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void recentActivity_takesALearnerOutOfTheQuietGroups() throws Exception {
        TestUser learner = enrolled();
        enrolledDaysAgo(learner, 40);
        size("type=inactive", 1);
        size("type=not_started", 1);
        size("type=stuck&lessonId=" + first, 1);
        size("type=stuck&lessonId=" + second, 0);

        complete(learner, first);
        size("type=inactive", 0);
        size("type=not_started", 0);
        size("type=stuck&lessonId=" + second, 0);

        jdbcTemplate.update("update lesson_progress set completed_at = now() - interval '10 days' where lesson_id = ?", first);
        size("type=inactive", 0);
        size("type=stuck&lessonId=" + first, 0);
        size("type=stuck&lessonId=" + second, 1);
        size("type=stuck&days=12&lessonId=" + second, 0);
    }

    @Test
    void finishedWithoutAReview() throws Exception {
        TestUser learner = enrolled();
        size("type=finished_no_review", 0);
        complete(learner, first);
        complete(learner, second);
        size("type=finished_no_review", 1);

        jdbcTemplate.update("""
                insert into course_reviews (course_id, student_id, rating)
                select c.id, s.id, 5 from courses c, students s where c.slug = ? and s.user_id = ?
                """, slug, userId(learner.email()));
        size("type=finished_no_review", 0);
    }

    @Test
    void scheduled_decidesWhoIsInTheGroupWhenItGoesOut() throws Exception {
        TestUser learner = enrolled();
        Map<String, Object> scheduled = message("Need a hand?", Map.of("type", "not_started"));
        scheduled.put("publishAt", Instant.now().plus(Duration.ofHours(2)));
        long id = create(scheduled);

        // Started meanwhile, so it no longer applies to them; someone new is in the group instead
        complete(learner, first);
        TestUser late = enrolled();
        dueNow(id);
        announcementService.sendDue(50);

        assertThat(notifications(learner)).isZero();
        assertThat(notifications(late)).isEqualTo(1);
    }

    @Test
    void aStuckGroupWhoseLessonIsDeleted_goesBackToDraft() throws Exception {
        enrolled();
        Map<String, Object> scheduled = message("Stuck?", Map.of("type", "stuck", "lessonId", second));
        scheduled.put("publishAt", Instant.now().plus(Duration.ofHours(2)));
        long id = create(scheduled);

        jdbcTemplate.update("delete from lessons where id = ?", second);
        dueNow(id);
        announcementService.sendDue(50);

        assertThat(jdbcTemplate.queryForObject(
                "select status from course_announcements where id = ?", String.class, id)).isEqualTo("DRAFT");
        mockMvc.perform(as(admin, post(manage() + "/" + id + "/publish"))).andExpect(status().isBadRequest());
        mockMvc.perform(asJson(admin, patch(manage() + "/" + id), Map.of("audience", Map.of("type", "all"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.audience.type").value("all"));
        mockMvc.perform(as(admin, post(manage() + "/" + id + "/publish"))).andExpect(status().isOk());
    }

    @Test
    void invalidAudiences_areRejected() throws Exception {
        enrolled();
        // Nobody finished yet
        rejected(Map.of("type", "finished_no_review"));
        rejected(Map.of("type", "everyone"));
        rejected(Map.of("type", "inactive", "days", 0));
        rejected(Map.of("type", "stuck"));
        mockMvc.perform(asJson(admin, post(manage()), message("Hi", Map.of("type", "stuck", "lessonId", 999_999))))
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from course_announcements a join courses c on c.id = a.course_id where c.slug = ?
                """, Integer.class, slug)).isZero();
    }

    @Test
    void onlyTheCoursesManagersSeeGroupSizes() throws Exception {
        TestUser instructor = registerUser();
        userRepository.findByEmail(instructor.email()).ifPresent(entity -> {
            entity.setRole(Role.ROLE_INSTRUCTOR);
            userRepository.save(entity);
        });
        mockMvc.perform(as(instructor, get(manage() + "/audience?type=all"))).andExpect(status().isForbidden());
        mockMvc.perform(as(enrolled(), get(manage() + "/audience?type=all"))).andExpect(status().isForbidden());
        mockMvc.perform(as(admin, get(manage() + "/audience"))).andExpect(status().isBadRequest());
    }

    private void size(String query, int expected) throws Exception {
        mockMvc.perform(as(admin, get(manage() + "/audience?" + query)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipients").value(expected));
    }

    private void rejected(Map<String, Object> audience) throws Exception {
        mockMvc.perform(asJson(admin, post(manage()), message("Hi", audience))).andExpect(status().isBadRequest());
    }

    private long create(Map<String, Object> body) throws Exception {
        String response = mockMvc.perform(asJson(admin, post(manage()), body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.data.id")).longValue();
    }

    private void dueNow(long id) {
        jdbcTemplate.update("update course_announcements set publish_at = now() - interval '1 minute' where id = ?", id);
    }

    private TestUser enrolled() throws Exception {
        TestUser learner = registerUser();
        enroll(learner, slug);
        return learner;
    }

    private void enrolledDaysAgo(TestUser learner, int days) {
        jdbcTemplate.update("""
                update enrollments set enrolled_at = current_date - ?
                where student_id = (select id from students where user_id = ?)
                """, days, userId(learner.email()));
    }

    private void complete(TestUser learner, int lessonId) throws Exception {
        mockMvc.perform(as(learner, put("/api/v1/me/lessons/" + lessonId + "/completion"))).andExpect(status().isOk());
    }

    private int addLesson(int sectionId, String title) throws Exception {
        String lesson = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections/" + sectionId + "/lessons"),
                        Map.of("title", title, "type", "article", "durationMinutes", 5)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(lesson, "$.data.id");
    }

    private int notifications(TestUser user) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from notifications where user_id = ? and type = 'ANNOUNCEMENT'", Integer.class,
                userId(user.email()));
        return count == null ? 0 : count;
    }

    private static Map<String, Object> message(String title, Map<String, Object> audience) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("body", "Pick up where you left off.");
        if (audience != null) {
            body.put("audience", audience);
        }
        return body;
    }

    private String manage() {
        return "/api/v1/instructor/courses/" + slug + "/announcements";
    }

    private String learnerFeed() {
        return "/api/v1/me/courses/" + slug + "/announcements";
    }
}
