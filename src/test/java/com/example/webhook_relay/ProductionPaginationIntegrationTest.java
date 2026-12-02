
package com.example.webhook_relay;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class ProductionPaginationIntegrationTest
        extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest
    @CsvSource({
            "0, 1",
            "0, 100",
            "1000, 10",
            "1000, 100"
    })
    void shouldAcceptValidRestPagination(
            int page,
            int size
    ) throws Exception {

        mockMvc.perform(get("/deliveries")
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 10",
            "1001, 10",
            "999999, 10",
            "0, 0",
            "0, -1",
            "0, 101",
            "0, 1000000"
    })
    void shouldRejectInvalidRestPagination(
            int page,
            int size
    ) throws Exception {

        mockMvc.perform(get("/deliveries")
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size)))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({
            "0, 1",
            "0, 100",
            "1000, 10",
            "1000, 100"
    })
    void shouldAcceptValidUiPagination(
            int page,
            int size
    ) throws Exception {

        mockMvc.perform(get("/ui/deliveries")
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 10",
            "1001, 10",
            "999999, 10",
            "0, 0",
            "0, -1",
            "0, 101",
            "0, 1000000"
    })
    void shouldRejectInvalidUiPagination(
            int page,
            int size
    ) throws Exception {

        mockMvc.perform(get("/ui/deliveries")
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size)))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "invalid",
            "2147483648"
    })
    void shouldRejectMalformedPageParameter(
            String page
    ) throws Exception {

        mockMvc.perform(get("/deliveries")
                        .param("page", page))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/ui/deliveries")
                        .param("page", page))
                .andExpect(status().isBadRequest());
    }
}
