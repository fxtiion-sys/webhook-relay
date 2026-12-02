package com.example.webhook_relay;

import com.example.webhook_relay.ratelimit.IncomingRateLimiter;
import com.example.webhook_relay.ratelimit.IncomingRateLimiter.Operation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
@ActiveProfiles("prod")
@TestPropertySource(properties = {
        "server.port=0",
        "app.worker.enabled=false",
        "MOCK_RECEIVER_SECRET=production-integration-test-secret",
        "ADMIN_API_KEY=production-integration-test-admin-key",
        "ADMIN_USERNAME=admin",
        "ADMIN_PASSWORD=production-test-admin-password",
        "SESSION_COOKIE_SECURE=false"
})
class ProductionRateLimitIntegrationTest
        extends PostgresIntegrationTest {

    private static final String ADMIN_API_KEY =
            "production-integration-test-admin-key";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IncomingRateLimiter rateLimiter;

    @BeforeEach
    void setUpRateLimiter() {

        when(rateLimiter.tryAcquire(any(Operation.class)))
                .thenReturn(true);

        when(rateLimiter.retryAfterSeconds(any(Operation.class)))
                .thenReturn(1L);
    }

    @Test
    void shouldAllowPublicReadWithinQuota()
            throws Exception {

        mockMvc.perform(get("/deliveries"))
                .andExpect(status().isOk());

        verify(rateLimiter)
                .tryAcquire(Operation.PUBLIC_READ);
    }

    @Test
    void shouldRejectPublicReadWhenQuotaExhausted()
            throws Exception {

        when(rateLimiter.tryAcquire(Operation.PUBLIC_READ))
                .thenReturn(false);

        mockMvc.perform(get("/deliveries"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(
                        "Retry-After", "1"
                ))
                .andExpect(header().string(
                        "Cache-Control", "no-store"
                ))
                .andExpect(jsonPath("$.message").value(
                        "Too many requests. Please try again later."
                ));
    }

    @Test
    void shouldRejectUiReadWhenQuotaExhausted()
            throws Exception {

        when(rateLimiter.tryAcquire(Operation.PUBLIC_READ))
                .thenReturn(false);

        mockMvc.perform(get("/ui/deliveries"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void shouldRejectEndpointRegistrationWhenQuotaExhausted()
            throws Exception {

        when(rateLimiter.tryAcquire(
                Operation.REGISTER_ENDPOINT
        )).thenReturn(false);

        when(rateLimiter.retryAfterSeconds(
                Operation.REGISTER_ENDPOINT
        )).thenReturn(6L);

        mockMvc.perform(post("/endpoints")
                        .header(
                                "X-Admin-Api-Key",
                                ADMIN_API_KEY
                        )
                        .contentType("application/json")
                        .content("""
                                {
                                  "url": "http://app:8080/mock-receiver",
                                  "eventTypes": ["order.created"]
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(
                        "Retry-After", "6"
                ));
    }

    @Test
    void shouldRejectEventPublishingWhenQuotaExhausted()
            throws Exception {

        when(rateLimiter.tryAcquire(Operation.PUBLISH_EVENT))
                .thenReturn(false);

        mockMvc.perform(post("/events")
                        .header(
                                "X-Admin-Api-Key",
                                ADMIN_API_KEY
                        )
                        .contentType("application/json")
                        .content("""
                                {
                                  "type": "security.rate-limit-test",
                                  "payload": {"message": "test"}
                                }
                                """))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void shouldRejectReplayWhenQuotaExhausted()
            throws Exception {

        when(rateLimiter.tryAcquire(Operation.REPLAY_DELIVERY))
                .thenReturn(false);

        mockMvc.perform(post(
                        "/deliveries/"
                                + "00000000-0000-0000-0000-000000000001"
                                + "/replay"
                ).header(
                        "X-Admin-Api-Key",
                        ADMIN_API_KEY
                ))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void shouldRejectMissingApiKeyBeforeRateLimiting()
            throws Exception {

        mockMvc.perform(post("/events")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        verify(rateLimiter, never())
                .tryAcquire(Operation.PUBLISH_EVENT);
    }

    @Test
    void shouldRejectInvalidApiKeyBeforeRateLimiting()
            throws Exception {

        mockMvc.perform(post("/events")
                        .header(
                                "X-Admin-Api-Key",
                                "invalid-key"
                        )
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        verify(rateLimiter, never())
                .tryAcquire(Operation.PUBLISH_EVENT);
    }

    @Test
    void shouldRejectLoginWhenQuotaExhausted()
            throws Exception {

        when(rateLimiter.tryAcquire(Operation.ADMIN_LOGIN))
                .thenReturn(false);

        when(rateLimiter.retryAfterSeconds(Operation.ADMIN_LOGIN))
                .thenReturn(12L);

        mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("username", "admin")
                        .param(
                                "password",
                                "production-test-admin-password"
                        ))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(
                        "Retry-After", "12"
                ));
    }

    @Test
    void shouldAllowLoginWithinQuota()
            throws Exception {

        mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("username", "admin")
                        .param(
                                "password",
                                "production-test-admin-password"
                        ))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/deliveries"));

        verify(rateLimiter)
                .tryAcquire(Operation.ADMIN_LOGIN);
    }

    @Test
    void shouldNotConsumeLoginQuotaWithoutCsrfToken()
            throws Exception {

        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "test"))
                .andExpect(status().isForbidden());

        verify(rateLimiter, never())
                .tryAcquire(Operation.ADMIN_LOGIN);
    }

    @Test
    void shouldKeepOperationLimitsIndependent()
            throws Exception {

        when(rateLimiter.tryAcquire(Operation.ADMIN_LOGIN))
                .thenReturn(false);

        mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("username", "admin")
                        .param("password", "test"))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(get("/deliveries"))
                .andExpect(status().isOk());
    }

    @Test
    void shouldNotRateLimitInternalHealthEndpoint()
            throws Exception {

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        verify(rateLimiter, never())
                .tryAcquire(any(Operation.class));
    }
}
