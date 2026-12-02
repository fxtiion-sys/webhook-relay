package com.example.webhook_relay.security;

import com.example.webhook_relay.ratelimit.IncomingRateLimiter;
import com.example.webhook_relay.ratelimit.IncomingRateLimiter.Operation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Rejects incoming requests that exceed operation-specific rate limits.
 */
public final class IncomingRateLimitFilter
        extends OncePerRequestFilter {

    private final IncomingRateLimiter rateLimiter;

    public IncomingRateLimitFilter(
            IncomingRateLimiter rateLimiter
    ) {
        this.rateLimiter = rateLimiter;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        Operation operation = resolveOperation(request);

        if (operation == null
                || rateLimiter.tryAcquire(operation)) {

            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(429);

        response.setHeader(
                "Retry-After",
                Long.toString(
                        rateLimiter.retryAfterSeconds(operation)
                )
        );

        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        response.getWriter().write(
                "{\"message\":\"Too many requests. "
                        + "Please try again later.\"}"
        );
    }

    private Operation resolveOperation(
            HttpServletRequest request
    ) {

        String method = request.getMethod();
        String path = request.getRequestURI()
                .substring(request.getContextPath().length());
        if ("POST".equals(method)) {

            if ("/endpoints".equals(path)) {
                return Operation.REGISTER_ENDPOINT;
            }

            if ("/events".equals(path)) {
                return Operation.PUBLISH_EVENT;
            }

            if ("/login".equals(path)) {
                return Operation.ADMIN_LOGIN;
            }

            if (path.matches(
                    "/(?:ui/)?deliveries/[^/]+/replay"
            )) {
                return Operation.REPLAY_DELIVERY;
            }
        }

        if ("GET".equals(method)) {

            if (path.equals("/deliveries")
                    || path.startsWith("/deliveries/")
                    || path.equals("/ui/deliveries")
                    || path.startsWith("/ui/deliveries/")
                    || path.startsWith("/endpoints/")) {

                return Operation.PUBLIC_READ;
            }
        }

        return null;
    }
}
