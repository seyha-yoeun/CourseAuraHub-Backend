package com.course_aura_hub.lessonrating;

import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LessonRatingIntegrationTest extends LearnerIntegrationTestSupport {

    private static final String SUMMARY = "/api/v1/instructor/courses/" + FREE_COURSE + "/lesson-ratings";

    @AfterEach
    void clearRatings() {
        jdbcTemplate.update("delete from lesson_ratings");
    }

    @Test
    void enrolledLearner_ratesChangesAndTakesBackARating() throws Exception {
        TestUser learner = registerUser();
        int lesson = lesson(learner, 0);

        mockMvc.perform(asJson(learner, put(rating(lesson)), Map.of("helpful", true)))
                .andExpect(status().isForbidden());

        enroll(learner, FREE_COURSE);
        mockMvc.perform(as(learner, get(rating(lesson))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());
        mockMvc.perform(asJson(learner, put(rating(lesson)), Map.of("helpful", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.helpful").value(true));

        // Changing it replaces it
        mockMvc.perform(asJson(learner, put(rating(lesson)), down("too_fast", "  Slow down the setup part.  ")))
                .andExpect(status().isOk());
        mockMvc.perform(as(learner, get(rating(lesson))))
                .andExpect(jsonPath("$.data.helpful").value(false))
                .andExpect(jsonPath("$.data.reason").value("too_fast"))
                .andExpect(jsonPath("$.data.comment").value("Slow down the setup part."));
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lesson_ratings where lesson_id = ?", Integer.class, lesson)).isEqualTo(1);

        mockMvc.perform(as(learner, delete(rating(lesson)))).andExpect(status().isOk());
        mockMvc.perform(as(learner, get(rating(lesson))))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void invalidRatings_areRejected() throws Exception {
        TestUser learner = registerUser();
        enroll(learner, FREE_COURSE);
        int lesson = lesson(learner, 0);

        Map<String, Object> upWithReason = new HashMap<>(Map.of("helpful", true, "reason", "unclear"));
        mockMvc.perform(asJson(learner, put(rating(lesson)), upWithReason)).andExpect(status().isBadRequest());
        mockMvc.perform(asJson(learner, put(rating(lesson)), down("boring", null))).andExpect(status().isBadRequest());
        mockMvc.perform(asJson(learner, put(rating(lesson)), Map.of())).andExpect(status().isBadRequest());
        mockMvc.perform(asJson(learner, put(rating(lesson)), down("other", "x".repeat(501))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asJson(learner, put(rating(999_999)), Map.of("helpful", true)))
                .andExpect(status().isNotFound());
    }

    @Test
    void summary_putsTheLeastHelpfulLessonFirst_withoutNamingAnyone() throws Exception {
        TestUser first = enrolled();
        TestUser second = enrolled();
        TestUser third = enrolled();
        int weak = lesson(first, 1);
        int strong = lesson(first, 2);

        mockMvc.perform(asJson(first, put(rating(weak)), down("unclear", "Needs an example."))).andExpect(status().isOk());
        mockMvc.perform(asJson(second, put(rating(weak)), down("unclear", null))).andExpect(status().isOk());
        mockMvc.perform(asJson(third, put(rating(weak)), Map.of("helpful", true))).andExpect(status().isOk());
        mockMvc.perform(asJson(first, put(rating(strong)), Map.of("helpful", true))).andExpect(status().isOk());

        String body = mockMvc.perform(as(registerAdmin(), get(SUMMARY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].lessonId").value(weak))
                .andExpect(jsonPath("$.data[0].helpful").value(1))
                .andExpect(jsonPath("$.data[0].notHelpful").value(2))
                .andExpect(jsonPath("$.data[0].helpfulPercent").value(33))
                .andExpect(jsonPath("$.data[0].needsAttention").value(true))
                .andExpect(jsonPath("$.data[0].reasons.unclear").value(2))
                .andExpect(jsonPath("$.data[0].recentComments[0]").value("Needs an example."))
                .andExpect(jsonPath("$.data[1].lessonId").value(strong))
                .andExpect(jsonPath("$.data[1].needsAttention").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(first.email()).doesNotContain("Jane");

        mockMvc.perform(as(first, get(SUMMARY))).andExpect(status().isForbidden());
        mockMvc.perform(as(otherInstructor(), get(SUMMARY))).andExpect(status().isForbidden());
    }

    private TestUser enrolled() throws Exception {
        TestUser learner = registerUser();
        enroll(learner, FREE_COURSE);
        return learner;
    }

    private TestUser otherInstructor() throws Exception {
        TestUser user = registerUser();
        userRepository.findByEmail(user.email()).ifPresent(entity -> {
            entity.setRole(Role.ROLE_INSTRUCTOR);
            userRepository.save(entity);
        });
        return user;
    }

    private int lesson(TestUser user, int index) throws Exception {
        String body = mockMvc.perform(as(user, get("/api/v1/courses/" + FREE_COURSE + "/curriculum")))
                .andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(body, "$.data.sections[*].lessons[*].id");
        return ids.get(index);
    }

    private static String rating(int lessonId) {
        return "/api/v1/me/lessons/" + lessonId + "/rating";
    }

    private static Map<String, Object> down(String reason, String comment) {
        Map<String, Object> body = new HashMap<>();
        body.put("helpful", false);
        body.put("reason", reason);
        body.put("comment", comment);
        return body;
    }
}
