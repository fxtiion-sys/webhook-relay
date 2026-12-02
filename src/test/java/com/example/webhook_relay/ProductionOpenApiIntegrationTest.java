
package com.example.webhook_relay;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.junit.jupiter.params.provider.CsvSource;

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
class ProductionOpenApiIntegrationTest
        extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldExposeProductionOpenApiDocumentation() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title")
                        .value("Webhook Relay API"))
                .andExpect(jsonPath("$.paths.length()")
                        .value(6));
    }

    @Test
    void shouldDocumentAdminApiKeySecurityScheme() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.components.securitySchemes.adminApiKey.type"
                ).value("apiKey"))
                .andExpect(jsonPath(
                        "$.components.securitySchemes.adminApiKey.in"
                ).value("header"))
                .andExpect(jsonPath(
                        "$.components.securitySchemes.adminApiKey.name"
                ).value("X-Admin-Api-Key"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/endpoints",
            "/events",
            "/deliveries/{id}/replay"
    })
    void shouldRequireApiKeyForWriteOperations(String path)
            throws Exception {

        String operationPath =
                "$.paths['" + path + "'].post";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        operationPath + ".security[0].adminApiKey"
                ).isArray())
                .andExpect(jsonPath(
                        operationPath + ".responses['401']"
                ).exists())
                .andExpect(jsonPath(
                        operationPath + ".responses['403']"
                ).exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/endpoints/{id}",
            "/deliveries",
            "/deliveries/{id}"
    })
    void shouldKeepReadOperationsPublic(String path)
            throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.paths['" + path + "'].get.security"
                ).doesNotExist());
    }

    @Test
    void shouldNotRequireGlobalAuthentication() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.security").doesNotExist());
    }

    @Test
    void shouldServeSwaggerUiWithoutAuthentication() throws Exception {

        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        org.hamcrest.Matchers.containsString("Swagger UI")
                ));
    }

    @Test
    void shouldNotExposeAdminApiKeyInDocumentation() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        org.hamcrest.Matchers.not(
                                org.hamcrest.Matchers.containsString(
                                        "production-integration-test-admin-key"
                                )
                        )
                ));
    }


    @ParameterizedTest
    @CsvSource({
            "/endpoints, post",
            "/events, post",
            "/deliveries/{id}/replay, post",
            "/endpoints/{id}, get",
            "/deliveries, get",
            "/deliveries/{id}, get"
    })
    void shouldDocumentRateLimitResponse(
            String path,
            String method
    ) throws Exception {

        String responsePath =
                "$.paths['" + path + "']."
                        + method + ".responses['429']";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(responsePath).exists())
                .andExpect(jsonPath(
                        responsePath + ".description"
                ).value(
                        org.hamcrest.Matchers.containsString(
                                "Too many requests"
                        )
                ))
                .andExpect(jsonPath(
                        responsePath
                                + ".headers['Retry-After'].schema.type"
                ).value("integer"))
                .andExpect(jsonPath(
                        responsePath
                                + ".headers['Cache-Control']"
                ).exists())
                .andExpect(jsonPath(
                        responsePath
                                + ".content['application/json']"
                                + ".schema.properties.message.type"
                ).value("string"))
                .andExpect(jsonPath(
                        responsePath
                                + ".content['application/json']"
                                + ".example.message"
                ).value(
                        "Too many requests. Please try again later."
                ));
    }

    @ParameterizedTest
    @CsvSource({
            "/endpoints, post, 10 tokens per minute",
            "/events, post, 60 tokens per second",
            "/deliveries/{id}/replay, post, 10 tokens per minute",
            "/endpoints/{id}, get, 120 tokens per minute",
            "/deliveries, get, 120 tokens per minute",
            "/deliveries/{id}, get, 120 tokens per minute"
    })
    void shouldDocumentOperationSpecificRateLimit(
            String path,
            String method,
            String expectedLimit
    ) throws Exception {

        String descriptionPath =
                "$.paths['" + path + "']."
                        + method + ".description";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(descriptionPath).value(
                        org.hamcrest.Matchers.containsString(
                                expectedLimit
                        )
                ))
                .andExpect(jsonPath(descriptionPath).value(
                        org.hamcrest.Matchers.containsString(
                                "per application replica"
                        )
                ))
                .andExpect(jsonPath(descriptionPath).value(
                        org.hamcrest.Matchers.containsString(
                                "not global quotas"
                        )
                ));
    }

}
