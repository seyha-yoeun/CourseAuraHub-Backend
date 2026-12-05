package com.course_aura_hub.common.idempotency;

import com.course_aura_hub.auth.security.AuthUserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Runs an {@link Idempotent} endpoint at most once per user and Idempotency-Key. Before the handler: claim the key,
 * or answer from the stored response (409 while the first is still running, 422 for a different request with the
 * same key). After it: store a 2xx or 4xx response (a refusal is an answer too), or free the key after a 5xx or an
 * exception, so a retry can run again. A request without the header, or from no signed-in user, is untouched.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyInterceptor implements HandlerInterceptor {

    static final String REPLAYED_HEADER = "Idempotent-Replayed";
    // What the frontend sends: a UUID, or any 8-100 letters, digits and dashes
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9-]{8,100}");
    private static final String RECORD_ATTRIBUTE = IdempotencyInterceptor.class.getName() + ".record";

    private final IdempotencyService idempotency;
    private final IdempotencyProperties properties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String key = request.getHeader(IdempotencyFilter.HEADER);
        if (key == null || !(handler instanceof HandlerMethod method) || !method.hasMethodAnnotation(Idempotent.class)) {
            return true;
        }
        UUID userId = currentUserId();
        if (userId == null) {
            return true;
        }
        if (!KEY.matcher(key).matches()) {
            return refuse(response, HttpStatus.BAD_REQUEST, "Idempotency-Key must be 8 to 100 letters, digits or dashes");
        }
        byte[] body = (byte[]) request.getAttribute(IdempotencyFilter.BODY_ATTRIBUTE);
        if (body == null || body.length > properties.maxBodyBytes()) {
            return refuse(response, HttpStatus.PAYLOAD_TOO_LARGE, "This request is too large to send with an Idempotency-Key");
        }
        String path = request.getRequestURI();
        String hash = IdempotencyService.requestHash(request.getMethod(), path, body);
        IdempotencyService.Outcome outcome;
        try {
            outcome = idempotency.begin(userId, key, request.getMethod(), path, hash);
        } catch (DataAccessException ex) {
            // Without the store a repeat can't be recognised; better to refuse than to risk running a payment twice
            log.warn("Idempotency store unavailable cause={}", ex.getClass().getSimpleName());
            return refuse(response, HttpStatus.SERVICE_UNAVAILABLE, "Please try again in a moment");
        }
        return switch (outcome) {
            case IdempotencyService.Started started -> {
                request.setAttribute(RECORD_ATTRIBUTE, started.id());
                yield true;
            }
            case IdempotencyService.Replay replay -> {
                response.setStatus(replay.status());
                if (replay.contentType() != null) {
                    response.setContentType(replay.contentType());
                }
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.setHeader(REPLAYED_HEADER, "true");
                if (replay.body() != null) {
                    response.getWriter().write(replay.body());
                }
                yield false;
            }
            case IdempotencyService.InProgress inProgress ->
                    refuse(response, HttpStatus.CONFLICT, "This request is still being processed. Try again in a moment.");
            case IdempotencyService.Mismatch mismatch ->
                    refuse(response, HttpStatus.UNPROCESSABLE_ENTITY, "This Idempotency-Key was already used for a different request");
        };
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (!(request.getAttribute(RECORD_ATTRIBUTE) instanceof Long recordId)) {
            return;
        }
        ContentCachingResponseWrapper cached = WebUtils.getNativeResponse(response, ContentCachingResponseWrapper.class);
        try {
            int status = response.getStatus();
            if (ex != null || status >= 500 || cached == null) {
                idempotency.abandon(recordId);
                return;
            }
            String body = new String(cached.getContentAsByteArray(), StandardCharsets.UTF_8);
            idempotency.complete(recordId, status, response.getContentType(), body);
        } catch (DataAccessException storeFailure) {
            // The action already happened; the key stays in progress and times out, so a later retry may run again
            log.warn("Idempotent response not stored id={} cause={}", recordId, storeFailure.getClass().getSimpleName());
        }
    }

    private static UUID currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthUserPrincipal principal
                ? principal.getUserId() : null;
    }

    private static boolean refuse(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"success\":false,\"message\":\"" + message + "\"}");
        return false;
    }
}
