package com.course_aura_hub.organization;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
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

class OrganizationTeamIntegrationTest extends LearnerIntegrationTestSupport {

    private TestUser owner;
    private TestUser first;
    private TestUser second;
    private String org;

    @BeforeEach
    void createOrganizationWithTwoMembersAndTwoSeats() throws Exception {
        TestUser admin = registerAdmin();
        owner = registerUser();
        first = registerUser();
        second = registerUser();
        org = createOrganization(admin);
        mockMvc.perform(asJson(admin, put(org.replace("/me/", "/admin/") + "/seats"),
                        Map.of("courseSlug", PAID_COURSE, "total", 2)))
                .andExpect(status().isOk());
        join(first);
        join(second);
    }

    @Test
    void managersCreateChangeAndDeleteTeams() throws Exception {
        int team = createTeam("Sales", first);
        mockMvc.perform(asJson(owner, post(org + "/teams"), body("sales")))
                .andExpect(status().isConflict());
        mockMvc.perform(asJson(owner, post(org + "/teams"), body("Outsiders", registerUser())))
                .andExpect(status().isBadRequest());

        mockMvc.perform(asJson(owner, put(org + "/teams/" + team), body("Field sales", second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberIds.length()").value(1))
                .andExpect(jsonPath("$.data.memberIds[0]").value(userId(second).toString()));
        mockMvc.perform(as(owner, get(org + "/teams")))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Field sales"));

        // Leaving the organization leaves its teams
        mockMvc.perform(as(owner, delete(org + "/members/" + userId(second)))).andExpect(status().isOk());
        mockMvc.perform(as(owner, get(org + "/teams"))).andExpect(jsonPath("$.data[0].memberIds.length()").value(0));

        mockMvc.perform(as(owner, delete(org + "/teams/" + team))).andExpect(status().isOk());
        mockMvc.perform(as(owner, get(org + "/teams"))).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void assigningToATeam_givesSeatsToThoseWithoutTheCourse() throws Exception {
        int team = createTeam("Everyone", first, second);
        mockMvc.perform(asJson(owner, post(org + "/seats/" + PAID_COURSE + "/assignments"), Map.of("userId", userId(first))))
                .andExpect(status().isOk());

        mockMvc.perform(asJson(owner, post(assign(team)), Map.of("dueAt", Instant.now().plus(Duration.ofDays(20)).toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assigned").value(1))
                .andExpect(jsonPath("$.data.alreadyEnrolled").value(1))
                .andExpect(jsonPath("$.data.seat.used").value(2));
        mockMvc.perform(as(second, get("/api/v1/me/training")))
                .andExpect(jsonPath("$.data[0].courseSlug").value(PAID_COURSE));
        // The one who had the course keeps it as it was, without a deadline
        mockMvc.perform(as(first, get("/api/v1/me/training"))).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void aTeamThatDoesNotFit_getsNoSeats() throws Exception {
        TestUser third = registerUser();
        join(third);
        int team = createTeam("Everyone", first, second, third);

        mockMvc.perform(asJson(owner, post(assign(team)), Map.of())).andExpect(status().isBadRequest());
        mockMvc.perform(as(owner, get(org))).andExpect(jsonPath("$.data.seats[0].used").value(0));
        mockMvc.perform(as(first, get("/api/v1/me/courses"))).andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(asJson(owner, post(assign(createTeam("Nobody"))), Map.of())).andExpect(status().isBadRequest());
    }

    @Test
    void reportsCanBeLimitedToATeam() throws Exception {
        int team = createTeam("Sales", first);
        mockMvc.perform(asJson(owner, post(assign(createTeam("All", first, second))), Map.of())).andExpect(status().isOk());

        mockMvc.perform(as(owner, get(org + "/analytics")))
                .andExpect(jsonPath("$.data.members").value(3))
                .andExpect(jsonPath("$.data.assignments").value(2));
        mockMvc.perform(as(owner, get(org + "/analytics").param("teamId", String.valueOf(team))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.members").value(1))
                .andExpect(jsonPath("$.data.assignments").value(1))
                .andExpect(jsonPath("$.data.courses[0].assigned").value(1));
        String csv = mockMvc.perform(as(owner, get(org + "/exports/training.csv").param("teamId", String.valueOf(team))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains(first.email()).contains("All; Sales").doesNotContain(second.email());
    }

    @Test
    void teamsAreForTheOrganizationsManagersOnly() throws Exception {
        int team = createTeam("Sales", first);
        mockMvc.perform(as(first, get(org + "/teams"))).andExpect(status().isForbidden());
        mockMvc.perform(asJson(first, post(assign(team)), Map.of())).andExpect(status().isForbidden());
        mockMvc.perform(as(registerUser(), get(org + "/teams"))).andExpect(status().isNotFound());

        // A team id from another organization finds nothing
        String other = createOrganization(registerAdmin());
        mockMvc.perform(asJson(owner, put(other + "/teams/" + team), body("Taken over"))).andExpect(status().isNotFound());
        mockMvc.perform(as(owner, delete(other + "/teams/" + team))).andExpect(status().isNotFound());
        mockMvc.perform(as(owner, get(other + "/analytics").param("teamId", String.valueOf(team)))).andExpect(status().isNotFound());
    }

    private String createOrganization(TestUser admin) throws Exception {
        String body = mockMvc.perform(asJson(admin, post("/api/v1/admin/organizations"),
                        Map.of("name", "Acme " + System.nanoTime(), "ownerEmail", owner.email())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String slug = JsonPath.read(body, "$.data.slug");
        return "/api/v1/me/organizations/" + slug;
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

    private int createTeam(String name, TestUser... members) throws Exception {
        String body = mockMvc.perform(asJson(owner, post(org + "/teams"), body(name, members)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    private Map<String, Object> body(String name, TestUser... members) {
        return Map.of("name", name, "memberIds", List.of(members).stream().map(this::userId).toList());
    }

    private String assign(int team) {
        return org + "/teams/" + team + "/courses/" + PAID_COURSE;
    }

    private UUID userId(TestUser user) {
        return userRepository.findByEmail(user.email()).orElseThrow().getId();
    }
}
