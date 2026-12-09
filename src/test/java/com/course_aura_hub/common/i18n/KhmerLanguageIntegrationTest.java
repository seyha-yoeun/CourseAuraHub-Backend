package com.course_aura_hub.common.i18n;

import com.course_aura_hub.auth.dto.RegisterRequest;
import com.course_aura_hub.common.email.EmailMessage;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A person's language decides the language of what the backend writes to them. */
class KhmerLanguageIntegrationTest extends LearnerIntegrationTestSupport {

    @Test
    void language_isSavedAndReturned() throws Exception {
        TestUser learner = registerUser();

        mockMvc.perform(asJson(learner, put("/api/v1/me/language"), Map.of("language", "km")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.language").value("km"));
        mockMvc.perform(as(learner, get("/api/v1/auth/me"))).andExpect(jsonPath("$.data.language").value("km"));

        mockMvc.perform(asJson(learner, put("/api/v1/me/language"), Map.of("language", "fr")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void khmerReader_getsKhmerNotifications_englishReaderDoesNot() throws Exception {
        TestUser khmer = registerUser();
        TestUser english = registerUser();
        mockMvc.perform(asJson(khmer, put("/api/v1/me/language"), Map.of("language", "km"))).andExpect(status().isOk());

        enroll(khmer, FREE_COURSE);
        enroll(english, FREE_COURSE);

        mockMvc.perform(as(khmer, get("/api/v1/me/notifications")))
                .andExpect(jsonPath("$.data.items[0].title").value("អ្នកបានចុះឈ្មោះចូលរៀនហើយ"))
                .andExpect(jsonPath("$.data.items[0].message").value(org.hamcrest.Matchers.startsWith("ឥឡូវនេះអ្នកអាចចូលរៀន ")));
        mockMvc.perform(as(english, get("/api/v1/me/notifications")))
                .andExpect(jsonPath("$.data.items[0].title").value("You're enrolled"));
    }

    @Test
    void signingUpInKhmer_sendsTheCodeInKhmer() throws Exception {
        String email = uniqueEmail("khmer");
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "km-KH,km;q=0.9,en;q=0.8")
                        .content(objectMapper.writeValueAsString(new RegisterRequest("Sokha", "Chan", email, PASSWORD))))
                .andExpect(status().isAccepted());

        EmailMessage code = emailSender.latestTo(email).orElseThrow();
        assertThat(code.subject()).startsWith("លេខកូដផ្ទៀងផ្ទាត់");
        assertThat(code.textBody()).startsWith("សួស្ដី Sokha,");
        // The code still stands on a line of its own
        assertThat(emailSender.latestVerificationCode(email)).matches("\\d{6,10}");
        String language = jdbcTemplate.queryForObject("select language from users where email = ?", String.class, email);
        assertThat(language).isEqualTo("km");
    }

    @Test
    void englishSignUp_staysEnglish() throws Exception {
        TestUser learner = registerUser();

        assertThat(emailSender.sentTo(learner.email()).getFirst().subject()).startsWith("Your ");
        String language = jdbcTemplate.queryForObject("select language from users where email = ?", String.class, learner.email());
        assertThat(language).isNotEqualTo("km");
    }
}
