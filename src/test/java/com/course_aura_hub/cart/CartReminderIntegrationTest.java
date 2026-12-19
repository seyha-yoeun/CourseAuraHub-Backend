package com.course_aura_hub.cart;

import com.course_aura_hub.cart.service.CartReminderService;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Abandoned cart reminders. Each test builds its own courses and learner; the scheduled job may also run during a
 * test, so assertions look at what the learner received.
 */
class CartReminderIntegrationTest extends LearnerIntegrationTestSupport {

    @Autowired
    private CartReminderService cartReminderService;

    @Test
    void untouchedCart_isRemindedOnce_andAgainOnlyForSomethingNewAfterAWeek() throws Exception {
        TestUser admin = registerAdmin();
        TestUser learner = registerUser();
        String first = paidCourse(admin);
        addToCart(learner, first, 48);

        cartReminderService.sendDue();

        List<Map<String, Object>> received = reminders(learner);
        assertThat(received).singleElement().satisfies(reminder -> assertThat(reminder)
                .containsEntry("title", "Still in your cart")
                .containsEntry("message", title(first) + " is still in your cart.")
                .containsEntry("link", "/cart"));

        // Nothing new: no second reminder
        cartReminderService.sendDue();
        assertThat(reminders(learner)).hasSize(1);

        // Something new, but within a week of the last reminder
        String second = paidCourse(admin);
        addToCart(learner, second, 30);
        cartReminderService.sendDue();
        assertThat(reminders(learner)).hasSize(1);

        // A week on, the newer course leads the reminder
        jdbcTemplate.update("update students set cart_reminded_at = now() - interval '8 days' where id = ?",
                studentId(learner));
        cartReminderService.sendDue();
        assertThat(reminders(learner)).hasSize(2).last().satisfies(reminder -> assertThat(reminder)
                .containsEntry("message", title(second) + " and 1 other course are still in your cart."));
    }

    @Test
    void cartAddedToRecently_waits() throws Exception {
        TestUser learner = registerUser();
        addToCart(learner, paidCourse(registerAdmin()), 0);

        cartReminderService.sendDue();

        assertThat(reminders(learner)).isEmpty();
    }

    @Test
    void cartUnchangedSinceTheLastReminder_staysQuiet() throws Exception {
        TestUser learner = registerUser();
        addToCart(learner, paidCourse(registerAdmin()), 24 * 10);
        jdbcTemplate.update("update students set cart_reminded_at = now() - interval '8 days' where id = ?",
                studentId(learner));

        cartReminderService.sendDue();

        assertThat(reminders(learner)).isEmpty();
    }

    @Test
    void courseTheLearnerAlreadyHas_doesNotCount() throws Exception {
        TestUser learner = registerUser();
        String course = paidCourse(registerAdmin());
        addToCart(learner, course, 48);
        jdbcTemplate.update("""
                insert into student_courses (student_id, course_id) select ?, id from courses where slug = ?
                """, studentId(learner), course);

        cartReminderService.sendDue();

        assertThat(reminders(learner)).isEmpty();
    }

    private String paidCourse(TestUser admin) throws Exception {
        String body = mockMvc.perform(asJson(admin, post("/api/v1/courses"), Map.of(
                        "title", "Cart Reminder " + UUID.randomUUID(),
                        "price", 25,
                        "status", "published")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.slug");
    }

    /** Adds the course and pretends it was added this many hours ago. */
    private void addToCart(TestUser learner, String slug, int hoursAgo) throws Exception {
        mockMvc.perform(as(learner, put("/api/v1/me/cart/" + slug))).andExpect(status().isOk());
        jdbcTemplate.update("""
                update cart_items set added_at = now() - make_interval(hours => ?)
                where student_id = ? and course_id = (select id from courses where slug = ?)
                """, hoursAgo, studentId(learner), slug);
    }

    private String title(String slug) {
        return jdbcTemplate.queryForObject("select title from courses where slug = ?", String.class, slug);
    }

    private Integer studentId(TestUser user) {
        return jdbcTemplate.queryForObject("select id from students where user_id = ?", Integer.class,
                userId(user.email()));
    }

    private List<Map<String, Object>> reminders(TestUser user) {
        return jdbcTemplate.queryForList(
                "select title, message, link from notifications where user_id = ? and type = 'CART_REMINDER' order by id",
                userId(user.email()));
    }
}
