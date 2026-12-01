package com.example.webhook_relay.controller;

import com.example.webhook_relay.dto.CreateEndpointRequest;
import com.example.webhook_relay.dto.CreateEndpointResponse;
import com.example.webhook_relay.dto.EndpointResponse;
import com.example.webhook_relay.service.EndpointService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Content;
import com.example.webhook_relay.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@RestController
@RequestMapping("/endpoints")
@Tag(
        name = "Endpoints",
        description = "Register and retrieve webhook endpoints."
)
public class EndpointController {

    private final EndpointService endpointService;

    public EndpointController(EndpointService endpointService) {
        this.endpointService = endpointService;
    }

    @Operation(
            summary = "Register a webhook endpoint",
            description = "Registers an endpoint for webhook delivery."
    )
    @ApiResponse(
            responseCode = "201",
            description = "Endpoint successfully created.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(
                            implementation = CreateEndpointResponse.class
                    )
            )
    )

    @ApiResponse(
            responseCode = "400",
            description = "Invalid endpoint URL or event types.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateEndpointResponse createEndpoint(
            @Valid @RequestBody CreateEndpointRequest request
    ) {
        return endpointService.createEndpoint(request);
    }

    @Operation(
            summary = "Get a webhook endpoint",
            description = "Retrieves a registered endpoint by its UUID."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Endpoint successfully retrieved.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(
                            implementation = EndpointResponse.class
                    )
            )
    )

    @ApiResponse(
            responseCode = "404",
            description = "Webhook endpoint not found.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )

    @GetMapping("/{id}")
    public EndpointResponse getEndpoint(@PathVariable UUID id) {
        return endpointService.getEndpoint(id);
    }
}