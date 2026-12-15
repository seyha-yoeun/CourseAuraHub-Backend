package com.course_aura_hub.export;

import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GradebookExportIntegrationTest extends LearnerIntegrationTestSupport {

    @Test
    void gradebook_hasARowPerLearner_andAColumnPerGradedItemInCourseOrder() throws Exception {
        TestUser instructor = registerInstructor();
        GradedCourse course = gradedCourse(instructor, registerAdmin());

        TestUser scored = registerUser();
        enroll(scored, course.slug());
        int scoredId = studentId(scored);
        // Best quiz attempt counts, the graded assignment its score, the code exercise its best share of tests
        jdbcTemplate.update("""
                insert into quiz_attempts (student_id, lesson_id, correct_count, total_count, score_percent, passed)
                values (?, ?, 2, 5, 40, false), (?, ?, 4, 5, 80, true)
                """, scoredId, course.quizLessonId(), scoredId, course.quizLessonId());
        jdbcTemplate.update("""
                insert into assignment_submissions (assignment_id, student_id, comment, status, score, graded_at)
                values (?, ?, 'Done', 'GRADED', 70, now())
                """, course.assignmentId(), scoredId);
        jdbcTemplate.update("""
                insert into code_submissions (student_id, lesson_id, language, code, passed, passed_tests, total_tests)
                values (?, ?, 'python', 'print(1)', false, 1, 4), (?, ?, 'python', 'print(2)', false, 3, 4)
                """, scoredId, course.codeLessonId(), scoredId, course.codeLessonId());

        TestUser waiting = registerUser();
        enroll(waiting, course.slug());
        jdbcTemplate.update("""
                insert into assignment_submissions (assignment_id, student_id, comment, status)
                values (?, ?, 'Please check', 'SUBMITTED')
                """, course.assignmentId(), studentId(waiting));

        String csv = mockMvc.perform(as(instructor, get(gradebook(course.slug()))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        List<String> lines = csv.lines().toList();
        assertThat(lines).hasSize(3);
        assertThat(lines.getFirst()).contains(
                "learner_name,enrolled_at,progress_percent,completed_lessons,total_lessons,completed,completed_at,certificate_number,"
                        + "Quiz: Check (best %),Assignment: Project (score),Code: FizzBuzz (best % of tests),average_score");
        assertThat(csv).contains("Jane Learner").doesNotContain("@");

        // The last four cells of each learner's row: quiz, assignment, code and their average
        List<List<String>> tails = lines.subList(1, 3).stream().map(GradebookExportIntegrationTest::lastFour).toList();
        assertThat(tails).containsExactlyInAnyOrder(
                List.of("80", "70", "75", "75"),
                List.of("", "pending", "", ""));
    }

    @Test
    void gradebook_isForTheCourseManagersOnly() throws Exception {
        GradedCourse course = gradedCourse(registerInstructor(), registerAdmin());

        mockMvc.perform(as(registerInstructor(), get(gradebook(course.slug())))).andExpect(status().isForbidden());
        mockMvc.perform(as(registerUser(), get(gradebook(course.slug())))).andExpect(status().isForbidden());
        mockMvc.perform(as(registerAdmin(), get(gradebook(course.slug())))).andExpect(status().isOk());
    }

    private record GradedCourse(String slug, int quizLessonId, int assignmentId, int codeLessonId) {
    }

    private static String gradebook(String slug) {
        return "/api/v1/instructor/courses/" + slug + "/exports/gradebook.csv";
    }

    private static List<String> lastFour(String line) {
        List<String> cells = Arrays.asList(line.split(",", -1));
        return cells.subList(cells.size() - 4, cells.size());
    }

    /** A published course with a quiz, an assignment and a coding exercise, in that order. */
    private GradedCourse gradedCourse(TestUser instructor, TestUser admin) throws Exception {
        String body = mockMvc.perform(asJson(instructor, post("/api/v1/instructor/courses"), Map.of("title", "Gradebook " + System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String slug = JsonPath.read(body, "$.data.course.slug");
        String section = mockMvc.perform(asJson(instructor, post("/api/v1/courses/" + slug + "/sections"), Map.of("title", "One")))
                .andReturn().getResponse().getContentAsString();
        int sectionId = JsonPath.read(section, "$.data.id");
        int quiz = lesson(instructor, slug, sectionId, "Check");
        int project = lesson(instructor, slug, sectionId, "Project");
        int code = lesson(instructor, slug, sectionId, "FizzBuzz");
        mockMvc.perform(as(instructor, post("/api/v1/instructor/courses/" + slug + "/submit"))).andExpect(status().isOk());
        mockMvc.perform(as(admin, post("/api/v1/admin/course-reviews/" + slug + "/approve"))).andExpect(status().isOk());

        jdbcTemplate.update("update lessons set type = 'QUIZ' where id = ?", quiz);
        jdbcTemplate.update("insert into quiz_questions (lesson_id, position, prompt) values (?, 0, 'Two plus two?')", quiz);
        Integer assignment = jdbcTemplate.queryForObject(
                "insert into assignments (lesson_id, instructions) values (?, 'Build it') returning id", Integer.class, project);
        jdbcTemplate.update("update lessons set type = 'CODE' where id = ?", code);
        jdbcTemplate.update("insert into code_exercises (lesson_id, language) values (?, 'python')", code);
        return new GradedCourse(slug, quiz, assignment, code);
    }

    private int lesson(TestUser instructor, String slug, int sectionId, String title) throws Exception {
        String body = mockMvc.perform(asJson(instructor, post("/api/v1/courses/" + slug + "/sections/" + sectionId + "/lessons"),
                        Map.of("title", title, "type", "article", "durationMinutes", 5)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private int studentId(TestUser learner) {
        Integer id = jdbcTemplate.queryForObject(
                "select s.id from students s join users u on u.id = s.user_id where u.email = ?", Integer.class, learner.email());
        return id == null ? 0 : id;
    }

    private TestUser registerInstructor() throws Exception {
        TestUser user = registerUser();
        userRepository.findByEmail(user.email()).ifPresent(entity -> {
            entity.setRole(Role.ROLE_INSTRUCTOR);
            userRepository.save(entity);
        });
        return user;
    }
}
