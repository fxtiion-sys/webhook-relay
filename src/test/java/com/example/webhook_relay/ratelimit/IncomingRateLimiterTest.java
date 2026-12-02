package com.example.webhook_relay.ratelimit;

import com.example.webhook_relay.ratelimit.IncomingRateLimiter.Operation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class IncomingRateLimiterTest {

    private AtomicLong clock;
    private IncomingRateLimiter limiter;

    @BeforeEach
    void setUp() {

        clock = new AtomicLong(0);

        limiter = new IncomingRateLimiter(clock::get);
    }

    @Test
    void shouldAllowRequestsWithinCapacity() {

        for (int i = 0; i < 5; i++) {
            assertTrue(
                    limiter.tryAcquire(Operation.ADMIN_LOGIN)
            );
        }
    }

    @Test
    void shouldRejectRequestsAfterCapacityIsExhausted() {

        consume(Operation.ADMIN_LOGIN, 5);

        assertFalse(
                limiter.tryAcquire(Operation.ADMIN_LOGIN)
        );
    }

    @Test
    void shouldRefillTokensOverTime() {

        consume(Operation.ADMIN_LOGIN, 5);

        clock.addAndGet(
                Duration.ofSeconds(12).toNanos()
        );

        assertTrue(
                limiter.tryAcquire(Operation.ADMIN_LOGIN)
        );

        assertFalse(
                limiter.tryAcquire(Operation.ADMIN_LOGIN)
        );
    }

    @Test
    void shouldNotRefillBeyondCapacity() {

        clock.addAndGet(
                Duration.ofHours(1).toNanos()
        );

        consume(Operation.ADMIN_LOGIN, 5);

        assertFalse(
                limiter.tryAcquire(Operation.ADMIN_LOGIN)
        );
    }

    @Test
    void shouldKeepOperationBucketsIndependent() {

        consume(Operation.ADMIN_LOGIN, 5);

        assertFalse(
                limiter.tryAcquire(Operation.ADMIN_LOGIN)
        );

        assertTrue(
                limiter.tryAcquire(Operation.PUBLISH_EVENT)
        );

        assertTrue(
                limiter.tryAcquire(Operation.PUBLIC_READ)
        );
    }

    @Test
    void shouldAllowSixtyPublishRequests() {

        consume(Operation.PUBLISH_EVENT, 60);

        assertFalse(
                limiter.tryAcquire(Operation.PUBLISH_EVENT)
        );
    }

    @Test
    void shouldRefillPublishBucketAfterOneSecond() {

        consume(Operation.PUBLISH_EVENT, 60);

        clock.addAndGet(
                Duration.ofSeconds(1).toNanos()
        );

        consume(Operation.PUBLISH_EVENT, 60);

        assertFalse(
                limiter.tryAcquire(Operation.PUBLISH_EVENT)
        );
    }

    @Test
    void shouldReturnRetryAfterSeconds() {

        assertEquals(
                12L,
                limiter.retryAfterSeconds(Operation.ADMIN_LOGIN)
        );

        assertEquals(
                1L,
                limiter.retryAfterSeconds(Operation.PUBLISH_EVENT)
        );
    }

    @Test
    void shouldEnforceCapacityUnderConcurrentAccess() {

        long accepted = IntStream.range(0, 200)
                .parallel()
                .filter(i -> limiter.tryAcquire(
                        Operation.PUBLISH_EVENT
                ))
                .count();

        assertEquals(60L, accepted);
    }

    private void consume(
            Operation operation,
            int count
    ) {

        for (int i = 0; i < count; i++) {
            assertTrue(limiter.tryAcquire(operation));
        }
    }
}
