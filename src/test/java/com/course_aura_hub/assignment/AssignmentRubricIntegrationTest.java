package com.course_aura_hub.assignment;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssignmentRubricIntegrationTest extends LearnerIntegrationTestSupport {

    private static final Map<String, Object> CODE = Map.of("title", "Code", "description", "Runs and is tidy", "maxPoints", 20);
    private static final Map<String, Object> REPORT = Map.of("title", "Report", "maxPoints", 10);

    private TestUser admin;
    private TestUser learner;
    private int lesson;

    @BeforeEach
    void enrollALearner() throws Exception {
        admin = registerAdmin();
        learner = registerUser();
        enroll(learner, FREE_COURSE);
        String curriculum = mockMvc.perform(as(learner, get("/api/v1/courses/" + FREE_COURSE + "/curriculum")))
                .andReturn().getResponse().getContentAsString();
        List<Integer> articles = JsonPath.read(curriculum, "$.data.sections[*].lessons[?(@.type != 'quiz')].id");
        lesson = articles.getFirst();
    }

    @AfterEach
    void removeTheAssignment() {
        jdbcTemplate.update("delete from assignments where lesson_id = ?", lesson);
    }

    @Test
    void pointsPerCriterion_makeTheScore_andTheLearnerSeesTheBreakdown() throws Exception {
        List<String> ids = saveRubric(CODE, REPORT);
        int submission = submitWork();

        mockMvc.perform(as(admin, get("/api/v1/instructor/submissions?size=50")))
                .andExpect(jsonPath("$.data.items[?(@.submission.id == %d)].rubric[0].title".formatted(submission)).value("Code"));

        // 20 of 30 points is 66.7%, rounded to 67. A score sent along is ignored.
        grade(submission, Map.of("score", 5, "feedback", "Nice", "rubricScores", List.of(
                Map.of("criterionId", ids.get(1), "points", 5),
                Map.of("criterionId", ids.get(0), "points", 15, "comment", "  Name things better  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submission.score").value(67))
                .andExpect(jsonPath("$.data.submission.passed").value(true));

        mockMvc.perform(as(learner, get(mine())))
                .andExpect(jsonPath("$.data.rubric.length()").value(2))
                .andExpect(jsonPath("$.data.submission.score").value(67))
                .andExpect(jsonPath("$.data.submission.rubricScores[0].title").value("Code"))
                .andExpect(jsonPath("$.data.submission.rubricScores[0].points").value(15))
                .andExpect(jsonPath("$.data.submission.rubricScores[0].maxPoints").value(20))
                .andExpect(jsonPath("$.data.submission.rubricScores[0].comment").value("Name things better"))
                .andExpect(jsonPath("$.data.submission.rubricScores[1].points").value(5));
    }

    @Test
    void incompleteOrInvalidPoints_areRejected() throws Exception {
        List<String> ids = saveRubric(CODE, REPORT);
        int submission = submitWork();

        grade(submission, Map.of("score", 90)).andExpect(status().isBadRequest());
        grade(submission, scores(ids.get(0), 10)).andExpect(status().isBadRequest());
        grade(submission, scores(ids.get(0), 21, ids.get(1), 5)).andExpect(status().isBadRequest());
        grade(submission, scores(ids.get(0), -1, ids.get(1), 5)).andExpect(status().isBadRequest());
        grade(submission, scores(ids.get(0), 10, ids.get(0), 5)).andExpect(status().isBadRequest());
        grade(submission, scores(ids.get(0), 10, "unknown", 5)).andExpect(status().isBadRequest());

        mockMvc.perform(as(learner, get(mine())))
                .andExpect(jsonPath("$.data.submission.status").value("SUBMITTED"));
    }

    @Test
    void editingTheRubric_keepsPastGrades_andRefusesOutdatedCriteria() throws Exception {
        List<String> before = saveRubric(CODE, REPORT);
        int submission = submitWork();
        grade(submission, scores(before.get(0), 5, before.get(1), 5)).andExpect(status().isOk());

        List<String> after = saveRubric(CODE, Map.of("title", "Report", "maxPoints", 40));
        assertThat(after.get(0)).isEqualTo(before.get(0));
        assertThat(after.get(1)).isNotEqualTo(before.get(1));

        mockMvc.perform(as(learner, get(mine())))
                .andExpect(jsonPath("$.data.submission.score").value(33))
                .andExpect(jsonPath("$.data.submission.rubricScores[1].maxPoints").value(10));
        grade(submission, scores(before.get(0), 5, before.get(1), 5)).andExpect(status().isBadRequest());

        // Handing in again clears the old breakdown
        submitWork();
        mockMvc.perform(as(learner, get(mine())))
                .andExpect(jsonPath("$.data.submission.rubricScores").doesNotExist());
    }

    @Test
    void leavingOutTheRubricKeepsIt_andAnEmptyOneRemovesIt() throws Exception {
        saveRubric(CODE);
        save(Map.of("instructions", "Build it again", "passScore", 60, "required", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rubric.length()").value(1));
        saveRubric();

        int submission = submitWork();
        grade(submission, Map.of("feedback", "No score")).andExpect(status().isBadRequest());
        grade(submission, Map.of("score", 80))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submission.score").value(80))
                .andExpect(jsonPath("$.data.submission.rubricScores").doesNotExist());
    }

    @Test
    void invalidRubrics_areRejected() throws Exception {
        save(withRubric(CODE, Map.of("title", " code ", "maxPoints", 5))).andExpect(status().isBadRequest());
        save(withRubric(Map.of("title", " ", "maxPoints", 5))).andExpect(status().isBadRequest());
        save(withRubric(Map.of("title", "Code", "maxPoints", 0))).andExpect(status().isBadRequest());
        save(withRubric(Map.of("title", "Code"))).andExpect(status().isBadRequest());
    }

    @SafeVarargs
    private List<String> saveRubric(Map<String, Object>... criteria) throws Exception {
        String body = save(withRubric(criteria))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rubric.length()").value(criteria.length))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.rubric[*].id");
    }

    @SafeVarargs
    private static Map<String, Object> withRubric(Map<String, Object>... criteria) {
        return Map.of("instructions", "Build it", "passScore", 60, "required", false, "rubric", List.of(criteria));
    }

    private ResultActions save(Map<String, Object> assignment) throws Exception {
        return mockMvc.perform(asJson(admin, put("/api/v1/instructor/lessons/" + lesson + "/assignment"), assignment));
    }

    private int submitWork() throws Exception {
        String body = mockMvc.perform(asJson(learner, post(mine() + "/submission"), Map.of("comment", "Done")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.submission.id");
    }

    private ResultActions grade(int submission, Map<String, Object> grade) throws Exception {
        return mockMvc.perform(asJson(admin, post("/api/v1/instructor/submissions/" + submission + "/grade"), grade));
    }

    private static Map<String, Object> scores(String criterionId, int points) {
        return Map.of("rubricScores", List.of(Map.of("criterionId", criterionId, "points", points)));
    }

    private static Map<String, Object> scores(String first, int firstPoints, String second, int secondPoints) {
        return Map.of("rubricScores", List.of(
                Map.of("criterionId", first, "points", firstPoints),
                Map.of("criterionId", second, "points", secondPoints)));
    }

    private String mine() {
        return "/api/v1/me/lessons/" + lesson + "/assignment";
    }
}
