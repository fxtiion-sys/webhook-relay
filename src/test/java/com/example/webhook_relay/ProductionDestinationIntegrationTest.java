
package com.example.webhook_relay;

import com.example.webhook_relay.dto.DeliveryResult;
import com.example.webhook_relay.repository.EndpointRepository;
import com.example.webhook_relay.service.DeliverySender;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@AutoConfigureMockMvc
@ActiveProfiles("prod")
@TestPropertySource(properties = {
        "server.port=0",
        "app.worker.enabled=false",
        "MOCK_RECEIVER_SECRET=production-integration-test-secret",
        "ADMIN_API_KEY=production-integration-test-admin-key",
        "ADMIN_PASSWORD=production-test-admin-password"
})
@Transactional
class ProductionDestinationIntegrationTest
        extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EndpointRepository endpointRepository;

    @Autowired
    private DeliverySender deliverySender;

    private static final String ADMIN_API_KEY =
            "production-integration-test-admin-key";

    private String endpointRequest(String url) {
        return """
                {
                    "url": "%s",
                    "eventTypes": ["order.created"]
                }
                """.formatted(url);
    }

    @Test
    void allowsRegistrationOfDemoReceiver() throws Exception {
        long before = endpointRepository.count();

        mockMvc.perform(post("/endpoints")
                        .header("X-Admin-Api-Key", ADMIN_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endpointRequest(
                                "http://app:8080/mock-receiver"
                        )))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
        ;

        assertEquals(before + 1, endpointRepository.count());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.com/webhook",
            "http://localhost:8080",
            "http://127.0.0.1:8080",
            "http://postgres:5432",
            "http://app:8080/actuator/health",
            "http://app:8080/mock-receiver?fail=500",
            "http://app:8080/mock-receiver?delayMs=3000"
    })
    void rejectsNonAllowlistedEndpointRegistration(
            String url
    ) throws Exception {
        long before = endpointRepository.count();

        mockMvc.perform(post("/endpoints")
                        .header("X-Admin-Api-Key", ADMIN_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endpointRequest(url)))
                .andExpect(status().isBadRequest());

        assertEquals(before, endpointRepository.count());
    }

    @Test
    void blocksDisallowedDestinationBeforeNetworkRequest()
            throws Exception {

        AtomicInteger receivedRequests = new AtomicInteger();

        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext("/webhook", exchange -> {
            receivedRequests.incrementAndGet();
            try {
                exchange.sendResponseHeaders(200, -1);
            } finally {
                exchange.close();
            }
        });

        server.start();

        try {
            String blockedUrl = "http://127.0.0.1:"
                    + server.getAddress().getPort()
                    + "/webhook";

            DeliveryResult result = deliverySender.send(
                    blockedUrl,
                    "{\"orderId\":123}",
                    Map.of("Content-Type", "application/json")
            );

            assertEquals(400, result.statusCode());
            assertEquals(
                    "Webhook destination is not allowed",
                    result.error()
            );
            assertEquals(0L, result.durationMs());
            assertEquals(0, receivedRequests.get());

        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsRegistrationWithoutAdminApiKey() throws Exception {
        long before = endpointRepository.count();

        mockMvc.perform(post("/endpoints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endpointRequest(
                                "http://app:8080/mock-receiver"
                        )))
                .andExpect(status().isUnauthorized());

        assertEquals(before, endpointRepository.count());
    }
    @Test
    void rejectsRegistrationWithInvalidAdminApiKey() throws Exception {
        long before = endpointRepository.count();

        mockMvc.perform(post("/endpoints")
                        .header("X-Admin-Api-Key", "invalid-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endpointRequest(
                                "http://app:8080/mock-receiver"
                        )))
                .andExpect(status().isUnauthorized());

        assertEquals(before, endpointRepository.count());
    }
    @Test
    void allowsAnonymousDeliveryQueries() throws Exception {
        mockMvc.perform(get("/deliveries"))
                .andExpect(status().isOk());
    }
}
