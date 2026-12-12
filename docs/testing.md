# Testing and Reliability

## Overview

Webhook Relay uses automated tests and controlled runtime experiments to validate delivery behavior, database integrity, security, concurrency, and failure recovery.

The production deployment checkpoint passed 291 automated tests.

## Testing Strategy

| Test category | Purpose |
| --- | --- |
| Unit testing | Validate individual components and business rules |
| Database integration testing | Verify PostgreSQL behavior, constraints, and persistence |
| HTTP integration testing | Validate request handling and outbound webhook behavior |
| Concurrency testing | Verify worker coordination and delivery ownership |
| Security testing | Validate authentication, authorization, signing, and destination restrictions |
| API and UI testing | Verify REST endpoints, OpenAPI documentation, and operations console behavior |
| Runtime experiments | Evaluate load handling, outage recovery, and replica behavior |

JUnit and Testcontainers are used for automated testing. PostgreSQL-backed integration tests exercise database-specific behavior that cannot be adequately represented by an in-memory database alone.

## Automated Test Coverage

### Event Processing and Persistence

Representative test classes:

- EventIntegrationTest
- EventIdempotencyIntegrationTest
- EventTransactionIntegrationTest
- PostgresIntegrationTest
- RepositoryIntegrationTest
- SchemaIntegrityTest

These tests cover event ingestion, transactional persistence, idempotency, repository behavior, and database constraints.

### Delivery Processing and Concurrency

Representative test classes:

- DeliveryWorkerIntegrationTest
- DeliverySenderTest
- DeliveryQueryIntegrationTest
- DeliveryReplayIntegrationTest
- DeliveryRetryHttpIntegrationTest
- FailureClassifierTest
- RetryPolicyTest

These tests cover asynchronous delivery processing, retry decisions, delivery queries, manual replay, and worker coordination.

### Rate Limiting and Webhook Security

Representative test classes:

- IncomingRateLimiterTest
- TokenBucketRateLimiterTest
- DeliveryRateLimitIntegrationTest
- DeliveryRateLimitHttpIntegrationTest
- DeliverySignatureHttpIntegrationTest
- WebhookSignerTest
- WebhookSignatureVerifierTest
- DestinationPolicyTest

These tests cover rate-limit behavior, request signing, signature verification, and outbound destination policies.

### Production Security and API Behavior

Representative test classes:

- ProductionDestinationIntegrationTest
- ProductionMockReceiverHttpIntegrationTest
- ProductionOpenApiIntegrationTest
- ProductionPaginationIntegrationTest
- ProductionRateLimitIntegrationTest
- ProductionUiSecurityIntegrationTest
- PaginationPolicyTest
- OpenApiIntegrationTest
- DeliveryUiControllerTest

These tests cover production-specific restrictions, API contracts, pagination, and operations console security.

### Observability and Recovery

Representative test classes:

- DeliveryMetricsTest
- ReceiverOutageIntegrationTest

Additional runtime experiments validate recovery behavior under controlled receiver and worker failures.

## Reliability Experiments

| Scenario | Observed result |
| --- | --- |
| Receiver outage and restoration | 10/10 queued events successfully delivered after recovery |
| Worker process termination | Abandoned delivery recovered after lease expiration |
| Graceful application replica shutdown | 60/60 successful external HTTP probes |
| Application replica restoration | 40/40 successful external HTTP probes |
| Shared browser sessions | Authentication continuity verified across replicas |
| Session invalidation | Logout behavior verified across replicas |

### Receiver Outage

A controlled receiver outage was introduced while events continued to enter the delivery queue.

After the receiver was restored, all ten test events were successfully delivered.

See [Receiver Outage Recovery](receiver-outage.md) for the experiment procedure and limitations.

### Worker Crash Recovery

A worker was terminated before its delivery result could be persisted.

The delivery remained recoverable through its database-backed lease. Another worker reclaimed the abandoned work after lease expiration.

The experiment also demonstrated that duplicate outbound HTTP requests are possible during failure recovery. Receiver-side idempotency remains necessary.

See [Worker Crash Recovery](worker-crash-recovery.md) for detailed database and receiver evidence.

### Replica Availability

The Azure deployment was evaluated during graceful shutdown and restoration of an application replica.

All external HTTP probes succeeded during the observed test windows. Shared JDBC sessions also allowed authentication state to remain available across replicas.

These results demonstrate application-level behavior under the tested conditions, not infrastructure-level high availability.

## Performance Validation

The Azure dual-replica load test produced the following results:

| Metric | Result |
| --- | ---: |
| Target arrival rate | 20 events/sec |
| Duration | 60 seconds |
| Successful deliveries | 1,200/1,200 |
| Publish request p95 | 260.05 ms |
| End-to-end delivery p95 | 520.59 ms |
| Retries | 0 |
| Dropped iterations | 0 |

See [Load Testing and Performance Benchmarks](load-testing.md) for complete local and Azure experiment results.

## Running Automated Tests

Prerequisites:

- Java 21
- Docker running and accessible to Testcontainers

Run the complete test suite from the repository root:

```bash
./gradlew test
```

Run the application build:

```bash
./gradlew build
```

Gradle generates an HTML test report at:

`build/reports/tests/test/index.html`

Machine-readable test results are generated under:

`build/test-results/test/`

## Continuous Integration

GitHub Actions provides automated build and test checks for repository changes.

The workflow is defined in:

[CI workflow](../.github/workflows/ci.yml)

## Limitations

Automated tests and controlled runtime experiments provide evidence for the scenarios exercised.

They do not establish:

- Exactly-once webhook delivery.
- Guaranteed delivery success for permanently unavailable receivers.
- Infrastructure-level high availability.
- Maximum sustainable throughput.
- Reliability under every possible network or infrastructure failure.

The deployment uses bounded retries and lease-based recovery. Duplicate delivery attempts remain possible, and receivers should implement idempotent processing.
