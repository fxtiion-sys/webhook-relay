
package com.example.webhook_relay.controller;

import com.example.webhook_relay.dto.DeliveryDetailResponse;
import com.example.webhook_relay.dto.DeliveryResponse;
import com.example.webhook_relay.service.DeliveryQueryService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import com.example.webhook_relay.service.DeliveryReplayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.example.webhook_relay.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import com.example.webhook_relay.validation.PaginationPolicy;

@RestController
@RequestMapping("/deliveries")
@Tag(
        name = "Deliveries",
        description = "Query, inspect, and replay webhook deliveries."
)
public class DeliveryController {

    private final DeliveryQueryService deliveryQueryService;
    private final DeliveryReplayService deliveryReplayService;

    public DeliveryController(
            DeliveryQueryService deliveryQueryService,
            DeliveryReplayService deliveryReplayService) {
        this.deliveryQueryService = deliveryQueryService;
        this.deliveryReplayService = deliveryReplayService;
    }

    @Operation(
            summary = "List webhook deliveries",
            description = "Returns paginated deliveries with optional status "
                    + "and endpoint filters, ordered by creation time "
                    + "and ID in descending order."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Deliveries successfully retrieved.",
            useReturnTypeSchema = true
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid delivery filter or pagination parameters.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )

    @GetMapping
    public ResponseEntity<Page<DeliveryResponse>> getDeliveries(
            @Parameter(
                    description = "Filter by delivery status.",
                    example = "SUCCEEDED"
            )
            @RequestParam(required = false) String status,

            @Parameter(
                    description = "Filter by endpoint UUID."
            )
            @RequestParam(required = false) UUID endpointId,

            @Parameter(
                    description = "Zero-based page index (0-1000).",
                    example = "0"
            )
            @RequestParam(defaultValue = "0") int page,

            @Parameter(
                    description = "Number of deliveries per page (1-100).",
                    example = "10"
            )
            @RequestParam(defaultValue = "10") int size
    ) {
        PaginationPolicy.validate(page, size);
        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt")
                        .and(Sort.by(Sort.Direction.DESC, "id"))
        );

        Page<DeliveryResponse> deliveries =
                deliveryQueryService.getDeliveries(
                        status,
                        endpointId,
                        pageable
                );

        return ResponseEntity.ok(deliveries);
    }

    @Operation(
            summary = "Get delivery details",
            description = "Retrieves delivery details and its attempt history."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Delivery details successfully retrieved.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(
                            implementation = DeliveryDetailResponse.class
                    )
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Delivery not found.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )

    @GetMapping("/{id}")
    public ResponseEntity<DeliveryDetailResponse> getDeliveryById(
            @PathVariable UUID id
    ) {
        DeliveryDetailResponse delivery =
                deliveryQueryService.getDeliveryById(id);

        return ResponseEntity.ok(delivery);
    }

    @Operation(
            summary = "Replay a dead-letter delivery",
            description = "Requeues a DEAD delivery for asynchronous delivery. "
                    + "Resets the retry budget while preserving previous "
                    + "delivery attempt history. "
                    + "Only deliveries in the DEAD state can be replayed."
    )
    @ApiResponse(
            responseCode = "202",
            description = "Delivery replay accepted.",
            content = @Content
    )
    @ApiResponse(
            responseCode = "404",
            description = "Delivery not found.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "409",
            description = "Only DEAD deliveries can be replayed.",
            content = @Content(
                    mediaType = "text/plain",
                    schema = @Schema(implementation = String.class)
            )
    )

    @PostMapping("/{id}/replay")
    public ResponseEntity<Void> replayDelivery(@PathVariable UUID id) {
        deliveryReplayService.replay(id);
        return ResponseEntity.accepted().build();
    }
}
