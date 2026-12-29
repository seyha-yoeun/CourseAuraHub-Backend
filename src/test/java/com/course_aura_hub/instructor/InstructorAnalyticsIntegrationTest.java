package com.course_aura_hub.instructor;

import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InstructorAnalyticsIntegrationTest extends LearnerIntegrationTestSupport {

    private static String analytics(String slug) {
        return "/api/v1/instructor/courses/" + slug + "/analytics";
    }

    @Test
    void funnelShowsCompletionDropOffAndWatchDepth() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin);
        int section = createSection(admin, slug);
        int intro = createLesson(admin, slug, section, "Intro", "article");
        int video = createLesson(admin, slug, section, "Deep dive", "video");

        TestUser finisher = registerUser();
        TestUser quitter = registerUser();
        enroll(finisher, slug);
        enroll(quitter, slug);
        complete(finisher, intro);
        complete(finisher, video);
        complete(quitter, intro);
        mockMvc.perform(asJson(quitter, put("/api/v1/me/lessons/" + video + "/position"), Map.of("positionSeconds", 120)))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(as(admin, get(analytics(slug))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.learners.enrolled").value(2))
                .andExpect(jsonPath("$.data.learners.completed").value(1))
                .andExpect(jsonPath("$.data.learners.completionRate").value(50.0))
                .andExpect(jsonPath("$.data.lessons[0].title").value("Intro"))
                .andExpect(jsonPath("$.data.lessons[0].completionRate").value(100.0))
                .andExpect(jsonPath("$.data.lessons[0].dropOff").value(0.0))
                .andExpect(jsonPath("$.data.lessons[0].video").doesNotExist())
                .andExpect(jsonPath("$.data.lessons[1].completionRate").value(50.0))
                .andExpect(jsonPath("$.data.lessons[1].dropOff").value(50.0))
                .andExpect(jsonPath("$.data.lessons[1].video.learnersWatching").value(1))
                .andExpect(jsonPath("$.data.lessons[1].video.averageWatchSeconds").value(120))
                .andExpect(jsonPath("$.data.reviews.count").value(0))
                .andExpect(jsonPath("$.data.reviews.distribution.5").value(0))
                .andExpect(jsonPath("$.data.assignments.pendingReview").value(0))
                .andExpect(jsonPath("$.data.monthly.length()").value(12))
                // Aggregates only: no learner identities anywhere
                .andExpect(jsonPath("$..email").doesNotExist());
    }

    @Test
    void onlyTheCoursesManagersSeeAnalytics() throws Exception {
        String slug = createCourse(registerAdmin());

        TestUser instructor = registerUser();
        userRepository.findByEmail(instructor.email()).ifPresent(entity -> {
            entity.setRole(Role.ROLE_INSTRUCTOR);
            userRepository.save(entity);
        });

        mockMvc.perform(as(instructor, get(analytics(slug)))).andExpect(status().isForbidden());
        mockMvc.perform(as(registerUser(), get(analytics(slug)))).andExpect(status().isForbidden());
        mockMvc.perform(get(analytics(slug))).andExpect(status().isUnauthorized());
    }

    @Test
    void videoDropOffShowsWhereLearnersStopped() throws Exception {
        TestUser admin = registerAdmin();
        String slug = createCourse(admin);
        int section = createSection(admin, slug);
        int video = createLesson(admin, slug, section, "Deep dive", "video");
        int article = createLesson(admin, slug, section, "Notes", "article");

        TestUser finisher = registerUser();
        enroll(finisher, slug);
        complete(finisher, video);
        // Rewatching a finished video isn't a stop
        stopAt(finisher, video, 20);
        for (int seconds : new int[]{65, 70, 299}) {
            TestUser quitter = registerUser();
            enroll(quitter, slug);
            stopAt(quitter, video, seconds);
        }
        jdbcTemplate.update("update lesson_watch_positions set updated_at = now() - interval '10 days' where lesson_id = ?", video);
        TestUser recent = registerUser();
        enroll(recent, slug);
        stopAt(recent, video, 100);

        // Five minutes make twenty stretches of 15 seconds
        mockMvc.perform(as(admin, get(dropOff(slug, video))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lengthSeconds").value(300))
                .andExpect(jsonPath("$.data.finished").value(1))
                .andExpect(jsonPath("$.data.stopped").value(3))
                .andExpect(jsonPath("$.data.stillWatching").value(1))
                .andExpect(jsonPath("$.data.segments.length()").value(20))
                .andExpect(jsonPath("$.data.segments[1].stopped").value(0))
                .andExpect(jsonPath("$.data.segments[1].remainingRate").value(100.0))
                .andExpect(jsonPath("$.data.segments[4].startSeconds").value(60))
                .andExpect(jsonPath("$.data.segments[4].stopped").value(2))
                .andExpect(jsonPath("$.data.segments[4].remainingRate").value(50.0))
                .andExpect(jsonPath("$.data.segments[19].endSeconds").value(300))
                .andExpect(jsonPath("$.data.segments[19].stopped").value(1))
                .andExpect(jsonPath("$.data.segments[19].remainingRate").value(25.0))
                .andExpect(jsonPath("$..email").doesNotExist());

        mockMvc.perform(as(admin, get(dropOff(slug, article)))).andExpect(status().isBadRequest());
        // A lesson of another course, and someone who doesn't manage this one
        mockMvc.perform(as(admin, get(dropOff(createCourse(admin), video)))).andExpect(status().isNotFound());
        mockMvc.perform(as(finisher, get(dropOff(slug, video)))).andExpect(status().isForbidden());
    }

    private static String dropOff(String slug, int lessonId) {
        return "/api/v1/instructor/courses/" + slug + "/lessons/" + lessonId + "/drop-off";
    }

    private void stopAt(TestUser learner, int lessonId, int seconds) throws Exception {
        mockMvc.perform(asJson(learner, put("/api/v1/me/lessons/" + lessonId + "/position"), Map.of("positionSeconds", seconds)))
                .andExpect(status().is2xxSuccessful());
    }

    private void complete(TestUser learner, int lessonId) throws Exception {
        mockMvc.perform(as(learner, put("/api/v1/me/lessons/" + lessonId + "/completion")))
                .andExpect(status().isOk());
    }

    private String createCourse(TestUser admin) throws Exception {
        String body = mockMvc.perform(asJson(admin, post("/api/v1/courses"),
                        Map.of("title", "Analytics " + System.nanoTime(), "status", "published")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.slug");
    }

    private int createSection(TestUser admin, String slug) throws Exception {
        String body = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections"), Map.of("title", "Basics")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private int createLesson(TestUser admin, String slug, int section, String title, String type) throws Exception {
        String body = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections/" + section + "/lessons"),
                        Map.of("title", title, "type", type, "durationMinutes", 5)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }
}
