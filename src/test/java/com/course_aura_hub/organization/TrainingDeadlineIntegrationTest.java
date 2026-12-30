package com.course_aura_hub.organization;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.course_aura_hub.organization.service.TrainingDeadlineService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TrainingDeadlineIntegrationTest extends LearnerIntegrationTestSupport {

    @Autowired
    private TrainingDeadlineService trainingDeadlineService;

    private TestUser owner;
    private TestUser member;
    private String org;

    @BeforeEach
    void createOrganizationWithOneMember() throws Exception {
        TestUser admin = registerAdmin();
        owner = registerUser();
        member = registerUser();
        String body = mockMvc.perform(asJson(admin, post("/api/v1/admin/organizations"),
                        Map.of("name", "Acme " + System.nanoTime(), "ownerEmail", owner.email())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        org = "/api/v1/me/organizations/" + JsonPath.read(body, "$.data.slug");
        mockMvc.perform(asJson(admin, put(org.replace("/me/", "/admin/") + "/seats"),
                        Map.of("courseSlug", PAID_COURSE, "total", 5)))
                .andExpect(status().isOk());
        join(member);
    }

    @Test
    void assigningWithADeadline_showsItToTheManagerAndTheMember() throws Exception {
        assign(member, Instant.now().plus(Duration.ofDays(10)));

        mockMvc.perform(as(member, get("/api/v1/me/training")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].courseSlug").value(PAID_COURSE))
                .andExpect(jsonPath("$.data[0].overdue").value(false))
                .andExpect(jsonPath("$.data[0].completedLessons").value(0));
        mockMvc.perform(as(owner, get(org + "/progress")))
                .andExpect(jsonPath("$.data[?(@.userId == '" + userId(member) + "')].courses[0].dueAt").isNotEmpty());
        mockMvc.perform(as(owner, get(org + "/overdue")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        // Enrolling sends its own notice too; only the organization's mentions the deadline
        assertThat(messages(member, "ENROLLED")).filteredOn(message -> message.contains("Finish it by")).hasSize(1);
    }

    @Test
    void aDeadlineMustBeInTheFuture() throws Exception {
        mockMvc.perform(asJson(owner, post(assignments()),
                        Map.of("userId", userId(member), "dueAt", Instant.now().minusSeconds(60).toString())))
                .andExpect(status().isBadRequest());
        assign(member, null);
        setDeadline(owner, Instant.now().minusSeconds(60), 400);
    }

    @Test
    void remindersGoOutOnceBeforeAndOnceAfterTheDeadline() throws Exception {
        assign(member, Instant.now().plus(Duration.ofDays(10)));
        trainingDeadlineService.remindDue();
        assertThat(titles(member)).isEmpty();

        moveInDatabase(Duration.ofDays(2));
        trainingDeadlineService.remindDue();
        trainingDeadlineService.remindDue();
        assertThat(titles(member)).containsExactly("Training due soon");

        moveInDatabase(Duration.ofDays(-1));
        trainingDeadlineService.remindDue();
        trainingDeadlineService.remindDue();
        assertThat(titles(member)).containsExactly("Training due soon", "Training overdue");

        mockMvc.perform(as(owner, get(org + "/overdue")))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].email").value(member.email()))
                .andExpect(jsonPath("$.data[0].courseSlug").value(PAID_COURSE));
        mockMvc.perform(as(member, get("/api/v1/me/training")))
                .andExpect(jsonPath("$.data[0].overdue").value(true));

        // A new deadline takes them off the report and starts the reminders over
        setDeadline(owner, Instant.now().plus(Duration.ofDays(20)), 200);
        mockMvc.perform(as(owner, get(org + "/overdue"))).andExpect(jsonPath("$.data.length()").value(0));
        moveInDatabase(Duration.ofDays(-1));
        trainingDeadlineService.remindDue();
        assertThat(titles(member)).containsExactly("Training due soon", "Training overdue", "Training deadline", "Training overdue");
    }

    @Test
    void aDeadlineSetInsideTheReminderWindow_isAnnouncedOnce() throws Exception {
        assign(member, null);
        setDeadline(owner, Instant.now().plus(Duration.ofDays(1)), 200);
        trainingDeadlineService.remindDue();
        assertThat(titles(member)).containsExactly("Training deadline");
    }

    @Test
    void peopleWhoFinishedOrLeft_areNeitherRemindedNorReported() throws Exception {
        TestUser leaver = registerUser();
        join(leaver);
        assign(member, Instant.now().plus(Duration.ofDays(10)));
        assign(leaver, Instant.now().plus(Duration.ofDays(10)));
        moveInDatabase(Duration.ofDays(-1));
        jdbcTemplate.update("""
                update student_courses set completed = true
                where student_id = (select id from students where user_id = ?)
                """, userId(member));
        mockMvc.perform(as(owner, delete(org + "/members/" + userId(leaver)))).andExpect(status().isOk());

        trainingDeadlineService.remindDue();

        assertThat(titles(member)).isEmpty();
        assertThat(titles(leaver)).isEmpty();
        mockMvc.perform(as(owner, get(org + "/overdue"))).andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(as(member, get("/api/v1/me/training"))).andExpect(jsonPath("$.data.length()").value(0));
        setDeadline(owner, Instant.now().plus(Duration.ofDays(5)), 400);
    }

    @Test
    void deadlinesCanBeRemoved_andOnlyManagersChangeThem() throws Exception {
        setDeadline(owner, Instant.now().plus(Duration.ofDays(5)), 400);
        assign(member, Instant.now().plus(Duration.ofDays(10)));

        setDeadline(member, Instant.now().plus(Duration.ofDays(30)), 403);
        setDeadline(registerUser(), Instant.now().plus(Duration.ofDays(30)), 404);
        mockMvc.perform(as(member, get(org + "/overdue"))).andExpect(status().isForbidden());

        setDeadline(owner, null, 200);
        mockMvc.perform(as(member, get("/api/v1/me/training"))).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void managersSeeTotals_andDownloadOneRowPerMemberAndCourse() throws Exception {
        TestUser finisher = registerUser();
        TestUser leaver = registerUser();
        join(finisher);
        join(leaver);
        assign(member, Instant.now().plus(Duration.ofDays(10)));
        moveInDatabase(Duration.ofDays(-1));
        assign(finisher, null);
        assign(leaver, null);
        jdbcTemplate.update("""
                update student_courses set completed = true
                where student_id = (select id from students where user_id = ?)
                """, userId(finisher));
        mockMvc.perform(as(owner, delete(org + "/members/" + userId(leaver)))).andExpect(status().isOk());

        mockMvc.perform(as(owner, get(org + "/analytics")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.members").value(3))
                .andExpect(jsonPath("$.data.learners").value(2))
                .andExpect(jsonPath("$.data.activeLearners").value(0))
                .andExpect(jsonPath("$.data.assignments").value(2))
                .andExpect(jsonPath("$.data.completed").value(1))
                .andExpect(jsonPath("$.data.completionRate").value(50.0))
                .andExpect(jsonPath("$.data.overdue").value(1))
                .andExpect(jsonPath("$.data.courses.length()").value(1))
                .andExpect(jsonPath("$.data.courses[0].courseSlug").value(PAID_COURSE))
                // The leaver's seat stays used but they aren't reported on
                .andExpect(jsonPath("$.data.courses[0].seatsUsed").value(3))
                .andExpect(jsonPath("$.data.courses[0].assigned").value(2));

        var response = mockMvc.perform(as(owner, get(org + "/exports/training.csv")))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getContentType()).startsWith("text/csv");
        List<String> lines = response.getContentAsString(StandardCharsets.UTF_8).lines().toList();
        assertThat(lines).hasSize(3);
        assertThat(lines.getFirst()).contains("member_name,member_email,role");
        assertThat(lines).anyMatch(line -> line.contains(member.email()) && line.contains(",overdue,"));
        assertThat(lines).anyMatch(line -> line.contains(finisher.email()) && line.contains(",completed,"));

        mockMvc.perform(as(member, get(org + "/analytics"))).andExpect(status().isForbidden());
        mockMvc.perform(as(member, get(org + "/exports/training.csv"))).andExpect(status().isForbidden());
        mockMvc.perform(as(registerUser(), get(org + "/exports/training.csv"))).andExpect(status().isNotFound());
    }

    @Test
    void anOrganizationWithNothingAssigned_hasEmptyTotals() throws Exception {
        mockMvc.perform(as(owner, get(org + "/analytics")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assignments").value(0))
                .andExpect(jsonPath("$.data.completionRate").value(0.0))
                .andExpect(jsonPath("$.data.courses[0].assigned").value(0))
                .andExpect(jsonPath("$.data.courses[0].started").value(0))
                .andExpect(jsonPath("$.data.courses[0].averageProgress").value(0.0));
    }

    private void join(TestUser user) throws Exception {
        String body = mockMvc.perform(asJson(owner, post(org + "/invites"), Map.of("email", user.email(), "role", "member")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String link = JsonPath.read(body, "$.data.inviteUrl");
        mockMvc.perform(asJson(user, post("/api/v1/me/organization-invites/accept"),
                        Map.of("token", link.substring(link.indexOf("token=") + "token=".length()))))
                .andExpect(status().isOk());
    }

    private void assign(TestUser user, Instant dueAt) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("userId", userId(user));
        body.put("dueAt", dueAt == null ? null : dueAt.toString());
        mockMvc.perform(asJson(owner, post(assignments()), body)).andExpect(status().isOk());
    }

    private void setDeadline(TestUser actor, Instant dueAt, int expectedStatus) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("dueAt", dueAt == null ? null : dueAt.toString());
        mockMvc.perform(asJson(actor, put(assignments() + "/" + userId(member) + "/deadline"), body))
                .andExpect(status().is(expectedStatus));
    }

    /** Time can't be moved in the test, so the deadlines of this organization are. */
    private void moveInDatabase(Duration fromNow) {
        jdbcTemplate.update("""
                update organization_seat_assignments set due_at = now() + make_interval(secs => ?)
                where seat_id in (select s.id from organization_seats s join organizations o on o.id = s.organization_id
                                  where o.slug = ?)
                """, (double) fromNow.toSeconds(), org.substring(org.lastIndexOf('/') + 1));
    }

    private List<String> titles(TestUser user) {
        return jdbcTemplate.queryForList(
                "select title from notifications where user_id = ? and type = 'COURSE_REMINDER' order by id", String.class, userId(user));
    }

    private List<String> messages(TestUser user, String type) {
        return jdbcTemplate.queryForList(
                "select message from notifications where user_id = ? and type = ? order by id", String.class, userId(user), type);
    }

    private String assignments() {
        return org + "/seats/" + PAID_COURSE + "/assignments";
    }

    private UUID userId(TestUser user) {
        return userRepository.findByEmail(user.email()).orElseThrow().getId();
    }
}
