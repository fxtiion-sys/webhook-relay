package com.example.webhook_relay.security;

/**
 * Restricts webhook destinations in the production demo environment.
 */
public final class DestinationPolicy {

    private static final String DEMO_RECEIVER_URL =
            "http://app:8080/mock-receiver";

    private DestinationPolicy() {
    }

    /**
     * Returns whether the destination is permitted by the active policy.
     */
    public static boolean isAllowed(
            String url,
            boolean restrictDestinations
    ) {
        if (!restrictDestinations) {
            return true;
        }

        return DEMO_RECEIVER_URL.equals(url);
    }
}