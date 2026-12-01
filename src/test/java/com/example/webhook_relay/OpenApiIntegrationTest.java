package com.example.webhook_relay;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class OpenApiIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldExposeOpenApiDocumentation() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.info.title")
                        .value("Webhook Relay API"));
    }

    @Test
    void shouldDocumentAllPublicRestEndpoints() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths.length()").value(6))
                .andExpect(jsonPath("$.paths['/events'].post").exists())
                .andExpect(jsonPath("$.paths['/endpoints'].post").exists())
                .andExpect(jsonPath("$.paths['/endpoints/{id}'].get").exists())
                .andExpect(jsonPath("$.paths['/deliveries'].get").exists())
                .andExpect(jsonPath("$.paths['/deliveries/{id}'].get").exists())
                .andExpect(jsonPath("$.paths['/deliveries/{id}/replay'].post").exists());
    }

    @Test
    void shouldDocumentOptionalIdempotencyKeyHeader() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.paths['/events'].post.parameters[0].name"
                ).value("Idempotency-Key"))
                .andExpect(jsonPath(
                        "$.paths['/events'].post.parameters[0].in"
                ).value("header"))
                .andExpect(jsonPath(
                        "$.paths['/events'].post.parameters[0].required"
                ).value(false));
    }

    @Test
    void shouldDocumentEventRequestExample() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.components.schemas.CreateEventRequest.example.type"
                ).value("order.created"))
                .andExpect(jsonPath(
                        "$.components.schemas.CreateEventRequest.example.payload"
                ).exists());
    }

    @Test
    void shouldDocumentEventResponseCodes() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.paths['/events'].post.responses['202']"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/events'].post.responses['400']"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/events'].post.responses['409']"
                ).exists());
    }

    @Test
    void shouldDocumentReplayResponseCodes() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.paths['/deliveries/{id}/replay'].post.responses['202']"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/deliveries/{id}/replay'].post.responses['404']"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/deliveries/{id}/replay'].post.responses['409']"
                ).exists());
    }

    @Test
    void shouldHideInternalValidationProperty() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.components.schemas.CreateEndpointRequest.properties.url"
                ).exists())
                .andExpect(jsonPath(
                        "$.components.schemas.CreateEndpointRequest.properties.eventTypes"
                ).exists())
                .andExpect(jsonPath(
                        "$.components.schemas.CreateEndpointRequest.properties.validUrl"
                ).doesNotExist());
    }

    @Test
    void shouldServeSwaggerUi() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        org.hamcrest.Matchers.containsString("Swagger UI")
                ));
    }

    @Test
    void shouldDocumentSuccessfulResponseSchemas() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.paths['/events'].post.responses['202']"
                                + ".content['application/json'].schema"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/endpoints'].post.responses['201']"
                                + ".content['application/json'].schema"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/endpoints/{id}'].get.responses['200']"
                                + ".content['application/json'].schema"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/deliveries'].get.responses['200']"
                                + ".content['*/*'].schema"
                ).exists())
                .andExpect(jsonPath(
                        "$.paths['/deliveries/{id}'].get.responses['200']"
                                + ".content['application/json'].schema"
                ).exists());
    }
}