package com.course_aura_hub.common.idempotency;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.course_aura_hub.support.FakePayments;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A money action repeated with the same Idempotency-Key runs once. Issuing access codes shows it plainly: every run
 * makes new codes, so a replay must not.
 */
@FakePayments
class IdempotencyIntegrationTest extends LearnerIntegrationTestSupport {

    private static final String ISSUE = "/api/v1/admin/access-codes";

    @Autowired
    private IdempotencyService idempotency;

    private record IssueBody(String courseSlug, int quantity, String batch) {
    }

    private record OrderBody(String courseSlug) {
    }

    @Test
    void sameKeyAndBody_runsOnce_andReplaysTheFirstResponse() throws Exception {
        TestUser admin = registerAdmin();
        IssueBody body = new IssueBody(PAID_COURSE, 1, "idem-" + System.nanoTime());
        String key = UUID.randomUUID().toString();

        MvcResult first = issue(admin, body, key).andExpect(status().isCreated()).andReturn();
        MvcResult again = issue(admin, body, key)
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyInterceptor.REPLAYED_HEADER, "true"))
                .andReturn();

        assertThat(again.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        assertThat(codesInBatch(body.batch())).isEqualTo(1);
        assertThat(first.getResponse().getHeader(IdempotencyInterceptor.REPLAYED_HEADER)).isNull();
    }

    @Test
    void withoutAKey_everyRequestRuns() throws Exception {
        TestUser admin = registerAdmin();
        IssueBody body = new IssueBody(PAID_COURSE, 1, "plain-" + System.nanoTime());

        mockMvc.perform(asJson(admin, post(ISSUE), body)).andExpect(status().isCreated());
        mockMvc.perform(asJson(admin, post(ISSUE), body)).andExpect(status().isCreated());

        assertThat(codesInBatch(body.batch())).isEqualTo(2);
    }

    @Test
    void theSameKeyForADifferentRequest_isRefused() throws Exception {
        TestUser admin = registerAdmin();
        String key = UUID.randomUUID().toString();
        issue(admin, new IssueBody(PAID_COURSE, 1, "first-" + System.nanoTime()), key).andExpect(status().isCreated());

        String other = "other-" + System.nanoTime();
        issue(admin, new IssueBody(PAID_COURSE, 1, other), key)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false));
        assertThat(codesInBatch(other)).isZero();
    }

    @Test
    void aRepeatWhileTheFirstIsRunning_getsAConflict() throws Exception {
        TestUser admin = registerAdmin();
        IssueBody body = new IssueBody(PAID_COURSE, 1, "busy-" + System.nanoTime());
        String key = UUID.randomUUID().toString();
        // The first request claimed the key and hasn't finished
        byte[] json = objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        idempotency.begin(userId(admin.email()), key, "POST", ISSUE, IdempotencyService.requestHash("POST", ISSUE, json));

        issue(admin, body, key).andExpect(status().isConflict());
        assertThat(codesInBatch(body.batch())).isZero();
    }

    @Test
    void keysBelongToTheirUser() throws Exception {
        IssueBody body = new IssueBody(PAID_COURSE, 1, "shared-" + System.nanoTime());
        String key = UUID.randomUUID().toString();

        issue(registerAdmin(), body, key).andExpect(status().isCreated());
        issue(registerAdmin(), body, key)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyInterceptor.REPLAYED_HEADER));

        assertThat(codesInBatch(body.batch())).isEqualTo(2);
    }

    @Test
    void aMalformedKey_isRefused() throws Exception {
        TestUser admin = registerAdmin();
        IssueBody body = new IssueBody(PAID_COURSE, 1, "bad-" + System.nanoTime());

        issue(admin, body, "short").andExpect(status().isBadRequest());
        issue(admin, body, "has spaces and $ymbols").andExpect(status().isBadRequest());
        assertThat(codesInBatch(body.batch())).isZero();
    }

    @Test
    void aRepeatedCheckout_returnsTheSameOrder() throws Exception {
        TestUser learner = registerUser();
        String key = UUID.randomUUID().toString();

        String first = mockMvc.perform(asJson(learner, post("/api/v1/me/orders"), new OrderBody(PAID_COURSE))
                        .header(IdempotencyFilter.HEADER, key))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String again = mockMvc.perform(asJson(learner, post("/api/v1/me/orders"), new OrderBody(PAID_COURSE))
                        .header(IdempotencyFilter.HEADER, key))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyInterceptor.REPLAYED_HEADER, "true"))
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(again, "$.data.orderNumber")).isEqualTo(JsonPath.read(first, "$.data.orderNumber"));
    }

    @Test
    void expiredKeys_arePurged_andStartAfresh() throws Exception {
        TestUser admin = registerAdmin();
        IssueBody body = new IssueBody(PAID_COURSE, 1, "old-" + System.nanoTime());
        String key = UUID.randomUUID().toString();
        issue(admin, body, key).andExpect(status().isCreated());
        jdbcTemplate.update("update idempotency_keys set created_at = now() - interval '2 days' where idempotency_key = ?", key);

        assertThat(idempotency.purgeExpired()).isPositive();
        // A day later the same key is a new request again
        issue(admin, body, key).andExpect(status().isCreated()).andExpect(header().doesNotExist(IdempotencyInterceptor.REPLAYED_HEADER));
        assertThat(codesInBatch(body.batch())).isEqualTo(2);
    }

    private ResultActions issue(TestUser admin, IssueBody body, String key) throws Exception {
        return mockMvc.perform(asJson(admin, post(ISSUE), body).header(IdempotencyFilter.HEADER, key));
    }

    private int codesInBatch(String batch) {
        Integer count = jdbcTemplate.queryForObject("select count(*) from access_codes where batch = ?", Integer.class, batch);
        return count == null ? 0 : count;
    }
}
