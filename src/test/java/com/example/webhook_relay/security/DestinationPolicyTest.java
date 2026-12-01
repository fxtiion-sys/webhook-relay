package com.example.webhook_relay.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DestinationPolicyTest {

    @Test
    void allowsExactDemoReceiverInProduction() {
        assertTrue(DestinationPolicy.isAllowed(
                "http://app:8080/mock-receiver",
                true
        ));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.com/webhooks",
            "http://localhost:8080",
            "http://127.0.0.1:8080",
            "http://postgres:5432",
            "http://app:8080/actuator/health",
            "http://app:8080/mock-receiver?delayMs=5000",
            "http://app:8080/mock-receiver?fail=500",
            "http://app:8080/mock-receiver/",
            "http://app:8080/mock-receiver#fragment",
            "http://app:8081/mock-receiver",
            "https://app:8080/mock-receiver",
            ""
    })
    void rejectsNonAllowlistedDestinationsInProduction(
            String url
    ) {
        assertFalse(DestinationPolicy.isAllowed(url, true));
    }

    @Test
    void rejectsNullDestinationInProduction() {
        assertFalse(DestinationPolicy.isAllowed(null, true));
    }

    @Test
    void preservesLocalExternalDestinationSupport() {
        assertTrue(DestinationPolicy.isAllowed(
                "https://example.com/webhooks",
                false
        ));
    }

    @Test
    void preservesLocalReceiverSimulationSupport() {
        assertTrue(DestinationPolicy.isAllowed(
                "http://localhost:8080/mock-receiver?fail=500",
                false
        ));
    }
}