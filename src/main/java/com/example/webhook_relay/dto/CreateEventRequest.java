package com.example.webhook_relay.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

@Schema(
        description = "Request to publish a webhook event.",
        example = """
                {
                  "type": "order.created",
                  "payload": {
                    "orderId": "12345",
                    "amount": 49.99,
                    "currency": "CAD"
                  }
                }
                """
)
public record CreateEventRequest(

        @Schema(
                description = "Type of event being published.",
                example = "order.created"
        )
        @NotBlank
        String type,

        @Schema(
                description = "JSON payload associated with the event."
        )
        @NotNull
        JsonNode payload

) {}