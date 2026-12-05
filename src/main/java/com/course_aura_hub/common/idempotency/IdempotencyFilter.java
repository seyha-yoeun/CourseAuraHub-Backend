package com.course_aura_hub.common.idempotency;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.util.Set;

/**
 * For write requests carrying an Idempotency-Key: keeps the request body (to compare repeats) and the response (to
 * store it). Only {@link IdempotencyInterceptor} decides what happens, and only on {@link Idempotent} endpoints; on
 * any other endpoint the header changes nothing. Runs after Spring Security, so the user is known.
 */
@Component
@RequiredArgsConstructor
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    static final String BODY_ATTRIBUTE = IdempotencyFilter.class.getName() + ".body";
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final IdempotencyProperties properties;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getHeader(HEADER) == null || !WRITE_METHODS.contains(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // A body that says it's too big is left unread: the interceptor refuses it on idempotent endpoints
        if (request.getContentLengthLong() > properties.maxBodyBytes()) {
            chain.doFilter(request, response);
            return;
        }
        byte[] body = request.getInputStream().readNBytes(properties.maxBodyBytes() + 1);
        CachedBodyRequest cached = new CachedBodyRequest(request, body);
        cached.setAttribute(BODY_ATTRIBUTE, body);
        ContentCachingResponseWrapper cachingResponse = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(cached, cachingResponse);
        } finally {
            cachingResponse.copyBodyToResponse();
        }
    }
}
