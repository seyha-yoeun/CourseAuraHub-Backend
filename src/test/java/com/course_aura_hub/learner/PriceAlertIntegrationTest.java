package com.course_aura_hub.learner;

import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.model.DiscountType;
import com.course_aura_hub.course.repository.CourseDiscountRepository;
import com.course_aura_hub.course.repository.CourseRepository;
import com.course_aura_hub.learner.service.PriceAlertService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Wishlist price-drop alerts. The scheduled job may also run during a test, so assertions look at what learners
 * received rather than at how many sales one call handled.
 */
class PriceAlertIntegrationTest extends LearnerIntegrationTestSupport {

    private static final String DISCOUNTS = "/api/v1/admin/discounts";
    private static final String PRICE_ALERTS = "/api/v1/me/price-alerts";

    @Autowired
    private PriceAlertService priceAlertService;
    @Autowired
    private CourseDiscountRepository discountRepository;
    @Autowired
    private CourseRepository courseRepository;

    @AfterEach
    void clearDiscounts() {
        discountRepository.deleteAll();
    }

    @Test
    void startedSale_tellsEachWishlistOnce_skippingOptOutsAndEnrolledLearners() throws Exception {
        TestUser fan = wishlisted(registerUser());
        TestUser optedOut = wishlisted(registerUser());
        mockMvc.perform(asJson(optedOut, put(PRICE_ALERTS), Map.of("enabled", false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        TestUser enrolled = wishlisted(registerUser());
        jdbcTemplate.update("insert into student_courses (student_id, course_id) values (?, ?)",
                studentId(enrolled), course().getId());

        Instant endsAt = Instant.now().plus(Duration.ofDays(3));
        Map<String, Object> sale = percent(25);
        sale.put("endsAt", endsAt);
        Integer discountId = createDiscount(sale);

        priceAlertService.announceStartedSales(50);

        Course course = course();
        BigDecimal regular = course.getPrice();
        BigDecimal salePrice = regular.subtract(DiscountType.PERCENT.amountOff(regular, BigDecimal.valueOf(25)));
        List<Map<String, Object>> received = alerts(fan);
        assertThat(received).hasSize(1);
        assertThat(received.getFirst())
                .containsEntry("title", "Wishlist course on sale")
                .containsEntry("message", "%s is on sale for $%s (was $%s) until %s (UTC).".formatted(
                        course.getTitle(), money(salePrice), money(regular), endsAt.toString().substring(0, 10)))
                .containsEntry("link", "/courses/" + PAID_COURSE);
        assertThat(alerts(optedOut)).isEmpty();
        assertThat(alerts(enrolled)).isEmpty();
        assertThat(discountRepository.findById(discountId).orElseThrow().getWishlistNotifiedAt()).isNotNull();

        // Each sale is announced once
        priceAlertService.announceStartedSales(50);
        assertThat(alerts(fan)).hasSize(1);
    }

    @Test
    void scheduledSale_waitsUntilItStarts() throws Exception {
        TestUser fan = wishlisted(registerUser());
        Map<String, Object> sale = percent(40);
        sale.put("startsAt", Instant.now().plus(Duration.ofDays(7)));
        Integer discountId = createDiscount(sale);

        priceAlertService.announceStartedSales(50);
        assertThat(alerts(fan)).isEmpty();
        assertThat(discountRepository.findById(discountId).orElseThrow().getWishlistNotifiedAt()).isNull();

        mockMvc.perform(asJson(registerAdmin(), patch(DISCOUNTS + "/" + discountId),
                        Map.of("startsAt", Instant.now().minus(Duration.ofMinutes(1)))))
                .andExpect(status().isOk());
        priceAlertService.announceStartedSales(50);

        // No end date, so the message doesn't give one
        assertThat(alerts(fan)).singleElement()
                .satisfies(alert -> assertThat((String) alert.get("message")).doesNotContain(" until "));
    }

    @Test
    void saleThatEndedBeforeAnyRun_isNeverAnnounced() throws Exception {
        TestUser fan = wishlisted(registerUser());
        Map<String, Object> sale = percent(30);
        sale.put("startsAt", Instant.now().plus(Duration.ofDays(1)));
        Integer discountId = createDiscount(sale);
        mockMvc.perform(asJson(registerAdmin(), patch(DISCOUNTS + "/" + discountId), Map.of(
                        "startsAt", Instant.now().minus(Duration.ofDays(2)),
                        "endsAt", Instant.now().minus(Duration.ofDays(1)))))
                .andExpect(status().isOk());

        priceAlertService.announceStartedSales(50);

        assertThat(alerts(fan)).isEmpty();
        assertThat(discountRepository.findById(discountId).orElseThrow().getWishlistNotifiedAt()).isNotNull();
    }

    @Test
    void priceAlertSetting_isOnByDefaultAndNeedsSignIn() throws Exception {
        mockMvc.perform(get(PRICE_ALERTS)).andExpect(status().isUnauthorized());

        TestUser learner = registerUser();
        mockMvc.perform(as(learner, get(PRICE_ALERTS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
        mockMvc.perform(asJson(learner, put(PRICE_ALERTS), Map.of()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asJson(learner, put(PRICE_ALERTS), Map.of("enabled", false)))
                .andExpect(status().isOk());
        mockMvc.perform(as(learner, get(PRICE_ALERTS)))
                .andExpect(jsonPath("$.data.enabled").value(false));
    }

    private TestUser wishlisted(TestUser user) throws Exception {
        mockMvc.perform(as(user, put("/api/v1/me/wishlist/" + PAID_COURSE))).andExpect(status().isOk());
        return user;
    }

    private Course course() {
        return courseRepository.findBySlug(PAID_COURSE).orElseThrow();
    }

    private Integer studentId(TestUser user) {
        return jdbcTemplate.queryForObject("select id from students where user_id = ?", Integer.class,
                userId(user.email()));
    }

    private List<Map<String, Object>> alerts(TestUser user) {
        return jdbcTemplate.queryForList(
                "select title, message, link from notifications where user_id = ? and type = 'PRICE_DROP'",
                userId(user.email()));
    }

    private Map<String, Object> percent(int value) {
        Map<String, Object> body = new HashMap<>();
        body.put("courseSlug", PAID_COURSE);
        body.put("discountType", "PERCENT");
        body.put("discountValue", value);
        return body;
    }

    private Integer createDiscount(Map<String, Object> body) throws Exception {
        String response = mockMvc.perform(asJson(registerAdmin(), post(DISCOUNTS), body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.id");
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
