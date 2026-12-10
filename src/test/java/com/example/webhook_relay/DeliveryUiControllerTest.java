
package com.example.webhook_relay;

import com.example.webhook_relay.controller.DeliveryUiController;
import com.example.webhook_relay.dto.DeliveryResponse;
import com.example.webhook_relay.service.DeliveryQueryService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.webhook_relay.dto.DeliveryDetailResponse;
import com.example.webhook_relay.dto.DeliveryAttemptResponse;
import com.example.webhook_relay.service.DeliveryReplayService;
import com.example.webhook_relay.exception.DeliveryReplayConflictException;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.NoSuchElementException;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@WebMvcTest(DeliveryUiController.class)
class DeliveryUiControllerTest {

    private static final String BASE_URL = "/ui/deliveries";

    private static final Sort EXPECTED_SORT =
            Sort.by(Sort.Direction.DESC, "createdAt")
                    .and(Sort.by(Sort.Direction.DESC, "id"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DeliveryQueryService deliveryQueryService;

    @MockitoBean
    private DeliveryReplayService deliveryReplayService;

    @BeforeEach
    void setUp() {
        when(deliveryQueryService.getDeliveries(
                nullable(String.class),
                nullable(UUID.class),
                any(Pageable.class)
        )).thenAnswer(invocation -> {
            Pageable pageable = invocation.getArgument(2);
            return Page.empty(pageable);
        });
    }

    @Test
    void shouldRenderDeliveryHistoryWithDefaultParameters()
            throws Exception {

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(view().name("deliveries/list"))
                .andExpect(model().attributeExists("deliveries"))
                .andExpect(model().attribute("selectedStatus", "ALL"))
                .andExpect(model().attribute("pageSize", 10))
                .andExpect(model().attribute(
                        "statuses",
                        List.of(
                                "PENDING",
                                "IN_PROGRESS",
                                "SUCCEEDED",
                                "DEAD"
                        )
                ))
                .andExpect(content().string(
                        containsString("Delivery History")
                ));

        verify(deliveryQueryService).getDeliveries(
                isNull(),
                isNull(),
                eq(PageRequest.of(0, 10, EXPECTED_SORT))
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALL", "all", "", "   "})
    void shouldTreatAllAndBlankStatusAsUnfiltered(String status)
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("status", status))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                        "selectedStatus", "ALL"
                ));

        verify(deliveryQueryService).getDeliveries(
                isNull(),
                isNull(),
                any(Pageable.class)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PENDING",
            "IN_PROGRESS",
            "SUCCEEDED",
            "DEAD"
    })
    void shouldSupportAllValidStatusFilters(String status)
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("status", status))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                        "selectedStatus", status
                ));

        verify(deliveryQueryService).getDeliveries(
                eq(status),
                isNull(),
                any(Pageable.class)
        );
    }

    @Test
    void shouldNormalizeLowercaseStatus()
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("status", " dead "))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                        "selectedStatus", "DEAD"
                ));

        verify(deliveryQueryService).getDeliveries(
                eq("DEAD"),
                isNull(),
                any(Pageable.class)
        );
    }

    @Test
    void shouldPreserveFiltersAndPagination()
            throws Exception {

        UUID endpointId = UUID.randomUUID();

        mockMvc.perform(get(BASE_URL)
                        .param("status", "SUCCEEDED")
                        .param("endpointId", endpointId.toString())
                        .param("page", "2")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                        "selectedStatus", "SUCCEEDED"
                ))
                .andExpect(model().attribute(
                        "endpointId", endpointId
                ))
                .andExpect(model().attribute("pageSize", 20));

        verify(deliveryQueryService).getDeliveries(
                eq("SUCCEEDED"),
                eq(endpointId),
                eq(PageRequest.of(2, 20, EXPECTED_SORT))
        );
    }

    @Test
    void shouldRejectInvalidStatus()
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("status", "FAILED"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryQueryService);
    }

    @Test
    void shouldRejectNegativePage()
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("page", "-1"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryQueryService);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 101})
    void shouldRejectInvalidPageSize(int size)
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("size", String.valueOf(size)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryQueryService);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void shouldAcceptValidPageSizeBoundaries(int size)
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("size", String.valueOf(size)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("pageSize", size));

        verify(deliveryQueryService).getDeliveries(
                isNull(),
                isNull(),
                eq(PageRequest.of(0, size, EXPECTED_SORT))
        );
    }

    @Test
    void shouldRejectInvalidEndpointId()
            throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("endpointId", "invalid-uuid"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryQueryService);
    }

    @Test
    void shouldRenderEmptyState()
            throws Exception {

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("No deliveries found")
                ))
                .andExpect(content().string(
                        containsString("Reset filters")
                ));
    }


    @Test
    void shouldHandleOutOfRangePage() throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("page", "100"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("No deliveries found")
                ));

        verify(deliveryQueryService).getDeliveries(
                isNull(),
                isNull(),
                eq(PageRequest.of(100, 10, EXPECTED_SORT))
        );
    }

    @Test
    void shouldAcceptMaximumPageIndex() throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("page", "1000"))
                .andExpect(status().isOk());

        verify(deliveryQueryService).getDeliveries(
                isNull(),
                isNull(),
                eq(PageRequest.of(1000, 10, EXPECTED_SORT))
        );
    }

    @Test
    void shouldRejectPageAboveMaximum() throws Exception {

        mockMvc.perform(get(BASE_URL)
                        .param("page", "1001"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryQueryService);
    }


    @Test
    void shouldRenderDeliveryData()
            throws Exception {

        UUID deliveryId = UUID.randomUUID();
        UUID endpointId = UUID.randomUUID();

        Instant timestamp =
                Instant.parse("2026-11-24T21:20:44Z");

        DeliveryResponse delivery = new DeliveryResponse(
                deliveryId,
                UUID.randomUUID(),
                endpointId,
                "SUCCEEDED",
                2,
                timestamp,
                200,
                null,
                timestamp,
                timestamp
        );

        Pageable pageable =
                PageRequest.of(0, 10, EXPECTED_SORT);

        Page<DeliveryResponse> result =
                new PageImpl<>(
                        List.of(delivery),
                        pageable,
                        1
                );

        when(deliveryQueryService.getDeliveries(
                isNull(),
                isNull(),
                eq(pageable)
        )).thenReturn(result);

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                        "deliveries", result
                ))
                .andExpect(content().string(
                        containsString(deliveryId.toString())
                ))
                .andExpect(content().string(
                        containsString(endpointId.toString())
                ))
                .andExpect(content().string(
                        containsString("status-succeeded")
                ))
                .andExpect(content().string(
                        containsString("2026-11-24 21:20:44")
                ))
                .andExpect(content().string(
                        containsString(BASE_URL + "/" + deliveryId)
                ));
    }

    @Test
    void shouldRenderPaginationLinksWithActiveFilters()
            throws Exception {

        UUID endpointId = UUID.randomUUID();

        Instant timestamp =
                Instant.parse("2026-11-24T21:20:44Z");

        DeliveryResponse delivery = new DeliveryResponse(
                UUID.randomUUID(),
                UUID.randomUUID(),
                endpointId,
                "DEAD",
                5,
                timestamp,
                503,
                "Service unavailable",
                timestamp,
                timestamp
        );

        Pageable pageable =
                PageRequest.of(1, 1, EXPECTED_SORT);

        Page<DeliveryResponse> result =
                new PageImpl<>(
                        List.of(delivery),
                        pageable,
                        3
                );

        when(deliveryQueryService.getDeliveries(
                eq("DEAD"),
                eq(endpointId),
                eq(pageable)
        )).thenReturn(result);

        mockMvc.perform(get(BASE_URL)
                        .param("status", "DEAD")
                        .param("endpointId", endpointId.toString())
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("Page 2 of 3")
                ))
                .andExpect(content().string(
                        containsString("status=DEAD")
                ))
                .andExpect(content().string(
                        containsString("endpointId=" + endpointId)
                ))
                .andExpect(content().string(
                        containsString("page=0")
                ))
                .andExpect(content().string(
                        containsString("page=2")
                ))
                .andExpect(content().string(
                        containsString("size=1")
                ));
    }
    // Add detail test fixture
    private DeliveryDetailResponse createDetail(
            UUID deliveryId,
            String status,
            List<DeliveryAttemptResponse> attempts
    ) {
        Instant timestamp =
                Instant.parse("2026-11-24T21:20:44Z");

        boolean dead = "DEAD".equals(status);
        boolean succeeded = "SUCCEEDED".equals(status);

        DeliveryResponse delivery = new DeliveryResponse(
                deliveryId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                status,
                attempts.size(),
                timestamp,
                dead ? Integer.valueOf(503)
                        : succeeded ? Integer.valueOf(200) : null,
                dead ? "Service unavailable" : null,
                timestamp,
                timestamp
        );

        return new DeliveryDetailResponse(delivery, attempts);
    }

    // Detail page tests
    @Test
    void shouldRenderDeliveryDetailAndAttemptHistory()
            throws Exception {

        UUID id = UUID.randomUUID();

        DeliveryAttemptResponse attempt =
                new DeliveryAttemptResponse(
                        UUID.randomUUID(),
                        1,
                        503,
                        "Service unavailable",
                        125L,
                        Instant.parse("2026-11-24T21:20:44Z")
                );

        DeliveryDetailResponse detail =
                createDetail(id, "DEAD", List.of(attempt));

        when(deliveryQueryService.getDeliveryById(id))
                .thenReturn(detail);

        mockMvc.perform(get(BASE_URL + "/" + id))
                .andExpect(status().isOk())
                .andExpect(view().name("deliveries/detail"))
                .andExpect(model().attribute("detail", detail))
                .andExpect(content().string(
                        containsString("Delivery Details")))
                .andExpect(content().string(
                        containsString(id.toString())))
                .andExpect(content().string(
                        containsString("Attempt History")))
                .andExpect(content().string(
                        containsString("Service unavailable")))
                .andExpect(content().string(
                        containsString("503")))
                .andExpect(content().string(
                        containsString("125")))
                .andExpect(content().string(
                        containsString("Replay delivery")))
                .andExpect(content().string(
                        containsString(BASE_URL + "/" + id + "/replay")));

        verify(deliveryQueryService).getDeliveryById(id);
        verifyNoInteractions(deliveryReplayService);
    }

    //Replay tests
    @Test
    void shouldRenderEmptyAttemptHistory()
            throws Exception {

        UUID id = UUID.randomUUID();

        when(deliveryQueryService.getDeliveryById(id))
                .thenReturn(createDetail(id, "PENDING", List.of()));

        mockMvc.perform(get(BASE_URL + "/" + id))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        containsString("No recorded attempts")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PENDING",
            "IN_PROGRESS",
            "SUCCEEDED"
    })
    void shouldHideReplayButtonForNonDeadDeliveries(String status)
            throws Exception {

        UUID id = UUID.randomUUID();

        when(deliveryQueryService.getDeliveryById(id))
                .thenReturn(createDetail(id, status, List.of()));

        mockMvc.perform(get(BASE_URL + "/" + id))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        not(containsString("Replay delivery"))));
    }

    @Test
    void shouldReturnNotFoundForUnknownDelivery()
            throws Exception {

        UUID id = UUID.randomUUID();

        when(deliveryQueryService.getDeliveryById(id))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Delivery not found"
                ));

        mockMvc.perform(get(BASE_URL + "/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRejectInvalidDeliveryId()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/invalid-uuid"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryQueryService);
        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void shouldReplayDeadDeliveryAndRedirect()
            throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(BASE_URL + "/" + id))
                .andExpect(flash().attribute(
                        "successMessage",
                        "Delivery has been queued for replay."
                ));

        verify(deliveryReplayService).replay(id);
    }

    @Test
    void shouldHandleReplayConflict()
            throws Exception {

        UUID id = UUID.randomUUID();

        doThrow(new DeliveryReplayConflictException(
                "Only DEAD deliveries can be replayed"
        )).when(deliveryReplayService).replay(id);

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(BASE_URL + "/" + id))
                .andExpect(flash().attribute(
                        "errorMessage",
                        "Only DEAD deliveries can be replayed."
                ));

        verify(deliveryReplayService).replay(id);
    }

    @Test
    void shouldReturnNotFoundWhenReplayingUnknownDelivery()
            throws Exception {

        UUID id = UUID.randomUUID();

        doThrow(new NoSuchElementException(
                "Delivery not found"
        )).when(deliveryReplayService).replay(id);

        mockMvc.perform(post(BASE_URL + "/" + id + "/replay"))
                .andExpect(status().isNotFound());

        verify(deliveryReplayService).replay(id);
    }

    @Test
    void shouldRejectInvalidReplayId()
            throws Exception {

        mockMvc.perform(post(BASE_URL + "/invalid-uuid/replay"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(deliveryReplayService);
    }

    @Test
    void shouldNotAllowReplayThroughGetRequest()
            throws Exception {

        UUID id = UUID.randomUUID();

        mockMvc.perform(get(BASE_URL + "/" + id + "/replay"))
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(deliveryReplayService);
    }
}
