
package com.example.webhook_relay.ratelimit;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Applies bounded, operation-specific incoming request rate limits.
 * Each application instance maintains its own token buckets.
 */
public final class IncomingRateLimiter {

    public enum Operation {

        REGISTER_ENDPOINT(10, Duration.ofMinutes(1)),
        PUBLISH_EVENT(60, Duration.ofSeconds(1)),
        REPLAY_DELIVERY(10, Duration.ofMinutes(1)),
        ADMIN_LOGIN(5, Duration.ofMinutes(1)),
        PUBLIC_READ(120, Duration.ofMinutes(1));

        private final int capacity;
        private final long refillPeriodNanos;

        Operation(int capacity, Duration refillPeriod) {
            this.capacity = capacity;
            this.refillPeriodNanos = refillPeriod.toNanos();
        }
    }

    private final Map<Operation, TokenBucket> buckets =
            new EnumMap<>(Operation.class);

    private final LongSupplier nanoTimeSource;

    public IncomingRateLimiter() {
        this(System::nanoTime);
    }

    IncomingRateLimiter(LongSupplier nanoTimeSource) {

        this.nanoTimeSource = nanoTimeSource;

        long now = nanoTimeSource.getAsLong();

        for (Operation operation : Operation.values()) {
            buckets.put(
                    operation,
                    new TokenBucket(
                            operation.capacity,
                            operation.refillPeriodNanos,
                            now
                    )
            );
        }
    }

    public boolean tryAcquire(Operation operation) {
        return buckets.get(operation)
                .tryAcquire(nanoTimeSource.getAsLong());
    }

    public long retryAfterSeconds(Operation operation) {

        return Math.max(
                1L,
                (long) Math.ceil(
                        operation.refillPeriodNanos
                                / (double) operation.capacity
                                / 1_000_000_000.0
                )
        );
    }

    private static final class TokenBucket {

        private final int capacity;
        private final long refillPeriodNanos;

        private double tokens;
        private long lastRefillNanos;

        private TokenBucket(
                int capacity,
                long refillPeriodNanos,
                long nowNanos
        ) {
            this.capacity = capacity;
            this.refillPeriodNanos = refillPeriodNanos;
            this.tokens = capacity;
            this.lastRefillNanos = nowNanos;
        }

        private synchronized boolean tryAcquire(long nowNanos) {

            long elapsedNanos = nowNanos - lastRefillNanos;

            if (elapsedNanos > 0) {

                double refillAmount =
                        elapsedNanos
                                / (double) refillPeriodNanos
                                * capacity;

                tokens = Math.min(
                        capacity,
                        tokens + refillAmount
                );

                lastRefillNanos = nowNanos;
            }

            if (tokens < 1.0) {
                return false;
            }

            tokens -= 1.0;

            return true;
        }
    }
}
