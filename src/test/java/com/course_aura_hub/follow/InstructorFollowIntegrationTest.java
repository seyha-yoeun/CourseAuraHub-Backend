package com.course_aura_hub.follow;

import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InstructorFollowIntegrationTest extends LearnerIntegrationTestSupport {

    @Test
    void followingIsIdempotent_andCountsShowPublicly() throws Exception {
        TestUser instructor = registerInstructor();
        String handle = handle(instructor);
        TestUser fan = registerUser();

        mockMvc.perform(get(followers(handle)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.following").value(false))
                .andExpect(jsonPath("$.data.followers").value(0));

        mockMvc.perform(as(fan, put(following(handle)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.following").value(true))
                .andExpect(jsonPath("$.data.followers").value(1));
        mockMvc.perform(as(fan, put(following(handle)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followers").value(1));

        mockMvc.perform(as(fan, get(followers(handle))))
                .andExpect(jsonPath("$.data.following").value(true));
        mockMvc.perform(get(followers(handle)))
                .andExpect(jsonPath("$.data.following").value(false))
                .andExpect(jsonPath("$.data.followers").value(1));
        mockMvc.perform(as(fan, get("/api/v1/me/following")))
                .andExpect(jsonPath("$.data[0].handle").value(handle))
                .andExpect(jsonPath("$.data[0].name").value("Jane Learner"));

        mockMvc.perform(as(fan, delete(following(handle)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.following").value(false))
                .andExpect(jsonPath("$.data.followers").value(0));
        mockMvc.perform(as(fan, delete(following(handle)))).andExpect(status().isOk());
    }

    @Test
    void followRules() throws Exception {
        TestUser instructor = registerInstructor();
        String handle = handle(instructor);

        // With a CSRF token, so the 401 comes from sign-in rather than the CSRF filter
        mockMvc.perform(put(following(handle)).with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(as(instructor, put(following(handle)))).andExpect(status().isBadRequest());
        mockMvc.perform(as(registerUser(), put(following("nobody-" + System.nanoTime())))).andExpect(status().isNotFound());
    }

    @Test
    void followersHearAboutNewCourses_andLiveClassesUnlessAlreadyEnrolled() throws Exception {
        TestUser instructor = registerInstructor();
        String handle = handle(instructor);
        TestUser fan = registerUser();
        TestUser enrolledFan = registerUser();
        TestUser stranger = registerUser();
        mockMvc.perform(as(fan, put(following(handle)))).andExpect(status().isOk());
        mockMvc.perform(as(enrolledFan, put(following(handle)))).andExpect(status().isOk());

        String slug = publishedCourse(instructor);
        String title = jdbcTemplate.queryForObject("select title from courses where slug = ?", String.class, slug);

        List<Map<String, Object>> told = updates(fan);
        assertThat(told).singleElement().satisfies(update -> assertThat(update)
                .containsEntry("title", "New course from Jane Learner")
                .containsEntry("message", "Jane Learner published " + title + ".")
                .containsEntry("link", "/courses/" + slug));
        assertThat(updates(enrolledFan)).hasSize(1);
        assertThat(updates(stranger)).isEmpty();

        enroll(enrolledFan, slug);
        mockMvc.perform(asJson(instructor, post("/api/v1/instructor/courses/" + slug + "/live-sessions"), Map.of(
                        "title", "Office hours",
                        "startsAt", Instant.now().plus(Duration.ofDays(2)).toString(),
                        "durationMinutes", 60,
                        "meetingUrl", "https://meet.example.com/follow")))
                .andExpect(status().isCreated());

        assertThat(updates(fan)).hasSize(2).last().satisfies(update -> assertThat(update)
                .containsEntry("title", "Live class from Jane Learner")
                .containsEntry("link", "/courses/" + slug));
        assertThat((String) updates(fan).getLast().get("message")).startsWith("Jane Learner scheduled Office hours on ");
        // Enrolled learners already get the live session notice, so no second one
        assertThat(updates(enrolledFan)).hasSize(1);
        assertThat(updates(stranger)).isEmpty();
    }

    private TestUser registerInstructor() throws Exception {
        TestUser user = registerUser();
        userRepository.findByEmail(user.email()).ifPresent(entity -> {
            entity.setRole(Role.ROLE_INSTRUCTOR);
            userRepository.save(entity);
        });
        return user;
    }

    private String handle(TestUser instructor) throws Exception {
        String handle = "follow-" + System.nanoTime();
        mockMvc.perform(asJson(instructor, put("/api/v1/instructor/profile"), Map.of("handle", handle)))
                .andExpect(status().isOk());
        return handle;
    }

    private String publishedCourse(TestUser instructor) throws Exception {
        String course = mockMvc.perform(asJson(instructor, post("/api/v1/instructor/courses"),
                        Map.of("title", "Followed " + System.nanoTime())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String slug = JsonPath.read(course, "$.data.course.slug");
        String section = mockMvc.perform(asJson(instructor, post("/api/v1/courses/" + slug + "/sections"), Map.of("title", "One")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int sectionId = JsonPath.read(section, "$.data.id");
        mockMvc.perform(asJson(instructor, post("/api/v1/courses/" + slug + "/sections/" + sectionId + "/lessons"),
                        Map.of("title", "Intro", "type", "article", "durationMinutes", 5)))
                .andExpect(status().isCreated());
        mockMvc.perform(as(instructor, post("/api/v1/instructor/courses/" + slug + "/submit"))).andExpect(status().isOk());
        mockMvc.perform(as(registerAdmin(), post("/api/v1/admin/course-reviews/" + slug + "/approve")))
                .andExpect(status().isOk());
        return slug;
    }

    private List<Map<String, Object>> updates(TestUser user) {
        return jdbcTemplate.queryForList(
                "select title, message, link from notifications where user_id = ? and type = 'INSTRUCTOR_UPDATE' order by id",
                userId(user.email()));
    }

    private static String followers(String handle) {
        return "/api/v1/instructors/" + handle + "/followers";
    }

    private static String following(String handle) {
        return "/api/v1/me/following/" + handle;
    }
}
