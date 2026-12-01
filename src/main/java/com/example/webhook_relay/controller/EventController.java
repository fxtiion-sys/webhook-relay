package com.example.webhook_relay.controller;

import com.example.webhook_relay.dto.CreateEventRequest;
import com.example.webhook_relay.dto.CreateEventResponse;
import com.example.webhook_relay.service.EventService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.example.webhook_relay.dto.ErrorResponse;

@RestController
@RequestMapping("/events")
@Tag(
        name = "Events",
        description = "Publish events for asynchronous webhook delivery."
)
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @Operation(
            summary = "Publish an event",
            description = "Accepts an event for asynchronous webhook delivery. "
                    + "An optional Idempotency-Key prevents duplicate event creation. "
                    + "Reusing the same key with the same event type and payload "
                    + "returns the original event ID. "
                    + "Reusing the key with a different event type or payload "
                    + "causes an idempotency conflict."
    )
    @ApiResponse(
            responseCode = "202",
            description = "Event accepted for processing.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(
                            implementation = CreateEventResponse.class
                    )
            )
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event request or blank Idempotency-Key.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "409",
            description = "Idempotency-Key is already used for a different event.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )

    @PostMapping
    public ResponseEntity<CreateEventResponse> createEvent(
            @Valid @RequestBody CreateEventRequest request,
            @Parameter(
                    description = "Optional key used to prevent duplicate "
                            + "event creation when retrying a request.",
                    example = "order-created-12345",
                    required = false
            )
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey
    ) {
        CreateEventResponse response =
                eventService.createEvent(request, idempotencyKey);

        return ResponseEntity
                .status(HttpStatus.ACCEPTED)
                .body(response);
    }
}