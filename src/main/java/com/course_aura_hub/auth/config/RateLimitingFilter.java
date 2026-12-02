package com.course_aura_hub.auth.config;

import com.course_aura_hub.auth.security.ClientInfoResolver;
import com.course_aura_hub.common.ratelimit.SharedRateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-client token-bucket limits for '/api/v1/auth/**'.
 *
 * <p>Clients are identified by {@link ClientInfoResolver}, which ignores spoofed X-Forwarded-For
 * headers. Buckets are keyed by rule name (not raw path, so random URLs can't create keys) and kept
 * by {@link SharedRateLimiter}, so every instance counts the same attempts.</p>
 */
@Slf4j
@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final String DEFAULT_RULE = "default";
    private static final String AUTH_PATH_PREFIX = "/api/v1/auth/";
    private static final String TOO_MANY_REQUESTS_BODY =
            "{\"success\":false,\"message\":\"Too many requests. Please try again later.\"}";

    private final RateLimitProperties properties;
    private final ClientInfoResolver clientInfoResolver;
    private final SharedRateLimiter limiter;
    private final Map<String, RateLimitProperties.Rule> rulesByPath = new LinkedHashMap<>();

    public RateLimitingFilter(RateLimitProperties properties, ClientInfoResolver clientInfoResolver, SharedRateLimiter limiter) {
        this.properties = properties;
        this.clientInfoResolver = clientInfoResolver;
        this.limiter = limiter;
        properties.rules().values().forEach(rule -> rulesByPath.put(normalize(rule.path()), rule));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = normalize(request.getRequestURI());
        RateLimitProperties.Rule rule = rulesByPath.getOrDefault(path, properties.defaultRule());
        String ruleKey = rulesByPath.containsKey(path) ? path : DEFAULT_RULE;
        String key = "auth|" + clientInfoResolver.resolveClientIp(request) + "|" + ruleKey;

        SharedRateLimiter.Decision decision = limiter.tryConsume(key, rule.capacity(), rule.period());
        if (decision.allowed()) {
            filterChain.doFilter(request, response);
            return;
        }

        // Rounded up, so a client that waits exactly this long gets through
        long retryAfterSeconds = Math.max(1, (decision.retryAfter().toMillis() + 999) / 1000);
        log.warn("Rate limit exceeded rule={}", ruleKey);
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(TOO_MANY_REQUESTS_BODY);
    }

    private static String normalize(String path) {
        if (path == null) {
            return "";
        }
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.enabled()) {
            return true;
        }
        return !request.getRequestURI().startsWith(AUTH_PATH_PREFIX);
    }
}
