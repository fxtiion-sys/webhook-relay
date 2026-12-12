# Local Development

This guide describes how to run Webhook Relay locally using the development profile.

For the containerized production profile and Azure deployment, see [Production Deployment](deployment.md).

## Prerequisites

- Java 21
- Docker and Docker Compose
- Git
- curl
- Python 3 for selected recovery scripts
- k6 for optional load testing

The Gradle Wrapper is included in the repository.

## Run locally

**Prerequisites:** JDK 21, Git, and Docker with Compose (engine running). Ports `5432` and `8080` should be free. Commands use macOS/Linux shell syntax. PostgreSQL runs in Docker; the application runs on the host.

### 1. Clone and configure

```bash

git clone https://github.com/fxtiion-sys/webhook-relay.git

cd webhook-relay

cp .env.example .env

```

Replace the password placeholder in `.env` with a local development password. Keep the file shell-compatible, because it is sourced in step 3.

```dotenv

POSTGRES_DB=webhook_relay

POSTGRES_USER=relay

POSTGRES_PASSWORD=replace_with_local_password

POSTGRES_PORT=5432

APP_PORT=8080

```

`.env` is ignored by Git. If a database volume already exists, changing `POSTGRES_PASSWORD` does not change the stored user's password.

### 2. Start PostgreSQL

```bash

docker compose config --quiet

docker compose up -d postgres

docker compose ps

```

Wait until the `postgres` service reports `healthy`.

### 3. Start the application

```bash

set -a

source .env

set +a

./gradlew bootRun --args='--spring.profiles.active=local'

```

Docker Compose reads `.env` on its own, but the application on the host needs the values exported. Repeat the export in every new terminal.

Flyway applies migrations on startup. On a fresh database, Flyway applies the versioned migrations, including the initial schema and delivery attempt-base migration (`V3`).

### 4. Check health

```bash

curl http://localhost:8080/actuator/health

```

The response should report `UP`. Use the API examples below to register an endpoint and publish an event.

### 5. Run the end-to-end demo

The demo script creates an endpoint, publishes an event, waits for the delivery worker, and retrieves the delivery result and attempt history.

**Prerequisites:** The application and PostgreSQL must be running. Install `curl` and `jq` before running the demo.

**Local HMAC verification:** In the `local` profile, the built-in mock receiver uses the incoming `Webhook-Id` (the delivery UUID) to look up that delivery and resolve its endpoint-specific signing secret. This allows endpoints created by the registration API to work with the demo without manually synchronizing secrets. Valid signatures are accepted; invalid signatures and unknown delivery IDs return HTTP `401`. This database-backed secret lookup is enabled only in the `local` profile; outside that profile, the receiver uses the configured `app.mock-receiver.secret`.

The end-to-end demo has been verified to complete with a `SUCCEEDED` delivery, one attempt, and HTTP `200`. This receiver is a development/testing aid, not a production webhook receiver.

```bash

chmod +x scripts/demo.sh

./scripts/demo.sh

```

The script performs the following steps:

1\. Registers a webhook endpoint using `POST /endpoints`.

2\. Publishes an event using `POST /events`.

3\. Waits for the delivery worker to process the event.

4\. Retrieves the delivery status and attempt history.

The following output illustrates the successful local demo flow.

Expected output:

```text

\=== Webhook Relay Demo ===

[1/4] Creating endpoint...

Endpoint ID: <generated-uuid>

[2/4] Publishing event...

Event ID: <generated-uuid>

[3/4] Waiting for delivery...

Delivery ID: <generated-uuid>

Status: SUCCEEDED

[4/4] Fetching delivery details...

{

  "delivery": {

    "status": "SUCCEEDED",

    "attemptCount": 1,

    "lastStatusCode": 200

  },

  "attempts": [

    {

      "attemptNo": 1,

      "statusCode": 200

    }

  ]

}

\=== Demo completed successfully ===

```

The JSON shown above is abbreviated. Actual responses also include IDs, timestamps, and other delivery metadata.

### Stop the application

Stop the Spring Boot application with `Ctrl+C`, then run:

```bash
docker compose stop
```

The database volume is preserved. Running `docker compose down -v` deletes the database volume and its data.

## Observability

Available at `/actuator/prometheus`:

| Metric | Meaning |
| --- | --- |
| `webhook_delivery_attempts_total` | Committed attempt outcomes, labeled by `result`: success, retry, or dead |
| `webhook_delivery_duration_seconds` | HTTP attempt duration, including failed calls |
| `webhook_delivery_e2e_latency_seconds` | Time from event creation to successful delivery commit, measured per delivery |
| `webhook_deliveries_pending` | Current PENDING deliveries, including scheduled retries; refreshed every 5 seconds |

Both timers publish histogram buckets, counts, and sums.

Result counters and E2E measurements are recorded after transaction commit.
Rolled-back and stale results do not increment them. HTTP timing records
performed calls even when their results are later rejected as stale.

The pending gauge starts as NaN until its first successful database query.
A refresh failure retains the previous value. When multiple app instances
observe the same database, do not sum their pending gauges.

Metrics use bounded labels rather than endpoint IDs, delivery IDs, or URLs.
Counters reset on application restart and are operational measurements,
not a durable audit log. Lease-expiry cleanup does not increment the
attempt-outcome counter. E2E latency includes only successful deliveries;
a replay retains the original event creation time.

### Local Prometheus monitoring

Prometheus runs in Docker Compose while Spring Boot runs on the host machine. The Prometheus container scrapes `host.docker.internal:8080/actuator/prometheus` every 15 seconds.

Start the application using the local setup instructions above, then start Prometheus:

```bash
docker compose config --quiet
docker compose up -d prometheus
docker compose ps
curl -fsS http://localhost:9090/-/ready
```

Open `http://localhost:9090/targets` and confirm that the `webhook-relay` target reports `UP`. The Prometheus query UI is available at `http://localhost:9090/query`.

The Prometheus UI is bound to `127.0.0.1:9090` for local development. Prometheus data is stored in the named `prometheus_data` Docker volume.

### Example PromQL queries

| Question | PromQL |
| --- | --- |
| Successful attempts (cumulative) | `webhook_delivery_attempts_total{result="success"}` |
| Dead attempts (cumulative) | `webhook_delivery_attempts_total{result="dead"}` |
| Successes over the last 5 minutes | `increase(webhook_delivery_attempts_total{result="success"}[5m])` |
| Successful attempts per second | `rate(webhook_delivery_attempts_total{result="success"}[5m])` |
| Estimated HTTP attempt duration p95 | `histogram_quantile(0.95, sum by (le) (rate(webhook_delivery_duration_seconds_bucket[5m])))` |
| Successful E2E latency measurements | `webhook_delivery_e2e_latency_seconds_count` |
| Pending deliveries | `webhook_deliveries_pending` |

The p95 query estimates HTTP attempt latency from histogram buckets; it does not measure end-to-end latency. Small samples are not sufficient for performance benchmarking. Counter values are cumulative within an application process and may reset on restart.

### Monitoring troubleshooting

- **Target DOWN:** Confirm the application is running on port 8080 and that `/actuator/prometheus` responds. `host.docker.internal` lets the Docker Desktop container reach the host application.
- **No recent query results:** Check the selected time range and whether requests occurred within the PromQL lookback window.
- **No E2E latency observations:** This metric records successful deliveries only.
- **HTTP 401 from the demo receiver:** Confirm the application is running with the `local` profile and the request has a valid delivery UUID in `Webhook-Id`, a current `Webhook-Timestamp`, and an HMAC signature generated using that delivery endpoint’s secret. Unknown delivery IDs, missing headers, invalid signatures, and expired timestamps are rejected. Do not disable signature verification as a workaround.
