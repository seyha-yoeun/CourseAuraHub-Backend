package com.course_aura_hub.chat.service;

import com.course_aura_hub.auth.config.RateLimitProperties;
import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.ratelimit.SharedRateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Per-user request rates for chat (messages, member searches), shared by every instance through
 * {@link SharedRateLimiter}. Daily caps such as new groups per day are counted from the chat tables instead. Off when
 * rate limiting is turned off.
 */
@Component
@RequiredArgsConstructor
public class ChatRateLimiter {

    private final RateLimitProperties rateLimitProperties;
    private final SharedRateLimiter limiter;

    /** Refuses the request when this user went over {@code perMinute} for this kind of action. */
    public void check(String action, UUID userId, int perMinute, String message) {
        if (!rateLimitProperties.enabled()) {
            return;
        }
        if (!limiter.tryConsume("chat|" + action + "|" + userId, perMinute, Duration.ofMinutes(1)).allowed()) {
            throw new BusinessRuleException(message);
        }
    }

    public boolean enabled() {
        return rateLimitProperties.enabled();
    }
}
