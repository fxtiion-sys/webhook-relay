# Production Deployment

## 1. Overview

Webhook Relay is deployed on Microsoft Azure using Docker Compose, with two Spring Boot application replicas, PostgreSQL, Caddy, and Prometheus.

The deployment demonstrates containerized application replication, HTTPS access, shared authentication sessions, asynchronous job processing, and internal monitoring.

It is designed as a restricted portfolio demonstration rather than a general-purpose public webhook delivery platform.

## 2. Live Demonstration

- [Operations Console](https://webhook-relay-prod.northcentralus.cloudapp.azure.com/ui/deliveries)
- [Swagger UI](https://webhook-relay-prod.northcentralus.cloudapp.azure.com/swagger-ui/index.html)

Read-only demonstration functionality is publicly accessible. Protected write operations require administrator authentication.

Administrator credentials and API keys are not distributed publicly.

The demonstration is hosted on a budget-limited cloud environment. Continuous availability is not guaranteed.

## 3. Infrastructure

| Component | Configuration |
| --- | --- |
| Cloud provider | Microsoft Azure |
| Region | North Central US |
| VM size | Standard B2als v2 |
| Virtual CPUs | 2 |
| VM memory | 4 GiB |
| Container orchestration | Docker Compose |
| Application replicas | 2 |
| Database | PostgreSQL 17 |
| Reverse proxy | Caddy 2 |
| Monitoring | Prometheus 3.5.0 |
| Public application protocol | HTTPS |

The deployment contains five containers:

- Two Spring Boot application containers
- One PostgreSQL container
- One Caddy container
- One Prometheus container

See [System Architecture](architecture.md) for architecture diagrams and application design.

## 4. Deployment Files

| File | Purpose |
| --- | --- |
| Dockerfile | Multi-stage Java 21 application image |
| .dockerignore | Excludes unnecessary files from the build context |
| docker-compose.prod.yml | Shared production service definitions |
| docker-compose.prod-azure.yml | Azure-specific resource limits and public ports |
| docker-compose.prod-local.yml | Local production-profile testing |
| Caddyfile | Local reverse proxy configuration |
| Caddyfile.azure | Azure HTTPS and reverse proxy configuration |
| .env.prod.example | Environment variable template |
| monitoring/prometheus/prometheus.prod.yml | Production metrics discovery and scraping |

The Dockerfile builds the application using a Java 21 JDK image and runs the resulting JAR using a Java 21 JRE image.

The runtime container uses a non-root application user.

## 5. Environment Configuration

Production configuration is supplied through environment variables.

| Variable | Purpose |
| --- | --- |
| POSTGRES_DB | Database name |
| POSTGRES_USER | Database username |
| POSTGRES_PASSWORD | Database password |
| MOCK_RECEIVER_SECRET | Internal receiver signing secret |
| ADMIN_API_KEY | REST write-operation authentication |
| ADMIN_USERNAME | Browser administrator username |
| ADMIN_PASSWORD | Browser administrator password |

Create the production environment file from the provided template:

```bash
cp .env.prod.example .env.prod
chmod 600 .env.prod
```

Populate the file locally with appropriate credentials before starting the deployment.

Never commit the populated environment file or expose its contents in screenshots, logs, documentation, or support requests.

The application runs with the prod Spring profile.

## 6. Azure Deployment

### Prerequisites

- An Azure Linux virtual machine
- Docker Engine and Docker Compose
- Git
- A public DNS name configured for the VM
- Network access for HTTPS and HTTP
- Restricted SSH access
- A populated production environment file

For a deployment using a different hostname, update the hostname in Caddyfile.azure before starting the services.

### Start the Services

Run the following command from the repository root on the deployment host:

```bash
docker compose \
  --env-file .env.prod \
  -f docker-compose.prod.yml \
  -f docker-compose.prod-azure.yml \
  up -d --build --scale app=2
```

PostgreSQL must pass its configured health check before the application starts.

Flyway applies pending database migrations, and Hibernate validates the resulting schema.

Caddy manages HTTPS certificate provisioning and termination for the configured public hostname.

### Verify Container Status

```bash
docker compose \
  --env-file .env.prod \
  -f docker-compose.prod.yml \
  -f docker-compose.prod-azure.yml \
  ps
```

Verify that PostgreSQL, both application replicas, Caddy, and Prometheus are running.

### Verify Public Access

```bash
BASE_URL=https://webhook-relay-prod.northcentralus.cloudapp.azure.com

for path in \
  /ui/deliveries \
  /swagger-ui/index.html \
  /v3/api-docs \
  /actuator/health \
  /actuator/prometheus \
  /mock-receiver
do
  printf '%s ' "$path"
  curl -sS --max-time 15 \
    -o /dev/null \
    -w '%{http_code}\n' \
    "$BASE_URL$path"
done
```

Expected responses for the deployed demonstration:

| Endpoint | Expected status |
| --- | --- |
| /ui/deliveries | 200 |
| /swagger-ui/index.html | 200 |
| /v3/api-docs | 200 |
| /actuator/health | 403 |
| /actuator/prometheus | 403 |
| /mock-receiver | 403 |

These checks verify public routing and internal endpoint restrictions without exposing response bodies or authentication credentials.

## 7. Local Production-Profile Testing

The production configuration can also be tested locally without exposing the services publicly.

```bash
docker compose \
  --env-file .env.prod \
  -f docker-compose.prod.yml \
  -f docker-compose.prod-local.yml \
  up -d --build --scale app=2
```

Use separate development credentials for local testing.

| Service | Local address |
| --- | --- |
| Operations Console | http://localhost:8081/ui/deliveries |
| Swagger UI | http://localhost:8081/swagger-ui/index.html |
| Prometheus | http://localhost:9091 |

The local override binds published ports to the loopback interface.

Secure session cookies are disabled only for the local HTTP configuration. The Azure configuration enables secure cookies.

## 8. Networking and Security

### Public Network Boundary

Only Caddy publishes application-facing ports in the Azure deployment.

| Service | Exposure |
| --- | --- |
| Caddy HTTP | Public port 80 |
| Caddy HTTPS | Public port 443 |
| Spring Boot | Internal Docker network |
| PostgreSQL | Internal Docker network |
| Prometheus | Internal Docker network |
| SSH | Restricted administrative access |

Caddy blocks public access to Actuator and mock receiver endpoints.

It also enforces a maximum request body size of 64 KiB.

### Authentication

Production authentication separates stateless API-key authentication from browser administrator sessions.

Browser sessions are persisted in PostgreSQL through Spring Session JDBC.

Additional protections include:

- BCrypt password encoding
- CSRF protection for browser state-changing requests
- Secure, HttpOnly, SameSite=Lax production session cookies
- Restricted outbound webhook destinations
- Disabled outbound HTTP redirects
- Incoming and outgoing rate limiting
- Bounded pagination

Rate limiting is instance-local rather than globally coordinated across application replicas.

The public deployment restricts outbound destinations to the internal demonstration receiver.

## 9. Resource Configuration

The Azure-specific Compose override defines resource limits appropriate for the current VM.

| Container | Memory limit |
| --- | --- |
| PostgreSQL | 512 MiB |
| Application replica 1 | 768 MiB |
| Application replica 2 | 768 MiB |
| Caddy | 128 MiB |
| Prometheus | 384 MiB |

The combined configured container memory limits are 2,560 MiB. Remaining VM memory is available for the operating system, Docker, and other host processes.

### Application Configuration

| Setting | Value |
| --- | --- |
| Initial JVM heap | 128 MiB |
| Maximum JVM heap | 384 MiB |
| HikariCP maximum pool size | 5 per replica |
| HikariCP minimum idle | 2 per replica |
| Spring shutdown phase timeout | 30 seconds |
| Container stop grace period | 40 seconds |

### PostgreSQL Configuration

| Setting | Value |
| --- | --- |
| Shared buffers | 128 MiB |
| Maximum connections | 50 |
| Work memory | 4 MiB |
| Maintenance work memory | 64 MiB |
| Shared memory size | 128 MiB |

These settings reflect the current deployment configuration. They are not claimed to be universally optimal or independently benchmarked.

## 10. Persistence and Monitoring

Docker named volumes persist PostgreSQL data, Prometheus data, and Caddy certificate and configuration data.

Container replacement does not normally remove these volumes.

Persistent volumes are not a substitute for independent backups.

Prometheus discovers both application replicas through Docker DNS.

| Setting | Value |
| --- | --- |
| Metrics scrape interval | 15 seconds |
| DNS refresh interval | 5 seconds |
| Retention time | 7 days |
| Retention size | 1 GB |
| Container log maximum size | 10 MB per file |
| Container log maximum files | 3 |

Monitoring endpoints are not exposed through the public reverse proxy.

Application metrics include delivery outcomes, attempt duration, end-to-end latency, and pending delivery counts.

## 11. Deployment Validation

The Azure deployment was validated through controlled tests covering:

- Public HTTPS access
- Swagger UI and operations console availability
- Public blocking of internal endpoints
- Administrator authentication
- Shared JDBC session continuity
- Session invalidation across replicas
- Asynchronous webhook delivery under load
- Graceful application replica shutdown
- Application replica recovery
- Internal Prometheus metrics collection

A controlled graceful shutdown test completed 60 of 60 external HTTP probes successfully.

A subsequent recovery test completed 40 of 40 external HTTP probes successfully.

These observations demonstrate availability during the tested application-level shutdown and recovery scenarios. They do not establish infrastructure-level high availability or a production uptime guarantee.

Detailed performance results are maintained in [Load Testing](load-testing.md).

## 12. Operational Procedures

### Inspect Service Status

```bash
docker compose \
  --env-file .env.prod \
  -f docker-compose.prod.yml \
  -f docker-compose.prod-azure.yml \
  ps
```

### Check Application Health

Application health and metrics endpoints should be checked through the internal Docker network or another authorized administrative channel.

They should remain blocked from public access.

### Apply Application Updates

Before deploying an application update:

1. Confirm that the intended commit has passed CI.
2. Review configuration and database migration changes.
3. Confirm that appropriate recovery and backup procedures are available.
4. Rebuild and update the affected containers.
5. Verify application health and public routing.
6. Confirm delivery processing and monitoring.

A standard Docker Compose update is not guaranteed to be a zero-downtime rolling deployment.

Documentation-only changes do not require an application redeployment.

### Preserve Persistent Data

Avoid removing named volumes during routine service updates.

Deleting production volumes can permanently remove stored events, delivery history, sessions, monitoring data, and certificate state.

## 13. Cost Management

The demonstration uses a small Azure virtual machine to limit infrastructure costs.

Azure budget notifications are configured to monitor spending.

Budget notifications do not automatically stop resources or impose a hard spending limit.

Cloud resource usage and credit expiration require periodic review.

## 14. Current Limitations

- Both application replicas run on the same virtual machine.
- PostgreSQL and Caddy are single instances.
- The deployment does not provide automatic cross-host failover.
- Automated database backup and restore procedures require further validation.
- Rate limiting is not coordinated globally.
- Long-term capacity and availability have not been established.
- TLS renewal and session-table growth require ongoing operational monitoring.
- The public environment is restricted to demonstration use.

The current deployment demonstrates practical backend deployment and operational concepts within a limited infrastructure budget.

## 15. Related Documentation

- [System Architecture](architecture.md)
- [Load Testing](load-testing.md)
- [Receiver Outage Recovery](receiver-outage.md)
- [Worker Crash Recovery](worker-crash-recovery.md)
- [Webhook Signature Verification](verify-signature.md)
