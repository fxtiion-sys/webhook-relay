package com.example.webhook_relay.security;

import com.example.webhook_relay.ratelimit.IncomingRateLimiter;
import com.example.webhook_relay.ratelimit.IncomingRateLimiter.Operation;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Rejects incoming requests that exceed operation-specific rate limits.
 * Uses Spring Security path matching to classify incoming requests.
 */
public final class IncomingRateLimitFilter
        extends OncePerRequestFilter {

    private static final PathPatternRequestMatcher.Builder PATHS =
            PathPatternRequestMatcher.withDefaults();

    private static final RequestMatcher REGISTER_ENDPOINT =
            PATHS.matcher(HttpMethod.POST, "/endpoints");

    private static final RequestMatcher PUBLISH_EVENT =
            PATHS.matcher(HttpMethod.POST, "/events");

    private static final RequestMatcher ADMIN_LOGIN =
            PATHS.matcher(HttpMethod.POST, "/login");

    private static final List<RequestMatcher> REPLAY_REQUESTS =
            List.of(
                    PATHS.matcher(
                            HttpMethod.POST,
                            "/deliveries/{id}/replay"
                    ),
                    PATHS.matcher(
                            HttpMethod.POST,
                            "/ui/deliveries/{id}/replay"
                    )
            );

    private static final List<RequestMatcher> PUBLIC_READ_REQUESTS =
            List.of(
                    PATHS.matcher(
                            HttpMethod.GET,
                            "/deliveries"
                    ),
                    PATHS.matcher(
                            HttpMethod.GET,
                            "/deliveries/**"
                    ),
                    PATHS.matcher(
                            HttpMethod.GET,
                            "/endpoints/**"
                    ),
                    PATHS.matcher(
                            HttpMethod.GET,
                            "/ui/deliveries"
                    ),
                    PATHS.matcher(
                            HttpMethod.GET,
                            "/ui/deliveries/**"
                    ),
                    PATHS.matcher(
                            HttpMethod.HEAD,
                            "/ui/deliveries"
                    ),
                    PATHS.matcher(
                            HttpMethod.HEAD,
                            "/ui/deliveries/**"
                    )
            );

    public enum Scope {
        LOGIN_ONLY,
        NON_LOGIN
    }

    private final IncomingRateLimiter rateLimiter;
    private final Scope scope;

    public IncomingRateLimitFilter(
            IncomingRateLimiter rateLimiter,
            Scope scope
    ) {
        this.rateLimiter = rateLimiter;
        this.scope = scope;
    }

    @Override
    protected boolean shouldNotFilter(
            HttpServletRequest request
    ) {
        Operation operation = resolveOperation(request);

        if (operation == null) {
            return true;
        }

        return switch (scope) {
            case LOGIN_ONLY ->
                    operation != Operation.ADMIN_LOGIN;

            case NON_LOGIN ->
                    operation == Operation.ADMIN_LOGIN;
        };
    }
    @Override
    protected String getAlreadyFilteredAttributeName() {
        return getClass().getName()
                + "."
                + scope.name()
                + ".FILTERED";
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

        if (REGISTER_ENDPOINT.matches(request)) {
            return Operation.REGISTER_ENDPOINT;
        }

        if (PUBLISH_EVENT.matches(request)) {
            return Operation.PUBLISH_EVENT;
        }

        if (ADMIN_LOGIN.matches(request)) {
            return Operation.ADMIN_LOGIN;
        }

        if (matchesAny(REPLAY_REQUESTS, request)) {
            return Operation.REPLAY_DELIVERY;
        }

        if (matchesAny(PUBLIC_READ_REQUESTS, request)) {
            return Operation.PUBLIC_READ;
        }

        return null;
    }

    private static boolean matchesAny(
            List<RequestMatcher> matchers,
            HttpServletRequest request
    ) {
        return matchers.stream()
                .anyMatch(matcher -> matcher.matches(request));
    }
}