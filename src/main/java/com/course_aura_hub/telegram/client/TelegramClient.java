package com.course_aura_hub.telegram.client;

import com.course_aura_hub.common.resilience.CircuitBreaker;
import com.course_aura_hub.common.resilience.CircuitBreakers;
import com.course_aura_hub.telegram.config.TelegramProperties;
import com.course_aura_hub.telegram.dto.TelegramUpdate;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Talks to the Telegram Bot API. The bot token is part of every URL, and HTTP client errors quote the URL,
 * so failures are rethrown without their cause to keep the token out of logs.
 */
@Component
public class TelegramClient {

    private static final String API = "https://api.telegram.org/bot{token}/{method}";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    // The bot reads only messages; polling and the webhook ask for the same kinds
    private static final List<String> UPDATE_TYPES = List.of("message");

    private final TelegramProperties properties;
    private final RestClient restClient;
    // While Telegram keeps failing, sends fail at once (as a TelegramException, like any other failure)
    private final CircuitBreaker breaker;

    public TelegramClient(TelegramProperties properties, CircuitBreakers breakers) {
        this.properties = properties;
        this.breaker = breakers.get("telegram");
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(TIMEOUT);
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    /** Sends an HTML message. {@code button} may be null. */
    public void sendMessage(long chatId, String html, Button button) {
        Map<String, Object> body = new HashMap<>();
        body.put("chat_id", chatId);
        body.put("text", html);
        body.put("parse_mode", "HTML");
        body.put("link_preview_options", Map.of("is_disabled", true));
        if (button != null) {
            body.put("reply_markup", Map.of("inline_keyboard",
                    List.of(List.of(Map.of("text", button.text(), "url", button.url())))));
        }
        post("sendMessage", body, Void.class);
    }

    /**
     * Updates from {@code offset} on, without waiting. Asking with an offset also confirms every earlier update,
     * so Telegram stops sending it.
     */
    public List<TelegramUpdate> getUpdates(long offset) {
        UpdatesResponse response = post("getUpdates",
                Map.of("offset", offset, "timeout", 0, "allowed_updates", UPDATE_TYPES), UpdatesResponse.class);
        return response == null || response.result() == null ? List.of() : response.result();
    }

    /**
     * Confirms every update before {@code offset} now, instead of on the next poll, so a restart doesn't hand them
     * out again. Any newer update in the reply is left unconfirmed and arrives with the next poll.
     */
    public void confirmUpdates(long offset) {
        post("getUpdates", Map.of("offset", offset, "limit", 1, "timeout", 0, "allowed_updates", UPDATE_TYPES), Void.class);
    }

    /** The username of the bot the token belongs to, without {@code @}; null when Telegram doesn't say. */
    public String getMe() {
        MeResponse response = post("getMe", Map.of(), MeResponse.class);
        return response == null || response.result() == null ? null : response.result().username();
    }

    public void setWebhook(String url, String secret) {
        post("setWebhook", Map.of("url", url, "secret_token", secret, "allowed_updates", UPDATE_TYPES), Void.class);
    }

    public void deleteWebhook() {
        post("deleteWebhook", Map.of(), Void.class);
    }

    private <T> T post(String method, Object body, Class<T> responseType) {
        if (!breaker.tryAcquire()) {
            throw new TelegramException(method + " skipped: Telegram kept failing, retrying shortly", false);
        }
        try {
            T result = restClient.post()
                    .uri(API, properties.botToken(), method)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(responseType);
            breaker.recordSuccess();
            return result;
        } catch (RestClientResponseException ex) {
            // A 5xx or throttling is an outage; 4xx answers (a blocked bot, a bad chat) are not
            if (ex.getStatusCode().is5xxServerError() || ex.getStatusCode().value() == 429) {
                breaker.recordFailure();
            } else {
                breaker.recordSuccess();
            }
            throw failure(method, ex.getStatusCode());
        } catch (RestClientException ex) {
            breaker.recordFailure();
            throw new TelegramException(method + " failed: " + ex.getClass().getSimpleName(), false);
        }
    }

    private TelegramException failure(String method, HttpStatusCode status) {
        return new TelegramException(method + " returned " + status.value(), status.value() == 403, status.value());
    }

    public record Button(String text, String url) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record UpdatesResponse(List<TelegramUpdate> result) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record MeResponse(Bot result) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Bot(String username) {
    }
}
