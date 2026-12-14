package com.course_aura_hub.recommendation;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.course_aura_hub.recommendation.service.RecommendationPrecomputer;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecommendationIntegrationTest extends LearnerIntegrationTestSupport {

    @Test
    void related_ranksSharedTagsFirstAndHidesTheCourseItself() throws Exception {
        TestUser admin = registerAdmin();
        String tag = "rec-" + System.nanoTime();
        String source = createCourse(admin, "Source " + tag, "published", List.of(tag, tag + "-b"));
        String match = createCourse(admin, "Match " + tag, "published", List.of(tag, tag + "-b"));
        String draft = createCourse(admin, "Draft " + tag, "draft", List.of(tag, tag + "-b"));

        String body = mockMvc.perform(get("/api/v1/courses/" + source + "/related").param("limit", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value(match))
                .andExpect(jsonPath("$.data[0].revenue").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        List<String> slugs = JsonPath.read(body, "$.data[*].slug");
        assertThat(slugs).doesNotContain(source, draft);
        List<String> statuses = JsonPath.read(body, "$.data[*].status");
        assertThat(statuses).containsOnly("published");
    }

    @Test
    void related_clampsLimitAndHidesUnpublishedSource() throws Exception {
        mockMvc.perform(get("/api/v1/courses/" + FREE_COURSE + "/related").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        String draft = createCourse(registerAdmin(), "Hidden " + System.nanoTime(), "draft", List.of());
        mockMvc.perform(get("/api/v1/courses/" + draft + "/related"))
                .andExpect(status().isNotFound());
    }

    @Test
    void learnerRecommendations_skipEnrolledAndWishlistedCourses() throws Exception {
        TestUser learner = registerUser();
        enroll(learner, FREE_COURSE);
        mockMvc.perform(as(learner, put("/api/v1/me/wishlist/" + PAID_COURSE)))
                .andExpect(status().isOk());

        String body = mockMvc.perform(as(learner, get("/api/v1/me/recommendations")).param("limit", "20"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> slugs = JsonPath.read(body, "$.data[*].slug");
        assertThat(slugs).isNotEmpty().doesNotContain(FREE_COURSE, PAID_COURSE);
    }

    @Test
    void newLearner_getsPopularCourses_andVisitorIsRejected() throws Exception {
        mockMvc.perform(as(registerUser(), get("/api/v1/me/recommendations")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6));

        mockMvc.perform(get("/api/v1/me/recommendations"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void learnerRecommendations_waitForHardPrerequisites_thenRankTheNextStepFirst() throws Exception {
        TestUser admin = registerAdmin();
        String tag = "pre-" + System.nanoTime();
        String base = createCourse(admin, "Base " + tag, "published", List.of(tag), tag);
        String next = createCourse(admin, "Next " + tag, "published", List.of(tag), tag);
        String sibling = createCourse(admin, "Sibling " + tag, "published", List.of(tag), tag);
        requires(next, base);
        TestUser learner = registerUser();
        enroll(learner, base);

        List<String> before = recommendedSlugs(learner, 20);
        assertThat(before).contains(sibling).doesNotContain(next, base);

        complete(learner, base);
        List<String> after = recommendedSlugs(learner, 20);
        assertThat(after).startsWith(next, sibling);
    }

    @Test
    void becauseYouFinished_suggestsWhatFollowsOnFromTheFinishedCourse() throws Exception {
        TestUser admin = registerAdmin();
        String tag = "fin-" + System.nanoTime();
        String done = createCourse(admin, "Done " + tag, "published", List.of(tag), tag);
        String follow = createCourse(admin, "Follow " + tag, "published", List.of(tag), tag);
        String similar = createCourse(admin, "Similar " + tag, "published", List.of(tag), tag);
        String unrelated = createCourse(admin, "Unrelated " + tag, "published", List.of(tag + "-x"), "Other " + tag);
        requires(follow, done);
        TestUser learner = registerUser();
        enroll(learner, done);

        // Nothing finished yet
        mockMvc.perform(as(learner, get("/api/v1/me/recommendations/because-you-finished")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        complete(learner, done);
        String body = mockMvc.perform(as(learner, get("/api/v1/me/recommendations/because-you-finished")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].course.slug").value(done))
                .andExpect(jsonPath("$.data[0].course.title").value("Done " + tag))
                .andExpect(jsonPath("$.data[0].courses[0].slug").value(follow))
                .andReturn().getResponse().getContentAsString();
        List<String> slugs = JsonPath.read(body, "$.data[0].courses[*].slug");
        assertThat(slugs).contains(similar).doesNotContain(done, unrelated);

        mockMvc.perform(get("/api/v1/me/recommendations/because-you-finished"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void newLearners_getTrendingCourses() throws Exception {
        String hot = createCourse(registerAdmin(), "Trending " + System.nanoTime(), "published", List.of());
        jdbcTemplate.update("""
                insert into catalog_events (course_id, event, visitor_hash, created_at)
                select (select id from courses where slug = ?), 'VIEW', 'trend-' || g, now() - interval '1 hour'
                from generate_series(1, 400) g
                """, hot);

        // Nothing to go on: trending comes first
        assertThat(recommendedSlugs(registerUser(), 6)).startsWith(hot);

        // One course so far: trending is mixed in by the third place
        TestUser beginner = registerUser();
        enroll(beginner, FREE_COURSE);
        assertThat(recommendedSlugs(beginner, 6).indexOf(hot)).isBetween(0, 2);
    }

    @Test
    void nightlyRanking_isUsed_butTodaysChangesStillApply() throws Exception {
        TestUser admin = registerAdmin();
        String tag = "night-" + System.nanoTime();
        String saved = createCourse(admin, "Saved " + tag, "published", List.of(tag));
        String pinned = createCourse(admin, "Pinned " + tag, "published", List.of());
        String stale = createCourse(admin, "Stale " + tag, "published", List.of());
        TestUser learner = registerUser();
        // Three courses, so no trending courses are mixed in
        enroll(learner, FREE_COURSE);
        mockMvc.perform(as(learner, put("/api/v1/me/wishlist/" + PAID_COURSE))).andExpect(status().isOk());
        mockMvc.perform(as(learner, put("/api/v1/me/wishlist/" + saved))).andExpect(status().isOk());

        precomputer.precompute();
        Integer studentId = studentId(learner);
        assertThat(storedRows(studentId)).isPositive();

        // A course only the stored ranking puts first
        rank(studentId, pinned, "now()");
        assertThat(recommendedSlugs(learner, 3)).startsWith(pinned);

        // Enrolling hides it at once, without waiting for the next run
        enroll(learner, pinned);
        assertThat(recommendedSlugs(learner, 3)).doesNotContain(pinned);

        // A ranking older than two days is ignored, and the next run replaces or removes it
        rank(studentId, stale, "now() - interval '3 days'");
        assertThat(recommendedSlugs(learner, 3)).doesNotContain(stale);
        precomputer.precompute();
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from learner_recommendations
                where student_id = ? and computed_at < now() - interval '1 day'
                """, Integer.class, studentId)).isZero();
    }

    @Autowired
    private RecommendationPrecomputer precomputer;

    private List<String> recommendedSlugs(TestUser learner, int limit) throws Exception {
        String body = mockMvc.perform(as(learner, get("/api/v1/me/recommendations")).param("limit", String.valueOf(limit)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data[*].slug");
    }

    private void requires(String courseSlug, String requiredSlug) {
        jdbcTemplate.update("""
                insert into course_prerequisites (course_id, required_course_id, hard)
                select (select id from courses where slug = ?), (select id from courses where slug = ?), true
                """, courseSlug, requiredSlug);
    }

    private void complete(TestUser learner, String courseSlug) {
        jdbcTemplate.update("""
                update student_courses set completed = true
                where student_id = (select s.id from students s join users u on u.id = s.user_id where u.email = ?)
                  and course_id = (select id from courses where slug = ?)
                """, learner.email(), courseSlug);
    }

    private Integer studentId(TestUser learner) {
        return jdbcTemplate.queryForObject(
                "select s.id from students s join users u on u.id = s.user_id where u.email = ?",
                Integer.class, learner.email());
    }

    private Integer storedRows(Integer studentId) {
        return jdbcTemplate.queryForObject(
                "select count(*) from learner_recommendations where student_id = ?", Integer.class, studentId);
    }

    /** Puts the course at the top of the learner's stored ranking, as computed at {@code computedAt} (SQL). */
    private void rank(Integer studentId, String courseSlug, String computedAt) {
        jdbcTemplate.update("""
                insert into learner_recommendations (student_id, course_id, rank, computed_at)
                select ?, id, 0, %s from courses where slug = ?
                on conflict (student_id, course_id) do update set rank = 0, computed_at = excluded.computed_at
                """.formatted(computedAt), studentId, courseSlug);
    }

    private String createCourse(TestUser admin, String title, String status, List<String> tags) throws Exception {
        return createCourse(admin, title, status, tags, null);
    }

    private String createCourse(TestUser admin, String title, String status, List<String> tags, String category)
            throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("title", title, "status", status, "tags", tags, "price", 0));
        if (category != null) {
            request.put("category", category);
        }
        String body = mockMvc.perform(asJson(admin, post("/api/v1/courses"), request))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.slug");
    }
}
