package com.example.webhook_relay.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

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
}