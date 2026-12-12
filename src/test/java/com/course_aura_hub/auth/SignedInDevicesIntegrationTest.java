package com.course_aura_hub.auth;

import com.course_aura_hub.auth.dto.LoginRequest;
import com.course_aura_hub.common.email.EmailMessage;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Readable devices, signing out the others, and the email when a new device signs in. */
class SignedInDevicesIntegrationTest extends AuthIntegrationTestSupport {

    private static final String CHROME_WINDOWS = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String SAFARI_IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 "
            + "(KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1";

    private Session loginFrom(String email, String userAgent, String deviceId) throws Exception {
        var request = post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD, false)))
                .header("User-Agent", userAgent);
        if (deviceId != null) {
            request.header("X-Device-Id", deviceId);
        }
        String body = mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return toSession(email, body);
    }

    private List<EmailMessage> alerts(String email) {
        return emailSender.sentTo(email).stream()
                .filter(message -> message.subject().startsWith("New sign-in"))
                .toList();
    }

    @Test
    void sessions_sayWhichDeviceTheyAre() throws Exception {
        String email = uniqueEmail("describe");
        registerVerifiedUser(email);
        Session phone = loginFrom(email, SAFARI_IPHONE, null);

        String body = mockMvc.perform(get("/api/v1/auth/sessions").header("Authorization", "Bearer " + phone.accessToken()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> devices = JsonPath.read(body, "$.data[?(@.current == true)].device");
        List<String> types = JsonPath.read(body, "$.data[?(@.current == true)].deviceType");
        assertThat(devices).containsExactly("Safari on iPhone");
        assertThat(types).containsExactly("mobile");
        // No GeoIP database in tests, and a loopback address has no place anyway
        mockMvc.perform(get("/api/v1/auth/sessions").header("Authorization", "Bearer " + phone.accessToken()))
                .andExpect(jsonPath("$.data[0].location").doesNotExist());
    }

    @Test
    void revokeOthers_keepsOnlyThisDevice() throws Exception {
        String email = uniqueEmail("others");
        Session first = registerVerifiedUser(email);
        Session laptop = loginSession(email, false);
        Session phone = loginSession(email, false);

        mockMvc.perform(post("/api/v1/auth/sessions/revoke-others").header("Authorization", "Bearer " + laptop.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + laptop.accessToken()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + phone.accessToken()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + first.accessToken()))
                .andExpect(status().isUnauthorized());
        refresh(phone.refreshToken()).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/sessions").header("Authorization", "Bearer " + laptop.accessToken()))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void newDevice_isEmailed_knownDevicesAreNot() throws Exception {
        String email = uniqueEmail("alert");
        registerVerifiedUser(email);
        // The account's first sign-in and a second one from the same browser and address aren't news
        loginSession(email, false);
        assertThat(alerts(email)).isEmpty();

        loginFrom(email, CHROME_WINDOWS, "laptop-device-0000000001");
        List<EmailMessage> sent = alerts(email);
        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst().textBody())
                .contains("Chrome on Windows")
                .contains("http://localhost:3000/account/security");

        // The same device cookie after a browser update is the same device
        loginFrom(email, CHROME_WINDOWS.replace("131.0.0.0", "132.0.0.0"), "laptop-device-0000000001");
        assertThat(alerts(email)).hasSize(1);

        loginFrom(email, SAFARI_IPHONE, "phone-device-00000000002");
        assertThat(alerts(email)).hasSize(2);
        assertThat(alerts(email).getLast().textBody()).contains("Safari on iPhone");
    }

    @Test
    void malformedDeviceIds_areIgnored() throws Exception {
        String email = uniqueEmail("badid");
        registerVerifiedUser(email);

        loginFrom(email, CHROME_WINDOWS, "short");

        Integer hashed = jdbcTemplate.queryForObject("""
                select count(*) from refresh_sessions s join users u on u.id = s.user_id
                where u.email = ? and s.device_hash is not null
                """, Integer.class, email);
        assertThat(hashed).isZero();
    }
}
