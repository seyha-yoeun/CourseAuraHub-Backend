package com.course_aura_hub.common.status;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.in;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admins see the system's health at a glance; nobody else does. */
class SystemStatusIntegrationTest extends LearnerIntegrationTestSupport {

    private static final String STATUS = "/api/v1/admin/system-status";

    @Test
    void admins_seeDependenciesCircuitsOutboxAndJobs() throws Exception {
        TestUser admin = registerAdmin();

        mockMvc.perform(as(admin, get(STATUS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overall", in(java.util.List.of("ok", "degraded"))))
                .andExpect(jsonPath("$.data.checkedAt", notNullValue()))
                .andExpect(jsonPath("$.data.components[*].name", contains("database", "storage", "mail")))
                .andExpect(jsonPath("$.data.components[0].status").value("up"))
                // The outbox's mail breaker exists from startup
                .andExpect(jsonPath("$.data.circuits[*].name", hasItem("mail")))
                .andExpect(jsonPath("$.data.emailOutbox.pending", notNullValue()))
                .andExpect(jsonPath("$.data.jobs", notNullValue()));
    }

    @Test
    void learners_cannotSeeIt() throws Exception {
        TestUser learner = registerUser();

        mockMvc.perform(as(learner, get(STATUS))).andExpect(status().isForbidden());
    }
}
