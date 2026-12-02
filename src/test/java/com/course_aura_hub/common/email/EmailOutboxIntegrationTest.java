package com.course_aura_hub.common.email;

import com.course_aura_hub.common.email.outbox.config.EmailOutboxProperties;
import com.course_aura_hub.common.email.outbox.service.EmailOutboxService;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Emails are saved with the change that sends them, delivered after commit, retried, expired, purged and resent. */
class EmailOutboxIntegrationTest extends LearnerIntegrationTestSupport {

    @Autowired
    private EmailSender sender;
    @Autowired
    private EmailOutboxService outbox;
    @Autowired
    private EmailOutboxProperties properties;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void sendOutsideATransaction_deliversAtOnce_andForgetsTheBody() {
        String to = uniqueEmail("outbox-now");

        sender.send(new EmailMessage(to, "Hello", "Your code is 123456", null));

        assertThat(emailSender.sentTo(to)).hasSize(1);
        Map<String, Object> row = row(to);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat(row.get("text_body")).isNull();
        assertThat(row.get("sent_at")).isNotNull();
    }

    @Test
    void insideATransaction_waitsForTheCommit_andARollbackSendsNothing() {
        String committed = uniqueEmail("outbox-commit");
        String rolledBack = uniqueEmail("outbox-rollback");
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {
            sender.send(new EmailMessage(committed, "Hello", "Body", null));
            assertThat(emailSender.sentTo(committed)).isEmpty();
        });
        assertThat(emailSender.sentTo(committed)).hasSize(1);

        transaction.executeWithoutResult(status -> {
            sender.send(new EmailMessage(rolledBack, "Hello", "Body", null));
            status.setRollbackOnly();
        });
        assertThat(emailSender.sentTo(rolledBack)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("select count(*) from email_outbox where lower(recipient) = lower(?)",
                Long.class, rolledBack)).isZero();
    }

    @Test
    void failures_areRetriedLater_thenGivenUp_andAnAdminCanSendThemAgain() throws Exception {
        String to = uniqueEmail("outbox-retry");
        emailSender.setFailing(true);

        sender.send(new EmailMessage(to, "Weekly report", "Numbers", null));
        Map<String, Object> first = row(to);
        assertThat(first.get("status")).isEqualTo("PENDING");
        assertThat(first.get("attempts")).isEqualTo(1);
        assertThat(first.get("last_error")).isEqualTo("EmailDeliveryException");
        // Waits the first retry delay before trying again
        assertThat(jdbcTemplate.queryForObject("select next_attempt_at > now() + interval '50 seconds' from email_outbox where id = ?",
                Boolean.class, first.get("id"))).isTrue();

        for (int attempt = 2; attempt <= properties.maxAttempts(); attempt++) {
            makeDue(to);
            outbox.deliverDue();
        }
        Map<String, Object> failed = row(to);
        assertThat(failed.get("status")).isEqualTo("FAILED");
        assertThat(failed.get("attempts")).isEqualTo(properties.maxAttempts());
        // Kept for a resend: it carries nothing that expires
        assertThat(failed.get("text_body")).isEqualTo("Numbers");
        assertThat(emailSender.sentTo(to)).isEmpty();

        emailSender.setFailing(false);
        TestUser admin = registerAdmin();
        long id = ((Number) failed.get("id")).longValue();
        mockMvc.perform(as(admin, get("/api/v1/admin/emails").param("status", "failed").param("size", "100")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].id", hasItem((int) id)));
        mockMvc.perform(as(admin, post("/api/v1/admin/emails/" + id + "/retry")))
                .andExpect(status().isOk());

        assertThat(emailSender.sentTo(to)).hasSize(1);
        assertThat(row(to).get("status")).isEqualTo("SENT");
        assertThat(row(to).get("text_body")).isNull();

        // Learners can't see or resend anything
        TestUser learner = registerUser();
        mockMvc.perform(as(learner, get("/api/v1/admin/emails"))).andExpect(status().isForbidden());
    }

    @Test
    void expiredEmails_areDroppedRatherThanSentLate() throws Exception {
        String to = uniqueEmail("outbox-expired");
        emailSender.setFailing(true);
        sender.send(new EmailMessage(to, "Your code", "123456", null, Instant.now().plusSeconds(600)));
        emailSender.setFailing(false);

        jdbcTemplate.update("update email_outbox set next_attempt_at = now(), expires_at = now() - interval '1 second' "
                + "where lower(recipient) = lower(?)", to);
        outbox.deliverDue();

        assertThat(emailSender.sentTo(to)).isEmpty();
        Map<String, Object> row = row(to);
        assertThat(row.get("status")).isEqualTo("EXPIRED");
        assertThat(row.get("text_body")).isNull();

        TestUser admin = registerAdmin();
        mockMvc.perform(as(admin, post("/api/v1/admin/emails/" + row.get("id") + "/retry")))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void purge_deletesOldSentEmails() {
        String to = uniqueEmail("outbox-purge");
        sender.send(new EmailMessage(to, "Hello", "Body", null));
        jdbcTemplate.update("update email_outbox set updated_at = now() - interval '15 days' where lower(recipient) = lower(?)", to);

        assertThat(outbox.purge()).isPositive();
        assertThat(jdbcTemplate.queryForObject("select count(*) from email_outbox where lower(recipient) = lower(?)",
                Long.class, to)).isZero();
    }

    private Map<String, Object> row(String to) {
        return jdbcTemplate.queryForMap("select * from email_outbox where lower(recipient) = lower(?) order by id desc limit 1", to);
    }

    private void makeDue(String to) {
        jdbcTemplate.update("update email_outbox set next_attempt_at = now() where lower(recipient) = lower(?) and status = 'PENDING'", to);
    }
}
