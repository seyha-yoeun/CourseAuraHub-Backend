package com.course_aura_hub.order.payment.sandbox;

import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checkout through the sandbox end to end: the hosted page, the buyer's choice, and the signed webhook delivered over
 * real HTTP to this test server's own webhook endpoint. The background job is slowed right down and the delay set to
 * zero, so each test delivers when it wants.
 */
@TestPropertySource(properties = {
        "app.payment.provider=sandbox",
        "app.payment.webhook-secret=test-webhook-secret",
        "app.payment.sandbox.page-url=http://localhost:3000/payments/sandbox",
        "app.payment.sandbox.webhook-delay=0s",
        "app.payment.sandbox.poll-interval=PT1H",
        "app.payment.sandbox.expiry-interval=PT1H"
})
class PaymentSandboxIntegrationTest extends LearnerIntegrationTestSupport {

    private static final String PAGE = "http://localhost:3000/payments/sandbox/";
    private static final String SANDBOX = "/api/v1/payments/sandbox/";

    @Autowired
    private SandboxCheckoutService sandbox;

    private record OrderBody(String courseSlug) {
    }

    private record Checkout(String orderNumber, String paymentId) {
    }

    @Test
    void aPaidTestPayment_reachesTheAppByWebhook_andEnrollsOnce_evenWhenSentTwice() throws Exception {
        TestUser learner = registerUser();
        Checkout checkout = checkout(learner);

        mockMvc.perform(as(learner, get(SANDBOX + checkout.paymentId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("open"))
                .andExpect(jsonPath("$.data.paymentNumber").value(checkout.orderNumber()))
                .andExpect(jsonPath("$.data.returnPath").value("/orders"))
                .andExpect(jsonPath("$.data.webhookDelivered").value(false));

        complete(learner, checkout.paymentId(), "paid", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("paid"));
        // Nothing has told the app yet: the order waits for the webhook, as with a real provider
        assertThat(orderStatus(checkout.orderNumber())).isEqualTo("PENDING");

        deliverEverythingNow();

        assertThat(orderStatus(checkout.orderNumber())).isEqualTo("PAID");
        assertThat(enrollments(learner)).isEqualTo(1);
        mockMvc.perform(as(learner, get(SANDBOX + checkout.paymentId())))
                .andExpect(jsonPath("$.data.webhookDelivered").value(true));
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from sandbox_webhooks w join sandbox_payments p on p.id = w.payment_id
                where p.payment_number = ? and w.status = 'DELIVERED' and w.response_status = 200
                """, Integer.class, checkout.orderNumber())).isEqualTo(2);
    }

    @Test
    void aDeclinedOrExpiredTestPayment_failsTheOrder() throws Exception {
        TestUser declined = registerUser();
        Checkout first = checkout(declined);
        complete(declined, first.paymentId(), "declined", false).andExpect(jsonPath("$.data.status").value("declined"));

        TestUser expired = registerUser();
        Checkout second = checkout(expired);
        complete(expired, second.paymentId(), "expired", false).andExpect(jsonPath("$.data.status").value("expired"));

        deliverEverythingNow();

        assertThat(orderStatus(first.orderNumber())).isEqualTo("FAILED");
        assertThat(orderStatus(second.orderNumber())).isEqualTo("FAILED");
        assertThat(enrollments(declined)).isZero();
    }

    @Test
    void anUnfinishedPayment_expiresOnItsOwn_andTheOrderIsTold() throws Exception {
        TestUser learner = registerUser();
        Checkout checkout = checkout(learner);
        complete(learner, checkout.paymentId(), "pending", false).andExpect(jsonPath("$.data.status").value("pending"));
        jdbcTemplate.update("update sandbox_payments set expires_at = now() - interval '1 minute' where payment_number = ?",
                checkout.orderNumber());

        assertThat(sandbox.expireStale()).isPositive();
        deliverEverythingNow();

        assertThat(orderStatus(checkout.orderNumber())).isEqualTo("FAILED");
        complete(learner, checkout.paymentId(), "paid", false).andExpect(status().isBadRequest());
    }

    @Test
    void aPendingPayment_canBeFinishedLater_butAFinishedOneCannotChange() throws Exception {
        TestUser learner = registerUser();
        Checkout checkout = checkout(learner);

        complete(learner, checkout.paymentId(), "pending", false).andExpect(jsonPath("$.data.status").value("pending"));
        complete(learner, checkout.paymentId(), "paid", false).andExpect(jsonPath("$.data.status").value("paid"));
        complete(learner, checkout.paymentId(), "declined", false).andExpect(status().isBadRequest());
        complete(learner, checkout.paymentId(), "refund-me", false).andExpect(status().isBadRequest());
    }

    @Test
    void anAdminReplay_sendsTheSameWebhookAgain_andChangesNothing() throws Exception {
        TestUser learner = registerUser();
        Checkout checkout = checkout(learner);
        complete(learner, checkout.paymentId(), "paid", false);
        deliverEverythingNow();
        Long webhook = jdbcTemplate.queryForObject("""
                select w.id from sandbox_webhooks w join sandbox_payments p on p.id = w.payment_id
                where p.payment_number = ? order by w.id limit 1
                """, Long.class, checkout.orderNumber());

        TestUser admin = registerAdmin();
        mockMvc.perform(as(admin, post("/api/v1/admin/payments/sandbox/webhooks/" + webhook + "/replay")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.duplicateOf").value(webhook.intValue()));
        deliverEverythingNow();

        assertThat(orderStatus(checkout.orderNumber())).isEqualTo("PAID");
        assertThat(enrollments(learner)).isEqualTo(1);
        mockMvc.perform(as(admin, get("/api/v1/admin/payments/sandbox/webhooks").param("size", "100")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].status").value("delivered"));

        mockMvc.perform(as(learner, get("/api/v1/admin/payments/sandbox/webhooks"))).andExpect(status().isForbidden());
    }

    @Test
    void anUnknownPayment_isNotFound() throws Exception {
        mockMvc.perform(as(registerUser(), get(SANDBOX + "00000000-0000-0000-0000-000000000000")))
                .andExpect(status().isNotFound());
    }

    private Checkout checkout(TestUser learner) throws Exception {
        String body = mockMvc.perform(asJson(learner, post("/api/v1/me/orders"), new OrderBody(PAID_COURSE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.checkoutUrl", startsWith(PAGE)))
                .andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.data.checkoutUrl");
        return new Checkout(JsonPath.read(body, "$.data.orderNumber"), url.substring(PAGE.length()));
    }

    private org.springframework.test.web.servlet.ResultActions complete(TestUser learner, String paymentId, String outcome,
                                                                        boolean sendTwice) throws Exception {
        return mockMvc.perform(asJson(learner, post(SANDBOX + paymentId + "/complete"),
                Map.of("outcome", outcome, "sendTwice", sendTwice)));
    }

    /** Makes every scheduled webhook due (the duplicate waits two seconds) and delivers them. */
    private void deliverEverythingNow() {
        jdbcTemplate.update("update sandbox_webhooks set deliver_at = now() where status = 'SCHEDULED'");
        sandbox.deliverDue();
    }

    private String orderStatus(String orderNumber) {
        return jdbcTemplate.queryForObject("select status from orders where order_number = ?", String.class, orderNumber);
    }

    private int enrollments(TestUser learner) {
        Integer count = jdbcTemplate.queryForObject("""
                select count(*) from enrollments e
                join students s on s.id = e.student_id
                join users u on u.id = s.user_id
                join courses c on c.id = e.course_id
                where lower(u.email) = lower(?) and c.slug = ?
                """, Integer.class, learner.email(), PAID_COURSE);
        return count == null ? 0 : count;
    }
}
