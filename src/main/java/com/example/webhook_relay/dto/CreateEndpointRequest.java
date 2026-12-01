package com.example.webhook_relay.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.net.URI;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Request to register a webhook endpoint.")
public record CreateEndpointRequest(

        @Schema(
                description = "HTTP or HTTPS URL that receives webhook deliveries.",
                example = "https://example.com/webhooks"
        )
        @NotBlank(message = "URL is required")
        String url,

        @Schema(
                description = "Event types subscribed to by this endpoint.",
                example = "[\"order.created\", \"order.updated\"]"
        )
        @NotEmpty(message = "At least one event type is required")
        List<@NotBlank(message = "Event type cannot be blank") String> eventTypes

) {

        @Schema(hidden = true)
        @AssertTrue(message = "URL must be a valid HTTP or HTTPS URL")
        public boolean isValidUrl() {

                if (url == null || url.isBlank()) {
                        return true;
                }

                try {
                        URI uri = URI.create(url);

                        String scheme = uri.getScheme();

                        return ("http".equalsIgnoreCase(scheme)
                                || "https".equalsIgnoreCase(scheme))
                                && uri.getHost() != null
                                && !uri.getHost().isBlank()
                                && uri.getRawUserInfo() == null
                                && uri.getRawFragment() == null;

                } catch (IllegalArgumentException e) {
                        return false;
                }
        }
}