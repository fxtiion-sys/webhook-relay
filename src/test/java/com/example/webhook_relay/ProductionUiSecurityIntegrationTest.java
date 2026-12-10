
package com.example.webhook_relay;

import com.example.webhook_relay.dto.DeliveryDetailResponse;
import com.example.webhook_relay.dto.DeliveryResponse;
import com.example.webhook_relay.service.DeliveryQueryService;
import com.example.webhook_relay.service.DeliveryReplayService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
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
class ProductionUiSecurityIntegrationTest
        extends PostgresIntegrationTest {

    private static final String BASE_URL = "/ui/deliveries";
    private static final String ADMIN_PASSWORD =
            "production-test-admin-password";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DeliveryQueryService deliveryQueryService;

    @MockitoBean
    private DeliveryReplayService deliveryReplayService;

    private DeliveryDetailResponse createDeadDelivery(UUID id) {

        Instant timestamp =
                Instant.parse("2026-12-01T12:00:00Z");

        DeliveryResponse delivery = new DeliveryResponse(
                id,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "DEAD",
                5,
                timestamp,
                503,
                "Service unavailable",
                timestamp,
                timestamp
        );

        return new DeliveryDetailResponse(delivery, List.of());
    }

    @Test
    void anonymousVisitorCanViewDeliveryDetail() throws Exception {

        UUID id = UUID.randomUUID();

        when(deliveryQueryService.getDeliveryById(id))
                .thenReturn(createDeadDelivery(id));

        mockMvc.perform(get(BASE_URL + "/" + id))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("Delivery Details")))
                .andExpect(content().string(
                        containsString("Admin login")))
                .andExpect(content().string(
                        not(containsString("Replay delivery"))));

        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void administratorCanSeeReplayButton() throws Exception {

        UUID id = UUID.randomUUID();

        when(deliveryQueryService.getDeliveryById(id))
                .thenReturn(createDeadDelivery(id));

        mockMvc.perform(get(BASE_URL + "/" + id)
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("Replay delivery")))
                .andExpect(content().string(
                        containsString("Logout")))
                .andExpect(content().string(
                        containsString("name=\"_csrf\"")))
                .andExpect(content().string(
                        not(containsString("Admin login"))));
    }

    @Test
    void anonymousReplayRequiresAuthentication() throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void nonAdminCannotReplayDelivery() throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay")
                        .with(user("viewer").roles("USER"))
                        .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void adminReplayWithoutCsrfIsRejected() throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void adminReplayWithInvalidCsrfIsRejected() throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void adminReplayWithValidCsrfSucceeds() throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(BASE_URL + "/" + id))
                .andExpect(flash().attribute(
                        "successMessage",
                        "Delivery has been queued for replay."
                ));

        verify(deliveryReplayService).replay(id);
    }

    @Test
    void loginPageIsPubliclyAccessible() throws Exception {

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());
    }

    @Test
    void validCredentialsAllowLogin() throws Exception {

        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", ADMIN_PASSWORD)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(BASE_URL));
    }

    @Test
    void invalidCredentialsRejectLogin() throws Exception {

        mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "incorrect-password")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void logoutWithoutCsrfIsRejected() throws Exception {

        mockMvc.perform(post("/logout")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedAdminCanLogout() throws Exception {

        mockMvc.perform(post("/logout")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(BASE_URL));
    }

    @Test
    void browserAuthenticationDoesNotAuthorizeRestMutation()
            throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/deliveries/" + id + "/replay")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void apiAdminCannotReplayThroughBrowserUi() throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay")
                        .with(user("api-admin").roles("API_ADMIN"))
                        .with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(deliveryReplayService);
    }
}
