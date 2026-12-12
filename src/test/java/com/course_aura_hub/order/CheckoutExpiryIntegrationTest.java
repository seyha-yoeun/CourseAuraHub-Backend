package com.course_aura_hub.order;

import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.repository.CourseRepository;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.course_aura_hub.order.payment.FakePaymentGateway;
import com.course_aura_hub.order.service.OrderService;
import com.course_aura_hub.support.FakePayments;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Unpaid checkouts expire after their window, free their coupon, tell the learner, and still honour a late payment. */
@FakePayments
class CheckoutExpiryIntegrationTest extends LearnerIntegrationTestSupport {

    private static final String ORDERS = "/api/v1/me/orders";

    @Autowired
    private OrderService orderService;
    @Autowired
    private FakePaymentGateway gateway;
    @Autowired
    private CourseRepository courseRepository;

    private String checkout(TestUser user, String couponCode) throws Exception {
        Map<String, Object> body = couponCode == null
                ? Map.of("courseSlug", PAID_COURSE)
                : Map.of("courseSlug", PAID_COURSE, "couponCode", couponCode);
        return mockMvc.perform(asJson(user, post(ORDERS), body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private String coupon() throws Exception {
        String code = "LAST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        mockMvc.perform(asJson(registerAdmin(), post("/api/v1/admin/coupons"),
                        Map.of("code", code, "discountType", "PERCENT", "discountValue", 20, "maxRedemptions", 1)))
                .andExpect(status().isCreated());
        return code;
    }

    /** Puts the order's deadline in the past, as if its window ran out. */
    private void lapse(String orderNumber) {
        jdbcTemplate.update("update orders set expires_at = now() - interval '1 minute' where order_number = ?", orderNumber);
    }

    private void sweep() {
        orderService.expireStale(500);
    }

    private String orderStatus(String orderNumber) {
        return jdbcTemplate.queryForObject("select status from orders where order_number = ?", String.class, orderNumber);
    }

    private int expiryNotices(TestUser user) {
        Integer count = jdbcTemplate.queryForObject("""
                select count(*) from notifications n join users u on u.id = n.user_id
                where u.email = ? and n.type = 'PAYMENT_FAILED' and n.title = 'Checkout expired'
                """, Integer.class, user.email());
        return count == null ? 0 : count;
    }

    @Test
    void newCheckout_saysWhenItExpires() throws Exception {
        String body = checkout(registerUser(), null);

        Instant expiresAt = Instant.parse((String) JsonPath.read(body, "$.data.expiresAt"));
        assertThat(expiresAt).isCloseTo(Instant.now().plus(Duration.ofMinutes(30)), within(2, ChronoUnit.MINUTES));
    }

    @Test
    void unpaidCheckout_expiresFreesItsCouponAndTellsTheLearner() throws Exception {
        String code = coupon();
        TestUser first = registerUser();
        String number = JsonPath.read(checkout(first, code), "$.data.orderNumber");
        // The only redemption is held by the open checkout
        mockMvc.perform(asJson(registerUser(), post(ORDERS), Map.of("courseSlug", PAID_COURSE, "couponCode", code)))
                .andExpect(status().isBadRequest());

        lapse(number);
        sweep();

        mockMvc.perform(as(first, get(ORDERS + "/" + number)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXPIRED"))
                .andExpect(jsonPath("$.data.checkoutUrl").doesNotExist())
                .andExpect(jsonPath("$.data.expiresAt").doesNotExist());
        assertThat(expiryNotices(first)).isEqualTo(1);
        mockMvc.perform(as(first, get("/api/v1/me/notifications")))
                .andExpect(jsonPath("$.data.items[0].type").value("payment_failed"))
                .andExpect(jsonPath("$.data.items[0].link").value("/courses/" + PAID_COURSE));

        // The coupon is free again, and an expired order can't be cancelled
        checkout(registerUser(), code);
        mockMvc.perform(as(first, post(ORDERS + "/" + number + "/cancel"))).andExpect(status().isBadRequest());

        // A second sweep changes nothing and says nothing more
        sweep();
        assertThat(expiryNotices(first)).isEqualTo(1);
    }

    @Test
    void expiredLearner_canCheckOutAgain() throws Exception {
        TestUser learner = registerUser();
        String number = JsonPath.read(checkout(learner, null), "$.data.orderNumber");
        lapse(number);
        sweep();

        String again = JsonPath.read(checkout(learner, null), "$.data.orderNumber");

        assertThat(again).isNotEqualTo(number);
        assertThat(orderStatus(again)).isEqualTo("PENDING");
    }

    @Test
    void reopeningACheckout_givesItAFreshWindow() throws Exception {
        TestUser learner = registerUser();
        String number = JsonPath.read(checkout(learner, null), "$.data.orderNumber");
        lapse(number);

        // Back before the sweep: the same order, with a new deadline
        String reopened = checkout(learner, null);
        assertThat((String) JsonPath.read(reopened, "$.data.orderNumber")).isEqualTo(number);
        sweep();

        assertThat(orderStatus(number)).isEqualTo("PENDING");
        assertThat(expiryNotices(learner)).isZero();
    }

    @Test
    void latePayment_stillSettlesAnExpiredOrder() throws Exception {
        TestUser learner = registerUser();
        String number = JsonPath.read(checkout(learner, null), "$.data.orderNumber");
        lapse(number);
        sweep();
        assertThat(orderStatus(number)).isEqualTo("EXPIRED");

        String price = courseRepository.findBySlug(PAID_COURSE).map(Course::getPrice).orElseThrow().toPlainString();
        String payload = number + ":PAID:" + price + ":USD";
        mockMvc.perform(post("/api/v1/payments/webhooks/fake")
                        .contentType(MediaType.TEXT_PLAIN)
                        .header("X-Payment-Signature", gateway.sign(payload))
                        .content(payload))
                .andExpect(status().isOk());

        assertThat(orderStatus(number)).isEqualTo("PAID");
        mockMvc.perform(as(learner, get("/api/v1/courses/" + PAID_COURSE)))
                .andExpect(jsonPath("$.data.enrolled").value(true));
    }

    @Test
    void cartCheckout_expiresTogetherWithOneMessage() throws Exception {
        TestUser admin = registerAdmin();
        TestUser learner = registerUser();
        for (int i = 0; i < 2; i++) {
            String slug = JsonPath.read(mockMvc.perform(asJson(admin, post("/api/v1/courses"), Map.of(
                            "title", "Expiry Cart " + UUID.randomUUID(), "price", 20, "status", "published")))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString(), "$.data.slug");
            mockMvc.perform(as(learner, put("/api/v1/me/cart/" + slug))).andExpect(status().isOk());
        }
        mockMvc.perform(asJson(learner, post("/api/v1/me/cart/checkout"), Map.of())).andExpect(status().isCreated());
        jdbcTemplate.update("""
                update orders set expires_at = now() - interval '1 minute'
                where status = 'PENDING' and student_id = (
                    select s.id from students s join users u on u.id = s.user_id where u.email = ?)
                """, learner.email());

        sweep();

        Integer expired = jdbcTemplate.queryForObject("""
                select count(*) from orders o join students s on s.id = o.student_id join users u on u.id = s.user_id
                where u.email = ? and o.status = 'EXPIRED' and o.group_id is not null
                """, Integer.class, learner.email());
        assertThat(expired).isEqualTo(2);
        assertThat(expiryNotices(learner)).isEqualTo(1);
        mockMvc.perform(as(learner, get("/api/v1/me/notifications")))
                .andExpect(jsonPath("$.data.items[0].link").value("/cart"));
    }
}
