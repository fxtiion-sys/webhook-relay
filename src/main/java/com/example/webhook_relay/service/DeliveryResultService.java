
package com.example.webhook_relay.service;

import com.example.webhook_relay.dto.DeliveryResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.example.webhook_relay.retry.DeliveryOutcome;
import com.example.webhook_relay.retry.FailureClassifier;
import com.example.webhook_relay.retry.RetryPolicy;

import java.time.Duration;

import com.example.webhook_relay.metrics.DeliveryMetrics;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class DeliveryResultService {

    private final JdbcTemplate jdbcTemplate;
    private final RetryPolicy retryPolicy;
    private final FailureClassifier failureClassifier;
    private final DeliveryMetrics deliveryMetrics;

    public DeliveryResultService(
            JdbcTemplate jdbcTemplate,
            RetryPolicy retryPolicy,
            DeliveryMetrics deliveryMetrics
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.retryPolicy = retryPolicy;
        this.failureClassifier = new FailureClassifier();
        this.deliveryMetrics = deliveryMetrics;
    }

    @Transactional
    public boolean saveResult(
            UUID deliveryId,
            int attemptNo,
            Instant lockedUntil,
            DeliveryResult result
    ) {
        Integer statusCode = result.statusCode();

        Integer attemptBase = jdbcTemplate.queryForObject(
                """
                SELECT attempt_base
                FROM deliveries
                WHERE id = ?
                """,
                Integer.class,
                deliveryId
        );

        if (attemptBase == null) {
            throw new IllegalStateException("Delivery not found: " + deliveryId);
        }

        int cycleAttemptNo = attemptNo - attemptBase;

        DeliveryOutcome outcome = failureClassifier.classify(result);

        String newStatus;
        Duration retryDelay = null;

        if (outcome == DeliveryOutcome.SUCCESS) {
            newStatus = "SUCCEEDED";
        } else if (outcome == DeliveryOutcome.PERMANENT_FAILURE
                || cycleAttemptNo >= retryPolicy.maxAttempts()) {
            newStatus = "DEAD";
        } else {
            newStatus = "PENDING";
            retryDelay = retryPolicy.nextDelay(attemptNo);
        }

        String sql = """
            UPDATE deliveries
            SET status = ?,
                locked_until = NULL,
                last_status_code = ?,
                last_error = ?,
                next_attempt_at = CASE
                    WHEN ? = 'PENDING'
                    THEN now() + (? * interval '1 millisecond')
                    ELSE next_attempt_at
                END,
                updated_at = now()
            WHERE id = ?
              AND status = 'IN_PROGRESS'
              AND attempt_count = ?
              AND locked_until = ?
              AND attempt_base = ?
            """;

        Long retryDelayMillis = retryDelay == null
                ? null
                : retryDelay.toMillis();

        int updated = jdbcTemplate.update(
                sql,
                newStatus,
                statusCode,
                result.error(),
                newStatus,
                retryDelayMillis,
                deliveryId,
                attemptNo,
                Timestamp.from(lockedUntil),
                attemptBase
        );

        if (updated == 0) {
            return false;
        }

        String attemptSql = """
            INSERT INTO delivery_attempts (
                id,
                delivery_id,
                attempt_no,
                status_code,
                error,
                duration_ms,
                attempted_at
            )
            VALUES (?, ?, ?, ?, ?, ?, now())
            """;

        jdbcTemplate.update(
                attemptSql,
                UUID.randomUUID(),
                deliveryId,
                attemptNo,
                statusCode,
                result.error(),
                result.durationMs()
        );

        DeliveryMetrics.Result metricResult = switch (newStatus) {
            case "SUCCEEDED" -> DeliveryMetrics.Result.SUCCESS;
            case "PENDING" -> DeliveryMetrics.Result.RETRY;
            case "DEAD" -> DeliveryMetrics.Result.DEAD;
            default -> throw new IllegalStateException(
                    "Unexpected delivery status: " + newStatus
            );
        };


        Duration e2eLatency;

        if (metricResult == DeliveryMetrics.Result.SUCCESS) {

            e2eLatency = jdbcTemplate.queryForObject(
                    """
                    SELECT e.created_at, d.updated_at
                    FROM events e
                    JOIN deliveries d ON d.event_id = e.id
                    WHERE d.id = ?
                    """,
                    (rs, rowNum) -> Duration.between(
                            rs.getTimestamp("created_at").toInstant(),
                            rs.getTimestamp("updated_at").toInstant()
                    ),
                    deliveryId
            );

            if (e2eLatency == null) {
                throw new IllegalStateException(
                        "Delivery latency missing for delivery: "
                                + deliveryId
                );
            }

        } else {
            e2eLatency = null;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        deliveryMetrics.recordCommittedResult(metricResult);

                        if (e2eLatency != null) {
                            deliveryMetrics.recordE2eLatency(e2eLatency);
                        }
                    }
                }
        );

        return true;

    }

    @Transactional
    public boolean deferRateLimitedDelivery(
            UUID deliveryId,
            int attemptNo,
            Instant lockedUntil,
            Duration delay
    ) {
        if (delay == null || delay.isNegative() || delay.isZero()) {
            throw new IllegalArgumentException("Delay must be positive");
        }

        String sql = """
        UPDATE deliveries
        SET status = 'PENDING',
            attempt_count = attempt_count - 1,
            locked_until = NULL,
            next_attempt_at = now() + (? * interval '1 millisecond'),
            updated_at = now()
        WHERE id = ?
          AND status = 'IN_PROGRESS'
          AND attempt_count = ?
          AND locked_until = ?
          AND attempt_count > attempt_base
        """;

        int updated = jdbcTemplate.update(
                sql,
                delay.toMillis(),
                deliveryId,
                attemptNo,
                Timestamp.from(lockedUntil)
        );

        return updated == 1;
    }

}
