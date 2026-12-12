package com.course_aura_hub.quiz;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Ungraded practice rounds: random questions, unlimited, never recorded, answers only for those who passed. */
class QuizPracticeIntegrationTest extends LearnerIntegrationTestSupport {

    private record Quiz(String slug, Integer lessonId, Map<Integer, Integer> right, Map<Integer, Integer> wrong) {
    }

    @Test
    void afterPass_isTheDefault_andOpensOnceTheQuizIsPassed() throws Exception {
        TestUser admin = registerAdmin();
        Quiz quiz = createQuiz(admin, 3, Map.of());
        TestUser learner = registerUser();
        enroll(learner, quiz.slug());

        mockMvc.perform(as(learner, get(quizPath(quiz))))
                .andExpect(jsonPath("$.data.rules.practice").value("after_pass"))
                .andExpect(jsonPath("$.data.practiceAvailable").value(false));
        mockMvc.perform(as(learner, get(quizPath(quiz) + "/practice"))).andExpect(status().isBadRequest());

        submit(learner, quiz, quiz.right()).andExpect(jsonPath("$.data.passed").value(true));
        mockMvc.perform(as(learner, get(quizPath(quiz)))).andExpect(jsonPath("$.data.practiceAvailable").value(true));

        String round = practice(learner, quiz, "");
        assertThat((Integer) JsonPath.read(round, "$.data.poolSize")).isEqualTo(3);
        assertThat((Boolean) JsonPath.read(round, "$.data.revealsAnswers")).isTrue();
        List<Integer> drawn = JsonPath.read(round, "$.data.questions[*].id");
        assertThat(drawn).hasSize(3).containsExactlyInAnyOrderElementsOf(quiz.right().keySet());

        // One right, the rest wrong: the passed learner sees the answers and explanations
        Map<Integer, Integer> answers = new LinkedHashMap<>();
        drawn.forEach(id -> answers.put(id, quiz.wrong().get(id)));
        answers.put(drawn.getFirst(), quiz.right().get(drawn.getFirst()));
        check(learner, quiz, answers)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.correctCount").value(1))
                .andExpect(jsonPath("$.data.totalCount").value(3))
                .andExpect(jsonPath("$.data.scorePercent").value(33))
                .andExpect(jsonPath("$.data.questions[0].correct").value(true))
                .andExpect(jsonPath("$.data.questions[1].correct").value(false))
                .andExpect(jsonPath("$.data.questions[1].correctOptionId").value(quiz.right().get(drawn.get(1))))
                .andExpect(jsonPath("$.data.questions[1].explanation").value("Because " + positionOf(quiz, drawn.get(1))));
    }

    @Test
    void practice_isNeverRecorded() throws Exception {
        TestUser admin = registerAdmin();
        Quiz quiz = createQuiz(admin, 2, Map.of("practice", "always", "maxAttempts", 1));
        TestUser learner = registerUser();
        enroll(learner, quiz.slug());

        for (int round = 0; round < 3; round++) {
            practice(learner, quiz, "");
            check(learner, quiz, quiz.wrong()).andExpect(status().isOk());
        }

        mockMvc.perform(as(learner, get(quizPath(quiz))))
                .andExpect(jsonPath("$.data.attempts").value(0))
                .andExpect(jsonPath("$.data.attemptsRemaining").value(1))
                .andExpect(jsonPath("$.data.passed").value(false));
        Integer attempts = jdbcTemplate.queryForObject("select count(*) from quiz_attempts where lesson_id = ?",
                Integer.class, quiz.lessonId());
        assertThat(attempts).isZero();
    }

    @Test
    void always_beforePassing_saysRightOrWrongButHidesTheAnswers() throws Exception {
        TestUser admin = registerAdmin();
        Quiz quiz = createQuiz(admin, 2, Map.of("practice", "always"));
        TestUser learner = registerUser();
        enroll(learner, quiz.slug());

        mockMvc.perform(as(learner, get(quizPath(quiz)))).andExpect(jsonPath("$.data.practiceAvailable").value(true));
        assertThat((Boolean) JsonPath.read(practice(learner, quiz, ""), "$.data.revealsAnswers")).isFalse();

        check(learner, quiz, quiz.wrong())
                .andExpect(jsonPath("$.data.correctCount").value(0))
                .andExpect(jsonPath("$.data.revealsAnswers").value(false))
                .andExpect(jsonPath("$.data.questions[0].correct").value(false))
                .andExpect(jsonPath("$.data.questions[0].correctOptionId").doesNotExist())
                .andExpect(jsonPath("$.data.questions[0].explanation").doesNotExist());
    }

    @Test
    void count_drawsThatManyAtRandom_withinThePool() throws Exception {
        TestUser admin = registerAdmin();
        Quiz quiz = createQuiz(admin, 5, Map.of("practice", "always", "questionsPerAttempt", 2));
        TestUser learner = registerUser();
        enroll(learner, quiz.slug());

        // Without a count, the quiz's questions per attempt; with one, that many, never more than the pool
        assertThat((List<?>) JsonPath.read(practice(learner, quiz, ""), "$.data.questions")).hasSize(2);
        assertThat((List<?>) JsonPath.read(practice(learner, quiz, "?count=4"), "$.data.questions")).hasSize(4);
        assertThat((List<?>) JsonPath.read(practice(learner, quiz, "?count=50"), "$.data.questions")).hasSize(5);
        List<Integer> one = JsonPath.read(practice(learner, quiz, "?count=1"), "$.data.questions[*].id");
        assertThat(one).hasSize(1).isSubsetOf(quiz.right().keySet());
    }

    @Test
    void off_unenrolled_foreignQuestions_andAGradedAttemptInProgress_areRefused() throws Exception {
        TestUser admin = registerAdmin();
        Quiz off = createQuiz(admin, 2, Map.of("practice", "off"));
        Quiz timed = createQuiz(admin, 2, Map.of("practice", "always", "timeLimitMinutes", 10));
        Quiz other = createQuiz(admin, 2, Map.of("practice", "always"));
        TestUser learner = registerUser();
        enroll(learner, off.slug());
        enroll(learner, timed.slug());
        enroll(learner, other.slug());

        mockMvc.perform(as(learner, get(quizPath(off)))).andExpect(jsonPath("$.data.practiceAvailable").value(false));
        mockMvc.perform(as(learner, get(quizPath(off) + "/practice"))).andExpect(status().isBadRequest());
        mockMvc.perform(as(registerUser(), get(quizPath(other) + "/practice"))).andExpect(status().isForbidden());
        // Questions from another quiz
        check(learner, other, timed.right()).andExpect(status().isBadRequest());

        practice(learner, timed, "");
        mockMvc.perform(as(learner, post(quizPath(timed) + "/start"))).andExpect(status().isOk());
        mockMvc.perform(as(learner, get(quizPath(timed) + "/practice"))).andExpect(status().isBadRequest());
        check(learner, timed, timed.right()).andExpect(status().isBadRequest());
    }

    @Test
    void theEditorSavesThePracticeSetting() throws Exception {
        TestUser admin = registerAdmin();
        Quiz quiz = createQuiz(admin, 2, Map.of("practice", "always"));

        mockMvc.perform(as(admin, get("/api/v1/admin/lessons/" + quiz.lessonId() + "/quiz")))
                .andExpect(jsonPath("$.data.rules.practice").value("always"));
        mockMvc.perform(asJson(admin, put("/api/v1/admin/lessons/" + quiz.lessonId() + "/quiz"),
                        quizBody(2, Map.of("practice", "sometimes"))))
                .andExpect(status().isBadRequest());
    }

    private String practice(TestUser learner, Quiz quiz, String query) throws Exception {
        return mockMvc.perform(as(learner, get(quizPath(quiz) + "/practice" + query)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private ResultActions check(TestUser learner, Quiz quiz, Map<Integer, Integer> answers) throws Exception {
        return mockMvc.perform(asJson(learner, post(quizPath(quiz) + "/practice/answers"), Map.of("answers", answers)));
    }

    private ResultActions submit(TestUser learner, Quiz quiz, Map<Integer, Integer> answers) throws Exception {
        return mockMvc.perform(asJson(learner, post(quizPath(quiz) + "/attempts"), Map.of("answers", answers)));
    }

    private static String quizPath(Quiz quiz) {
        return "/api/v1/me/lessons/" + quiz.lessonId() + "/quiz";
    }

    private Integer positionOf(Quiz quiz, Integer questionId) {
        return jdbcTemplate.queryForObject("select position from quiz_questions where id = ?", Integer.class, questionId);
    }

    @SuppressWarnings("unchecked")
    private Quiz createQuiz(TestUser admin, int questionCount, Map<String, Object> rules) throws Exception {
        String course = mockMvc.perform(asJson(admin, post("/api/v1/courses"),
                        Map.of("title", "Practice " + UUID.randomUUID(), "price", 0, "status", "published")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String slug = JsonPath.read(course, "$.data.slug");
        String section = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections"), Map.of("title", "S")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Integer sectionId = JsonPath.read(section, "$.data.id");
        String lesson = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections/" + sectionId + "/lessons"),
                        Map.of("title", "Quiz", "type", "quiz", "durationMinutes", 5)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Integer lessonId = JsonPath.read(lesson, "$.data.id");

        String saved = mockMvc.perform(asJson(admin, put("/api/v1/admin/lessons/" + lessonId + "/quiz"), quizBody(questionCount, rules)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Map<Integer, Integer> right = new HashMap<>();
        Map<Integer, Integer> wrong = new HashMap<>();
        List<Map<String, Object>> questions = JsonPath.read(saved, "$.data.questions");
        for (Map<String, Object> question : questions) {
            List<Map<String, Object>> options = (List<Map<String, Object>>) question.get("options");
            for (Map<String, Object> option : options) {
                ((Boolean) option.get("correct") ? right : wrong).put((Integer) question.get("id"), (Integer) option.get("id"));
            }
        }
        return new Quiz(slug, lessonId, right, wrong);
    }

    private static Map<String, Object> quizBody(int questionCount, Map<String, Object> rules) {
        List<Map<String, Object>> questions = new ArrayList<>();
        for (int i = 0; i < questionCount; i++) {
            questions.add(Map.of("prompt", "Question " + i, "explanation", "Because " + i, "options", List.of(
                    Map.of("text", "Right", "correct", true),
                    Map.of("text", "Wrong", "correct", false))));
        }
        Map<String, Object> body = new HashMap<>(rules);
        body.put("passPercent", 100);
        body.put("questions", questions);
        return body;
    }
}
