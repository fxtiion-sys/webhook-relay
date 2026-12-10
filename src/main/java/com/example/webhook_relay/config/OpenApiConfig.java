package com.example.webhook_relay.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.util.Map;

@Configuration
public class OpenApiConfig {

    private static final String ADMIN_API_KEY_SCHEME = "adminApiKey";
    private static final String ADMIN_API_KEY_HEADER = "X-Admin-Api-Key";

    private static final String PUBLIC_READ_LIMIT =
            "Shared public-read token bucket: "
                    + "120 tokens per minute per application replica. "
                    + "Shared with Operations UI read requests.";

    private static final String RATE_LIMIT_SCOPE =
            " Limits use token buckets with burst capacity "
                    + "and are enforced independently by each application replica. "
                    + "They are not global quotas or strict rolling-window limits.";

    @Bean
    public OpenAPI webhookRelayOpenAPI() {

        return new OpenAPI()
                .info(new Info()
                        .title("Webhook Relay API")
                        .description(
                                "A reliable asynchronous webhook delivery service "
                                        + "with automatic retries, dead-letter handling, "
                                        + "event idempotency, HMAC-SHA256 signing, "
                                        + "rate limiting, and manual delivery replay."
                        )
                        .version("v0.3"));
    }

    @Bean
    @Profile("prod")
    public OpenApiCustomizer productionSecurityCustomizer() {

        return openApi -> {

            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }

            openApi.getComponents().addSecuritySchemes(
                    ADMIN_API_KEY_SCHEME,
                    new SecurityScheme()
                            .type(SecurityScheme.Type.APIKEY)
                            .in(SecurityScheme.In.HEADER)
                            .name(ADMIN_API_KEY_HEADER)
                            .description(
                                    "Administrator API key required for "
                                            + "production write operations."
                            )
            );

            protectPostOperation(openApi, "/endpoints");
            protectPostOperation(openApi, "/events");
            protectPostOperation(openApi, "/deliveries/{id}/replay");

            documentRateLimit(
                    openApi,
                    "/endpoints",
                    "POST",
                    "Endpoint registration: "
                            + "10 tokens per minute per application replica."
            );

            documentRateLimit(
                    openApi,
                    "/events",
                    "POST",
                    "Event publishing: "
                            + "60 tokens per second per application replica."
            );

            documentRateLimit(
                    openApi,
                    "/deliveries/{id}/replay",
                    "POST",
                    "Delivery replay: "
                            + "10 tokens per minute per application replica, "
                            + "shared with Operations UI replay requests."
            );

            documentRateLimit(
                    openApi,
                    "/endpoints/{id}",
                    "GET",
                    PUBLIC_READ_LIMIT
            );

            documentRateLimit(
                    openApi,
                    "/deliveries",
                    "GET",
                    PUBLIC_READ_LIMIT
            );

            documentRateLimit(
                    openApi,
                    "/deliveries/{id}",
                    "GET",
                    PUBLIC_READ_LIMIT
            );
        };
    }

    private void protectPostOperation(OpenAPI openApi, String path) {

        if (openApi.getPaths() == null
                || openApi.getPaths().get(path) == null) {
            return;
        }

        Operation operation = openApi.getPaths()
                .get(path)
                .getPost();

        if (operation == null) {
            return;
        }

        operation.addSecurityItem(
                new SecurityRequirement()
                        .addList(ADMIN_API_KEY_SCHEME)
        );

        operation.getResponses().addApiResponse(
                "401",
                new ApiResponse()
                        .description(
                                "Missing or invalid administrator API key."
                        )
        );

        operation.getResponses().addApiResponse(
                "403",
                new ApiResponse()
                        .description("Insufficient permissions.")
        );
    }

    private void documentRateLimit(
            OpenAPI openApi,
            String path,
            String method,
            String limitDescription
    ) {

        if (openApi.getPaths() == null
                || openApi.getPaths().get(path) == null) {
            return;
        }

        Operation operation = switch (method) {
            case "GET" -> openApi.getPaths().get(path).getGet();
            case "POST" -> openApi.getPaths().get(path).getPost();
            default -> throw new IllegalArgumentException(
                    "Unsupported HTTP method: " + method
            );
        };

        if (operation == null) {
            return;
        }

        String existingDescription = operation.getDescription();

        String rateLimitDescription =
                "**Production rate limit:** "
                        + limitDescription
                        + RATE_LIMIT_SCOPE;

        operation.setDescription(
                existingDescription == null
                        || existingDescription.isBlank()
                        ? rateLimitDescription
                        : existingDescription
                          + "\n\n"
                          + rateLimitDescription
        );

        operation.getResponses().addApiResponse(
                "429",
                createRateLimitResponse()
        );
    }

    private ApiResponse createRateLimitResponse() {

        ObjectSchema errorSchema = new ObjectSchema();

        errorSchema.addProperty(
                "message",
                new StringSchema()
        );

        errorSchema.addRequiredItem("message");

        return new ApiResponse()
                .description(
                        "Too many requests. "
                                + "The operation's token bucket is exhausted."
                )
                .addHeaderObject(
                        "Retry-After",
                        new Header()
                                .description(
                                        "Suggested waiting time in seconds "
                                                + "before retrying the request. "
                                                + "A successful retry is not guaranteed."
                                )
                                .schema(new IntegerSchema())
                )
                .addHeaderObject(
                        "Cache-Control",
                        new Header()
                                .description(
                                        "Rate-limit responses must not be cached."
                                )
                                .schema(
                                        new StringSchema()
                                                .example("no-store")
                                )
                )
                .content(
                        new Content().addMediaType(
                                "application/json",
                                new MediaType()
                                        .schema(errorSchema)
                                        .example(
                                                Map.of(
                                                        "message",
                                                        "Too many requests. "
                                                                + "Please try again later."
                                                )
                                        )
                        )
                );
    }
}
