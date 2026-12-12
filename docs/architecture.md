# System Architecture

## 1. Overview

Webhook Relay is an asynchronous webhook delivery service built with Java 21, Spring Boot, and PostgreSQL.

The system uses PostgreSQL as both a persistent event store and a database-backed work queue. Event ingestion and delivery job creation occur within a single database transaction, avoiding the need for a separate message broker.

## 2. Deployment Architecture

The deployed environment runs on a single Azure virtual machine using Docker Compose.

```mermaid
flowchart TD
    Producer[API Client / Event Producer]
    Browser[Browser / Operations Console]

    Producer -->|HTTPS| Caddy
    Browser -->|HTTPS| Caddy

    subgraph Azure["Azure VM - Docker Compose"]
        Caddy["Caddy Reverse Proxy"]

        subgraph App1["Spring Boot Replica 1"]
            API1["REST API / Thymeleaf"]
            Worker1["Delivery Worker"]
            Receiver1["Internal Mock Receiver"]
        end

        subgraph App2["Spring Boot Replica 2"]
            API2["REST API / Thymeleaf"]
            Worker2["Delivery Worker"]
            Receiver2["Internal Mock Receiver"]
        end

        DB[("PostgreSQL 17")]
        Prometheus["Prometheus"]

        Caddy -->|Round-robin| API1
        Caddy -->|Round-robin| API2

        API1 --> DB
        API2 --> DB
        Worker1 --> DB
        Worker2 --> DB

        Worker1 -->|Signed HTTP POST| Receiver1
        Worker1 -->|Signed HTTP POST| Receiver2
        Worker2 -->|Signed HTTP POST| Receiver1
        Worker2 -->|Signed HTTP POST| Receiver2

        Prometheus -.->|Metrics| API1
        Prometheus -.->|Metrics| API2
    end
```

### Infrastructure Components

| Component | Responsibility |
| --- | --- |
| Azure VM | Hosts the containerized deployment |
| Caddy | HTTPS termination, reverse proxy, round-robin routing, and request limits |
| Spring Boot replicas | REST APIs, operations console, authentication, and asynchronous delivery |
| PostgreSQL 17 | Persistent events, delivery queue, attempt history, and shared JDBC sessions |
| Prometheus | Internal metrics collection from both application replicas |

The production deployment uses two application replicas sharing one PostgreSQL database.

Caddy discovers application replicas through Docker DNS. Prometheus also uses DNS-based service discovery to collect metrics from both replicas.

The deployment demonstrates application-level replication, not infrastructure-level high availability.

## 3. Application Architecture

```mermaid
flowchart TD
    Client[API Client / Browser]
    Security[Security Filters]
    Controllers[REST and MVC Controllers]
    Services[Application Services]
    Worker[Scheduled Delivery Worker]
    Claim[Delivery Claim Service]
    Sender[Delivery Sender]
    Result[Delivery Result Service]
    Persistence[JPA / JDBC]
    DB[(PostgreSQL)]
    Receiver[Webhook Receiver]

    Client --> Security
    Security --> Controllers
    Controllers --> Services
    Services --> Persistence

    Worker --> Claim
    Worker --> Sender
    Worker --> Result

    Claim --> Persistence
    Result --> Persistence
    Persistence --> DB

    Sender -->|Signed HTTP POST| Receiver
    Receiver -->|HTTP response| Sender
```

### Application Responsibilities

| Layer | Components | Responsibility |
| --- | --- | --- |
| Controllers | EventController, EndpointController, DeliveryController, DeliveryUiController | Request handling, validation, and presentation |
| Services | EventService, EndpointService, DeliveryQueryService, DeliveryReplayService | Business logic and transaction coordination |
| Worker | DeliveryWorker | Scheduled asynchronous processing |
| Claiming | DeliveryClaimService | Concurrent job claiming and lease management |
| Sending | DeliverySender | Outbound HTTP delivery |
| Result processing | DeliveryResultService | Attempt recording and delivery state transitions |
| Persistence | Spring Data JPA and Spring JDBC | Database access |
| Security | SecurityConfig, AdminApiKeyFilter, DestinationPolicy | Authentication, authorization, and destination restrictions |
| Observability | DeliveryMetrics, PendingDeliveryMetricsUpdater | Delivery metrics and queue monitoring |

## 4. Delivery Lifecycle

```mermaid
sequenceDiagram
    participant P as Event Producer
    participant A as REST API
    participant D as PostgreSQL
    participant W as Delivery Worker
    participant R as Receiver

    P->>A: POST /events
    A->>D: Begin transaction
    A->>D: Insert event and matching delivery jobs
    A->>D: Commit transaction
    A-->>P: 202 Accepted

    loop Scheduled polling
        W->>D: Claim eligible jobs using SKIP LOCKED
        D-->>W: Jobs with committed leases

        alt Rate limit permits delivery
            W->>W: Generate HMAC signature
            W->>R: Signed HTTP POST
            R-->>W: HTTP response or transport failure

            W->>D: Validate claim ownership

            alt Successful response
                W->>D: Record attempt and mark SUCCEEDED
            else Retryable failure with remaining budget
                W->>D: Record attempt and schedule retry
            else Terminal failure or exhausted budget
                W->>D: Record attempt and mark DEAD
            end

        else Rate limit exceeded
            W->>D: Defer delivery
        end
    end
```

This diagram illustrates the normal path for a newly accepted event. Duplicate idempotent requests, validation failures, and expired-lease recovery are handled separately.

### Worker Configuration

| Setting | Current value |
| --- | --- |
| Scheduling | Fixed delay of 500 ms |
| Claim batch size | 10 |
| Lease duration | 30 seconds |
| Processing within a batch | Sequential |
| HTTP connection timeout | 2 seconds |
| HTTP read timeout | 2 seconds |
| HTTP redirects | Disabled |
| Maximum attempts per retry cycle | 5 |
| Base retry delay | 1 second |
| Maximum retry delay | 30 seconds |

The fixed delay is measured after the previous scheduled execution finishes. It is not a guarantee that polling occurs exactly every 500 milliseconds.

Claiming and result recording use separate transactions. The outbound HTTP request does not require holding the original claim transaction open.

### Delivery States

```mermaid
stateDiagram-v2
    [*] --> PENDING: Job created

    PENDING --> IN_PROGRESS: Worker claims job

    IN_PROGRESS --> SUCCEEDED: Successful delivery
    IN_PROGRESS --> PENDING: Retryable failure
    IN_PROGRESS --> PENDING: Rate-limit deferral
    IN_PROGRESS --> DEAD: Terminal failure or exhausted budget
    IN_PROGRESS --> IN_PROGRESS: Expired lease reclaimed

    DEAD --> PENDING: Manual replay

    SUCCEEDED --> [*]
```

Expired leases may be reclaimed when the remaining attempt budget permits. Exhausted deliveries can be moved to DEAD.

Manual replay preserves the delivery identity and previous attempt history. The attempt_base field supports retry accounting across replay cycles.

## 5. Database Schema

The database schema is managed through versioned Flyway migrations.

```mermaid
erDiagram
    EVENTS ||--o{ DELIVERIES : generates
    ENDPOINTS ||--o{ DELIVERIES : receives
    DELIVERIES ||--o{ DELIVERY_ATTEMPTS : records
    SPRING_SESSION ||--o{ SPRING_SESSION_ATTRIBUTES : contains

    EVENTS {
        uuid id PK
        text event_type
        jsonb payload
        text idempotency_key UK
        timestamptz created_at
    }

    ENDPOINTS {
        uuid id PK
        text url
        text secret
        text_array event_types
        boolean active
        integer rate_limit_per_sec
        timestamptz created_at
    }

    DELIVERIES {
        uuid id PK
        uuid event_id FK
        uuid endpoint_id FK
        text status
        integer attempt_count
        integer attempt_base
        timestamptz next_attempt_at
        timestamptz locked_until
        integer last_status_code
        text last_error
        timestamptz created_at
        timestamptz updated_at
    }

    DELIVERY_ATTEMPTS {
        uuid id PK
        uuid delivery_id FK
        integer attempt_no
        integer status_code
        text error
        bigint duration_ms
        timestamptz attempted_at
    }

    SPRING_SESSION {
        char36 primary_id PK
        char36 session_id UK
        bigint creation_time
        bigint last_access_time
        integer max_inactive_interval
        bigint expiry_time
        varchar principal_name
    }

    SPRING_SESSION_ATTRIBUTES {
        char36 session_primary_id PK,FK
        varchar attribute_name PK
        bytea attribute_bytes
    }
```

### Database Constraints

- Idempotency keys are unique when present.
- Each event-endpoint pair has at most one delivery job.
- Each delivery-attempt number pair is unique.
- Event payloads must be JSON objects.
- Delivery statuses are restricted to supported values.
- IN_PROGRESS deliveries must have a non-null lease; all other statuses must have a null lease.
- Delivery attempt counters and durations must be non-negative; individual attempt numbers must be positive.
- HTTP status codes must be between 100 and 599 when present.
- attempt_base must be between zero and attempt_count.
- Session attributes are deleted automatically when their parent session is deleted.

### Queue Indexes

| Index | Purpose |
| --- | --- |
| Partial index on next_attempt_at and id | Find due PENDING deliveries |
| Partial index on locked_until and id | Find expired IN_PROGRESS leases |
| Index on endpoint_id | Filter deliveries by endpoint |

Partial indexes exclude completed deliveries from active-job indexes. Their isolated performance contribution has not been benchmarked.

### Schema Migrations

| Migration | Purpose |
| --- | --- |
| V1 | Initial migration |
| V2 | Core webhook tables, constraints, and indexes |
| V3 | Replay attempt accounting |
| V4 | Spring Session JDBC tables |

Hibernate validates the schema rather than modifying it automatically.

## 6. Concurrency and Delivery Guarantees

### Concurrent Job Claiming

Workers use PostgreSQL row-level locking with FOR UPDATE SKIP LOCKED to claim eligible jobs without simultaneously acquiring the same row.

Claimed jobs receive a lease and are committed before HTTP delivery begins.

### Lease-Based Recovery

If a worker terminates before recording a result, the committed lease remains in PostgreSQL.

Another worker can reclaim the abandoned delivery after lease expiration, subject to the remaining attempt budget.

Ownership checks reject stale results from workers whose claims are no longer valid.

### At-Least-Once Delivery

A receiver may successfully process a webhook before the worker records its result.

If the worker terminates during that interval, the same delivery may be sent again.

The system therefore uses at-least-once delivery semantics rather than exactly-once external processing. Successful delivery is not guaranteed for terminal failures or exhausted retry budgets.

Receivers should implement idempotent processing using the delivery identifier.

See [Worker Crash Recovery](worker-crash-recovery.md) for the controlled process-level recovery experiment.

## 7. Security Architecture

The production deployment separates API authentication from browser authentication.

| Area | Implementation |
| --- | --- |
| REST write operations | Stateless API-key authentication |
| Browser administrator access | Session-based authentication |
| Password verification | BCrypt with strength 12 |
| Session persistence | Spring Session JDBC |
| Browser state-changing requests | CSRF protection |
| Production session cookies | Secure, HttpOnly, SameSite=Lax |
| Outbound webhook authentication | HMAC-SHA256 |
| Outbound destination policy | Restricted internal demo destinations |
| HTTP redirects | Disabled |
| Request body limit | 64 KiB at Caddy |
| Pagination | Page index 0-1000; page size 1-100 |
| Internal endpoints | Blocked at the public reverse proxy |

Read-only demonstration access is intentionally separated from protected write operations.

JDBC-backed sessions allow browser authentication state to be shared between application replicas.

Rate limiters operate within individual application instances. They do not enforce a globally coordinated quota across replicas.

The deployed environment is a restricted portfolio demonstration, not a general-purpose public webhook delivery platform.

See [Signature Verification](verify-signature.md) for the webhook signing protocol.

## 8. Observability

Prometheus discovers application replicas through Docker DNS and scrapes their internal Actuator metrics endpoints.

| Setting | Current value |
| --- | --- |
| Scrape interval | 15 seconds |
| DNS refresh interval | 5 seconds |
| Metrics endpoint | /actuator/prometheus |

Application metrics include delivery outcomes, HTTP attempt duration, successful end-to-end delivery latency, and pending delivery counts.

Delivery outcome counters and successful end-to-end latency measurements are recorded after transaction commit.

The pending-delivery gauge represents shared database state. It must not be summed across replicas observing the same database.

## 9. Design Decisions and Trade-offs

| Decision | Benefit | Trade-off |
| --- | --- | --- |
| PostgreSQL-backed queue | Atomic event ingestion and job creation without a separate broker | Polling overhead and database contention |
| SKIP LOCKED | Concurrent claiming without waiting on already locked rows | PostgreSQL-specific implementation |
| Lease-based recovery | Recovery from interrupted workers | Duplicate HTTP delivery remains possible |
| Sequential batch processing | Simpler execution and result handling | Limited per-worker throughput |
| Exponential backoff with full jitter | Reduces synchronized retry traffic | Delays recovery attempts |
| HMAC-SHA256 signing | Verifies request authenticity and integrity | Requires signing-secret management |
| Per-instance token buckets | Lightweight rate limiting | No globally coordinated quota |
| Shared JDBC sessions | Authentication continuity across replicas | Additional database storage and queries |
| Flyway migrations | Reproducible and versioned schema | Requires migration discipline |
| Single-VM deployment | Lower infrastructure cost and complexity | Infrastructure-level single points of failure |

The sender signs the serialized bytes actually transmitted over HTTP because PostgreSQL JSONB does not preserve the original JSON representation.

## 10. Current Limitations and Future Improvements

- The VM, PostgreSQL instance, and Caddy instance are single points of failure.
- Sequential HTTP processing limits per-worker throughput.
- Fixed-duration leases may become insufficient under slower or larger workloads.
- Rate limiting is not globally coordinated across replicas.
- The public deployment restricts outbound destinations to the internal demonstration receiver.
- Maximum sustainable throughput and production availability guarantees have not been established.
- Automated backup and restore procedures require further validation.
- Grafana dashboards and alerting rules are not currently implemented.

Potential improvements include bounded worker concurrency, adaptive polling, lease renewal, distributed rate limiting, and multi-host deployment.

These improvements are outside the current release scope.

## 11. Related Documentation

- [Load Testing and Performance Benchmarks](load-testing.md)
- [Receiver Outage and Recovery](receiver-outage.md)
- [Worker Crash Recovery](worker-crash-recovery.md)
- [Webhook Signature Verification](verify-signature.md)
