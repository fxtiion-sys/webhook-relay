# Webhook Relay

An asynchronous webhook delivery service built with Java 21, Spring Boot, and PostgreSQL, featuring reliable delivery, automatic retries, dead-letter handling, and an operations console.

Deployed on Microsoft Azure using Docker Compose, with two application replicas, Caddy HTTPS, and Prometheus monitoring.

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-blue)
![Docker](https://img.shields.io/badge/Docker-Compose-blue)
![CI](https://github.com/fxtiion-sys/webhook-relay/actions/workflows/ci.yml/badge.svg)
![License](https://img.shields.io/badge/License-MIT-green)

## Live Demo

| Resource | Link |
| --- | --- |
| Operations Console | [Open Demo](https://webhook-relay-prod.northcentralus.cloudapp.azure.com/ui/deliveries) |
| Interactive API Documentation | [Swagger UI](https://webhook-relay-prod.northcentralus.cloudapp.azure.com/swagger-ui/index.html) |

The public deployment provides read-only demonstration access. Protected write operations require administrator authentication.

Outbound webhook destinations are restricted to the internal demonstration receiver. The demo runs on a budget-limited cloud environment and may not always be available.

## Project Highlights

| Metric | Result |
| --- | --- |
| Automated tests | 291 passing tests |
| Azure benchmark | 1,200 events at 20 events/sec |
| Successful deliveries | 1,200 / 1,200 (100%) |
| Event ingestion latency (p95) | 260 ms |
| End-to-end delivery latency (p95) | 521 ms |
| Retries during benchmark | 0 |
| Dropped load-test iterations | 0 |
| Application replicas | 2 |
| Graceful replica shutdown test | 60 / 60 successful HTTP probes |

Results reflect controlled experiments on the deployed environment, not guaranteed production performance or maximum system capacity.

## Why Webhook Relay?

Direct webhook delivery couples event producers to receiver availability. Slow or unavailable receivers can delay requests, cause failures, and make recovery difficult.

Webhook Relay separates event ingestion from outbound delivery using a persistent PostgreSQL-backed queue.

The service accepts events, creates delivery jobs for matching endpoints, processes those jobs asynchronously, and records delivery outcomes for monitoring and recovery.

## Core Features

### Reliable Delivery

- Asynchronous, persistent delivery queue
- Transactional event ingestion and job creation
- Concurrent worker claiming with PostgreSQL SKIP LOCKED
- Lease-based worker crash recovery
- Exponential backoff with jitter
- Retryable and terminal failure classification
- Dead-letter handling and manual replay
- Event idempotency

### Security

- HMAC-SHA256 webhook signing
- Per-endpoint delivery rate limiting
- Production API-key authentication
- BCrypt-based administrator authentication
- Shared JDBC-backed browser sessions
- CSRF protection and secure session cookies
- Restricted outbound destinations
- Request body and pagination limits

### Observability and Operations

- Prometheus and Spring Boot Actuator metrics
- Structured worker logging
- Delivery status filtering and pagination
- Delivery detail and attempt history
- Administrator-only manual replay in production
- OpenAPI documentation and Swagger UI

### Deployment and Testing

- Multi-stage Docker build with a non-root runtime
- Two Spring Boot replicas on Azure
- HTTPS termination and round-robin routing through Caddy
- Flyway-managed database migrations
- Automated testing with JUnit and Testcontainers
- GitHub Actions CI
- k6 load testing and controlled failure-recovery experiments

## System Architecture

```mermaid
flowchart TD
    Producer["API Client / Event Producer"]
    Browser["Operations Console"]

    Producer -->|HTTPS| Caddy
    Browser -->|HTTPS| Caddy

    subgraph Azure["Azure VM - Docker Compose"]
        Caddy["Caddy Reverse Proxy"]
        App1["Spring Boot Replica 1<br/>REST API / UI / Worker"]
        App2["Spring Boot Replica 2<br/>REST API / UI / Worker"]
        DB[("PostgreSQL 17<br/>Queue / History / Sessions")]
        Prometheus["Prometheus"]

        Caddy -->|Round-robin| App1
        Caddy -->|Round-robin| App2

        App1 --> DB
        App2 --> DB

        Prometheus -.->|Metrics| App1
        Prometheus -.->|Metrics| App2
    end
```

Both application replicas share the same PostgreSQL database.

Workers claim eligible delivery jobs using row-level locking and persist leases before sending HTTP requests. Shared JDBC sessions allow browser authentication state to remain available across replicas.

The deployment demonstrates application-level replication on a single VM. It does not provide infrastructure-level high availability.

See [System Architecture](docs/architecture.md) for detailed component diagrams, database schema, concurrency behavior, and design decisions.

## Delivery Lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> IN_PROGRESS: Claim job
    IN_PROGRESS --> SUCCEEDED: Successful delivery
    IN_PROGRESS --> PENDING: Retry or rate-limit deferral
    IN_PROGRESS --> DEAD: Terminal failure or exhausted budget
    IN_PROGRESS --> IN_PROGRESS: Reclaim expired lease
    DEAD --> PENDING: Manual replay
    SUCCEEDED --> [*]
```

1. An event producer submits an event through the REST API.
2. The service persists the event and creates jobs for matching endpoints.
3. A worker claims eligible jobs and commits their leases.
4. The worker sends signed HTTP requests to the receivers.
5. Delivery outcomes and attempt history are persisted.
6. Retryable failures are rescheduled; terminal or exhausted deliveries become DEAD.
7. Authorized operators can manually replay DEAD deliveries.

The service uses at-least-once delivery semantics. Duplicate HTTP requests remain possible during failure recovery, so receivers should implement idempotent processing.

## Technology Stack

| Category | Technology |
| --- | --- |
| Language | Java 21 |
| Backend | Spring Boot 4.1.1 |
| Web | Spring MVC, Thymeleaf |
| Security | Spring Security, Spring Session JDBC |
| Database | PostgreSQL 17 |
| Persistence | Spring Data JPA, Spring JDBC |
| Database migrations | Flyway |
| Build | Gradle Wrapper |
| API documentation | OpenAPI, Swagger UI |
| Testing | JUnit, Testcontainers |
| Load testing | k6 |
| Monitoring | Micrometer, Prometheus, Actuator |
| Infrastructure | Docker Compose, Caddy, Microsoft Azure |
| CI | GitHub Actions |

## Quick Start

### Prerequisites

- Java 21
- Docker and Docker Compose
- Git

### 1. Clone the repository

```bash
git clone https://github.com/fxtiion-sys/webhook-relay.git
cd webhook-relay
```

### 2. Configure the local environment

```bash
cp .env.example .env
```

Configure the required local database credentials in the environment file.

Do not commit populated environment files or reuse production credentials.

### 3. Start PostgreSQL

```bash
docker compose up -d postgres
```

### 4. Start the application

```bash
set -a
source .env
set +a

./gradlew bootRun --args='--spring.profiles.active=local'
```

### 5. Explore the application

| Resource | Local URL |
| --- | --- |
| Operations Console | http://localhost:8080/ui/deliveries |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| Application health | http://localhost:8080/actuator/health |
| Prometheus metrics | http://localhost:8080/actuator/prometheus |

Run the end-to-end demonstration from another terminal:

```bash
bash scripts/demo.sh
```

See [Local Development](docs/local-development.md) for detailed setup, monitoring, and troubleshooting instructions.

## API Overview

| Method | Endpoint | Description |
| --- | --- | --- |
| POST | /endpoints | Register a webhook endpoint |
| GET | /endpoints/{id} | Retrieve endpoint details |
| POST | /events | Publish an event |
| GET | /deliveries | List and filter deliveries |
| GET | /deliveries/{id} | Retrieve delivery details |
| POST | /deliveries/{id}/replay | Replay a DEAD delivery |

The production deployment requires API-key authentication for protected REST operations.

See [API Reference](docs/api-reference.md) for request examples, response formats, and operations console usage.

## Database Design

```mermaid
erDiagram
    EVENTS ||--o{ DELIVERIES : generates
    ENDPOINTS ||--o{ DELIVERIES : receives
    DELIVERIES ||--o{ DELIVERY_ATTEMPTS : records
    SPRING_SESSION ||--o{ SPRING_SESSION_ATTRIBUTES : contains
```

The schema includes four core webhook tables and two Spring Session JDBC tables.

Database constraints enforce unique event idempotency keys when present, unique event-endpoint delivery pairs, valid delivery states, and unique attempt numbers within each delivery.

Partial indexes support due-job selection and expired-lease recovery.

## Performance and Reliability

The system has been evaluated using local and Azure-based load tests, receiver outage experiments, worker crash recovery tests, and application replica shutdown tests.

### Azure Load Test

| Configuration | Result |
| --- | --- |
| Infrastructure | Single Azure VM, 2 vCPUs, 4 GiB RAM |
| Application replicas | 2 |
| Event arrival rate | 20 events/sec |
| Test duration | 60 seconds |
| Successful deliveries | 1,200 / 1,200 |
| Event ingestion p95 | 260.05 ms |
| End-to-end delivery p95 | 520.59 ms |
| Retries | 0 |
| Dropped iterations | 0 |

Event ingestion latency measures the API request duration. End-to-end delivery latency measures the interval from event creation to successful delivery completion.

### Recovery Validation

- Receiver outage: queued deliveries recovered after receiver availability was restored.
- Worker crash: abandoned work was recovered after lease expiration.
- Graceful replica shutdown: all 60 external HTTP probes succeeded.
- Replica recovery: all 40 subsequent HTTP probes succeeded.
- Shared sessions: authentication continuity and session invalidation were validated across replicas.

These experiments demonstrate behavior under the tested conditions. They do not establish a production SLA or exactly-once delivery.

See the detailed experiment documentation:

- [Load Testing](docs/load-testing.md)
- [Receiver Outage Recovery](docs/receiver-outage.md)
- [Worker Crash Recovery](docs/worker-crash-recovery.md)

## Testing

The project includes 291 automated tests as of the production deployment checkpoint.

Run the test suite locally:

```bash
./gradlew test
```

Docker must be available for Testcontainers-based integration tests.

Test coverage includes:

- Event ingestion and idempotency
- Concurrent delivery claiming
- Retry policies and failure classification
- Lease expiration and worker recovery
- Delivery replay and attempt history
- Webhook signing and verification
- Rate limiting and destination restrictions
- Authentication and authorization
- Operations console and API behavior
- Database persistence and constraints

GitHub Actions provides continuous integration for repository changes.

## Design Decisions and Limitations

| Decision | Rationale | Trade-off |
| --- | --- | --- |
| PostgreSQL-backed queue | Atomic event and job creation without a separate broker | Database polling and contention |
| SKIP LOCKED | Concurrent worker claiming | PostgreSQL dependency |
| Lease-based recovery | Recover abandoned delivery jobs | Duplicate requests remain possible |
| Sequential batch processing | Simple worker execution model | Limited per-worker throughput |
| Per-instance rate limiting | Lightweight enforcement | No globally coordinated quota |
| Shared JDBC sessions | Session continuity across replicas | Additional database workload |
| Single-VM deployment | Lower infrastructure cost and complexity | Infrastructure single points of failure |

Future improvements may include bounded worker concurrency, adaptive polling, lease renewal, distributed rate limiting, and multi-host deployment.

See [System Architecture](docs/architecture.md) for the complete design discussion.

## Documentation

| Document | Description |
| --- | --- |
| [System Architecture](docs/architecture.md) | Component diagrams, delivery lifecycle, schema, and design trade-offs |
| [Production Deployment](docs/deployment.md) | Azure infrastructure, configuration, security, and operations |
| [Local Development](docs/local-development.md) | Setup, local execution, and monitoring |
| [API Reference](docs/api-reference.md) | REST API examples and operations console |
| [Load Testing](docs/load-testing.md) | Performance experiments and benchmark methodology |
| [Receiver Outage Recovery](docs/receiver-outage.md) | Receiver failure and retry recovery |
| [Worker Crash Recovery](docs/worker-crash-recovery.md) | Lease-based recovery experiment |
| [Signature Verification](docs/verify-signature.md) | HMAC signing and receiver verification |

## Releases

| Version | Milestone |
| --- | --- |
| v0.1 | Core asynchronous delivery pipeline |
| v0.2 | Reliability, retry, replay, idempotency, and signing |
| v0.3 | Observability, load testing, and recovery validation |

Subsequent development added the operations console, OpenAPI documentation, production authentication, and Azure deployment.

See [GitHub Releases](https://github.com/fxtiion-sys/webhook-relay/releases) for published versions.

## License

This project is licensed under the MIT License.

See [LICENSE](LICENSE) for details.
