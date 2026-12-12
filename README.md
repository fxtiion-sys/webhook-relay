# Webhook Relay

An asynchronous webhook delivery service that decouples event producers from receiver availability through a persistent PostgreSQL-backed queue. Built with Java 21 and Spring Boot, it supports automatic retries, failure recovery, and delivery monitoring.

Deployed on Microsoft Azure using Docker Compose, with two application replicas, Caddy HTTPS, and Prometheus monitoring.

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-blue)
![Docker](https://img.shields.io/badge/Docker-Compose-blue)
![CI](https://github.com/fxtiion-sys/webhook-relay/actions/workflows/ci.yml/badge.svg)
![License](https://img.shields.io/badge/License-MIT-green)

## Live Demo

**[Operations Console](https://webhook-relay-prod.northcentralus.cloudapp.azure.com/ui/deliveries) · [Swagger API Documentation](https://webhook-relay-prod.northcentralus.cloudapp.azure.com/swagger-ui/index.html)**

The hosted demo provides read-only access to delivery history and API documentation. Write operations require administrator authentication, and outbound destinations are restricted to the internal demonstration receiver.

Demo availability may vary.

![Webhook Relay Operations Console demo](docs/assets/demo.gif)

*Delivery monitoring, status filtering, pagination, and attempt history.*

## Project Highlights

| Metric | Result |
| --- | --- |
| Automated tests | **291 passing** |
| Azure load test | **1,200 / 1,200 successful deliveries** |
| End-to-end delivery latency | **521 ms p95** |
| Graceful replica shutdown | **60 / 60 successful HTTP probes** |

Benchmark results were measured at 20 events/sec over 60 seconds with two application replicas on Azure.

## Core Features

- **Asynchronous delivery:** Persistent PostgreSQL queue with transactional event ingestion and delivery job creation.
- **Concurrent workers:** Row-level locking with SKIP LOCKED and lease-based crash recovery.
- **Failure handling:** Exponential backoff with jitter, dead-letter handling, and manual replay.
- **Idempotency and signing:** Event deduplication, HMAC-SHA256 signatures, and per-endpoint rate limiting.
- **Operations console:** Delivery filtering, pagination, attempt history, and replay controls.
- **Security:** API-key authentication, administrator sessions, CSRF protection, and restricted outbound destinations.
- **Observability:** Prometheus metrics, structured logging, and delivery latency tracking.
- **Deployment:** Containerized application replicas, Caddy HTTPS, shared JDBC sessions, and GitHub Actions CI.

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

        Receiver["Internal Demo Receiver<br/>Hosted by application replicas"]
        App1 -->|Signed HTTP POST| Receiver
        App2 -->|Signed HTTP POST| Receiver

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

Delivery attempts may be repeated during failure recovery. Receivers should process delivery identifiers idempotently. Retries are bounded, and successful delivery is not guaranteed for terminal failures.

## Technology Stack

| Category | Technologies |
| --- | --- |
| Backend | Java 21, Spring Boot 4.1.1, Spring MVC, Thymeleaf |
| Security | Spring Security, Spring Session JDBC |
| Database | PostgreSQL 17, Spring Data JPA, JDBC, Flyway |
| API | REST, OpenAPI, Swagger UI |
| Testing | JUnit, Testcontainers, k6 |
| Observability | Micrometer, Prometheus, Actuator |
| Infrastructure | Docker Compose, Caddy, Microsoft Azure |
| Build and CI | Gradle, GitHub Actions |

## Quick Start

### Prerequisites

- Java 21
- Docker and Docker Compose
- Git
- curl and jq for the demo script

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
docker compose ps
```

Wait until PostgreSQL reports healthy.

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
| Event publish request latency (p95) | 260.05 ms |
| End-to-end delivery p95 | 520.59 ms |
| Retries | 0 |
| Dropped iterations | 0 |

Event publish request latency measures the client-observed API request duration. End-to-end delivery latency measures the interval from event creation to successful delivery completion.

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

The production deployment checkpoint passed 291 automated tests, covering delivery processing, database constraints, concurrency, recovery, authentication, signing, and API behavior.

```bash
./gradlew test
```

Docker is required for Testcontainers-based integration tests. GitHub Actions runs continuous integration checks for repository changes.

## Design Trade-offs

| Decision | Rationale |
| --- | --- |
| PostgreSQL-backed queue | Atomic event and job creation without a separate message broker |
| Row locking and leases | Concurrent processing and recovery from interrupted workers |
| Shared JDBC sessions | Authentication continuity across application replicas |
| Single-VM deployment | Lower infrastructure cost and operational complexity |

The current deployment has infrastructure-level single points of failure. Sequential worker processing limits throughput, and rate limiting is not globally coordinated across replicas.

See [System Architecture](docs/architecture.md) for detailed design decisions, limitations, and potential improvements.

## Documentation

| Document | Description |
| --- | --- |
| [System Architecture](docs/architecture.md) | Component diagrams, delivery lifecycle, schema, and design trade-offs |
| [Production Deployment](docs/deployment.md) | Azure infrastructure, configuration, security, and operations |
| [Local Development](docs/local-development.md) | Setup, local execution, and monitoring |
| [API Reference](docs/api-reference.md) | REST API examples and operations console |
| [Load Testing](docs/load-testing.md) | Performance experiments and benchmark methodology |
| [Testing and Reliability](docs/testing.md) | Automated tests and failure-recovery validation |
| [Receiver Outage Recovery](docs/receiver-outage.md) | Receiver failure and retry recovery |
| [Worker Crash Recovery](docs/worker-crash-recovery.md) | Lease-based recovery experiment |
| [Signature Verification](docs/verify-signature.md) | HMAC signing and receiver verification |

## Releases

Version history and release notes are available on [GitHub Releases](https://github.com/fxtiion-sys/webhook-relay/releases).

## License

This project is licensed under the MIT License.

See [LICENSE](LICENSE) for details.
