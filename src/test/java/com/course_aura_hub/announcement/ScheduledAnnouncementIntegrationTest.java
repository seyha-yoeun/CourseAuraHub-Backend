package com.course_aura_hub.announcement;

import com.course_aura_hub.announcement.service.AnnouncementService;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Drafts and scheduled announcements. The publish job may also run during a test, so tests move a scheduled one
 * into the past only right before sending it themselves.
 */
class ScheduledAnnouncementIntegrationTest extends LearnerIntegrationTestSupport {

    @Autowired
    private AnnouncementService announcementService;

    @Test
    void draft_reachesNobodyUntilPublished() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin, "published");
        TestUser learner = registerUser();
        enroll(learner, slug);

        Map<String, Object> draft = message("Exam tips");
        draft.put("draft", true);
        long id = create(admin, slug, draft, "draft");

        assertThat(announcementNotifications(learner)).isZero();
        mockMvc.perform(as(learner, get(learnerFeed(slug))))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mockMvc.perform(as(admin, get(manage(slug))))
                .andExpect(jsonPath("$.data.content[0].status").value("draft"));

        mockMvc.perform(asJson(admin, patch(manage(slug) + "/" + id), Map.of("title", "Exam tips, revised")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Exam tips, revised"));
        mockMvc.perform(as(admin, post(manage(slug) + "/" + id + "/publish")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("sent"))
                .andExpect(jsonPath("$.data.sentAt").isNotEmpty());

        assertThat(announcementNotifications(learner)).isEqualTo(1);
        mockMvc.perform(as(learner, get(learnerFeed(slug))))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].title").value("Exam tips, revised"));

        // Sent is final
        mockMvc.perform(asJson(admin, patch(manage(slug) + "/" + id), Map.of("title", "Again")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(admin, post(manage(slug) + "/" + id + "/publish")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void scheduled_goesOutWhenItsTimeComes() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin, "published");
        TestUser learner = registerUser();
        enroll(learner, slug);

        long id = create(admin, slug, scheduled("Week 2 starts", Duration.ofHours(3)), "scheduled");
        announcementService.sendDue(50);
        assertThat(announcementNotifications(learner)).isZero();

        dueNow(id);
        announcementService.sendDue(50);

        assertThat(announcementNotifications(learner)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "select status from course_announcements where id = ?", String.class, id)).isEqualTo("SENT");
        mockMvc.perform(as(learner, get(learnerFeed(slug))))
                .andExpect(jsonPath("$.data.content[0].id").value(id));
    }

    @Test
    void scheduledForACourseUnpublishedMeanwhile_goesBackToDraft() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin, "published");
        TestUser learner = registerUser();
        enroll(learner, slug);
        long id = create(admin, slug, scheduled("Bonus lesson", Duration.ofHours(1)), "scheduled");

        jdbcTemplate.update("update courses set status = 'DRAFT' where slug = ?", slug);
        dueNow(id);
        announcementService.sendDue(50);

        assertThat(announcementNotifications(learner)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select status from course_announcements where id = ?", String.class, id)).isEqualTo("DRAFT");
    }

    @Test
    void scheduleRules() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin, "published");

        mockMvc.perform(asJson(admin, post(manage(slug)), scheduled("Past", Duration.ofMinutes(-5))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asJson(admin, post(manage(slug)), scheduled("Too far", Duration.ofDays(91))))
                .andExpect(status().isBadRequest());

        // A draft course can keep drafts, but can't schedule
        String draftCourse = createCourse(admin, "draft");
        mockMvc.perform(asJson(admin, post(manage(draftCourse)), scheduled("Soon", Duration.ofHours(1))))
                .andExpect(status().isBadRequest());
        Map<String, Object> draft = message("Later");
        draft.put("draft", true);
        long id = create(admin, draftCourse, draft, "draft");
        // Scheduling a draft needs a future publish time
        mockMvc.perform(asJson(admin, patch(manage(draftCourse) + "/" + id), Map.of("draft", false)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void scheduledAnnouncements_countTowardTheDailyLimit() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin, "published");
        for (int i = 0; i < AnnouncementService.DAILY_LIMIT; i++) {
            create(admin, slug, scheduled("Planned " + i, Duration.ofHours(2 + i)), "scheduled");
        }

        mockMvc.perform(asJson(admin, post(manage(slug)), message("Right now")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asJson(admin, post(manage(slug)), scheduled("Two days on", Duration.ofDays(3))))
                .andExpect(status().isCreated());
    }

    private long create(TestUser admin, String slug, Map<String, Object> body, String expectedStatus) throws Exception {
        String response = mockMvc.perform(asJson(admin, post(manage(slug)), body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.data.id")).longValue();
    }

    private void dueNow(long id) {
        jdbcTemplate.update("update course_announcements set publish_at = now() - interval '1 minute' where id = ?", id);
    }

    private int announcementNotifications(TestUser user) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from notifications where user_id = ? and type = 'ANNOUNCEMENT'", Integer.class,
                userId(user.email()));
        return count == null ? 0 : count;
    }

    private static Map<String, Object> message(String title) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("body", "See you in class.");
        return body;
    }

    private static Map<String, Object> scheduled(String title, Duration fromNow) {
        Map<String, Object> body = message(title);
        body.put("publishAt", Instant.now().plus(fromNow));
        return body;
    }

    private static String manage(String slug) {
        return "/api/v1/instructor/courses/" + slug + "/announcements";
    }

    private static String learnerFeed(String slug) {
        return "/api/v1/me/courses/" + slug + "/announcements";
    }

    private String createCourse(TestUser admin, String status) throws Exception {
        String body = mockMvc.perform(asJson(admin, post("/api/v1/courses"),
                        Map.of("title", "Scheduled " + System.nanoTime(), "status", status)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.slug");
    }
}
