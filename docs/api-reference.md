# API Reference

This guide describes the REST API and browser-based operations console.

## Environment and Authentication

The examples below are intended for local development using the local Spring profile.

The deployed production demonstration uses stateless API-key authentication for protected REST operations and session-based administrator authentication for protected browser operations.

Public demonstration access is read-only. Production write operations require authorized credentials.

Production destination restrictions also apply to endpoint registration.

Never include real API keys, passwords, or signing secrets in documentation or shared command output.

For production configuration, see [Production Deployment](deployment.md).

## REST API


### Interactive API documentation

Once the application is running locally, the API documentation is available at:

| Resource | URL |
| --- | --- |
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` |

The OpenAPI specification is generated from Spring MVC controllers, DTOs, Bean Validation constraints, and explicit OpenAPI annotations.

Swagger UI groups the six public REST API operations into three categories:

- **Endpoints:** Register and retrieve webhook endpoints.
- **Events:** Publish events for asynchronous webhook delivery.
- **Deliveries:** List, inspect, and replay webhook deliveries.

The documentation includes:

- Request and response schemas
- Example JSON payloads
- Required and optional request parameters
- UUID path and query parameters
- Pagination defaults and filtering options
- Optional `Idempotency-Key` request header
- Successful and error HTTP response codes
- Structured JSON error responses and plain-text replay conflict responses

Reusing an idempotency key with the same event type and payload returns the original event ID. Reusing the same key with different event data returns HTTP `409`.

Only deliveries in the `DEAD` state can be replayed. An accepted replay returns HTTP `202` and preserves previous delivery attempt history.

The operations console, local mock receiver, and Actuator endpoints are excluded from the generated public REST API specification.

To retrieve the machine-readable OpenAPI specification:

```bash
curl -fsS http://localhost:8080/v3/api-docs | python3 -m json.tool
```

Swagger UI also provides a **Try it out** feature for sending requests directly to the running application. These requests interact with the actual local application and database.

![Swagger UI](assets/swagger-ui.png)

*Interactive OpenAPI documentation for the deployed API.*

### Available endpoints

| Method | Endpoint | Description |
| --- | --- | --- |
| POST | `/endpoints` | Register a webhook endpoint |
| GET | `/endpoints/{id}` | Retrieve endpoint information |
| POST | `/events` | Publish an event and create delivery jobs |
| GET | `/deliveries` | List deliveries with optional filters and pagination |
| GET | `/deliveries/{id}` | Retrieve a delivery and its attempt history |
| POST | `/deliveries/{id}/replay` | Replay an eligible dead-letter delivery |
| POST | `/mock-receiver` | Local receiver for testing HTTP delivery |
| GET | `/actuator/health` | Check application health |
| GET | `/actuator/prometheus` | Export application and custom delivery metrics |

### Create an endpoint

```bash

curl -X POST http://localhost:8080/endpoints \\

  -H "Content-Type: application/json" \\

  -d '{

    "url": "http://localhost:8080/mock-receiver",

    "eventTypes": ["order.created"]

  }'

```

With the `local` profile active, the mock receiver resolves the signing secret from the delivery ID and its associated endpoint. No manual secret synchronization or application restart is needed after endpoint registration. In other profiles, the receiver uses the configured `app.mock-receiver.secret` instead.

### Publish an event

```bash

curl -X POST http://localhost:8080/events \\

  -H "Content-Type: application/json" \\

  -d '{

    "type": "order.created",

    "payload": {

      "orderId": 123

    }

  }'

```

### List deliveries

```bash
curl "http://localhost:8080/deliveries?page=0&size=10"
```

Filter by status:

```bash
curl "http://localhost:8080/deliveries?status=SUCCEEDED"
```

Filter by endpoint:

```bash
curl "http://localhost:8080/deliveries?endpointId=<endpoint-uuid>"
```

### Retrieve delivery details

```bash
curl "http://localhost:8080/deliveries/<delivery-uuid>"
```

The response includes delivery metadata and an `attempts` array ordered by attempt number.

## Operations Console

Webhook Relay provides a server-rendered operations console for monitoring webhook deliveries, inspecting attempt history, and manually replaying eligible dead-letter deliveries.

Once the application is running locally, open:

[http://localhost:8080/ui/deliveries](http://localhost:8080/ui/deliveries)

![Operations Console](assets/operations-console.png)

*Delivery history with status filters and pagination.*

### Features

- Paginated delivery history with newest-first ordering and deterministic sorting
- Status filtering: `PENDING`, `IN_PROGRESS`, `SUCCEEDED`, and `DEAD`
- Optional endpoint ID filtering through query parameters
- Delivery attempt counts and last HTTP response codes
- UTC timestamps and color-coded delivery statuses
- Filter-preserving pagination and manual refresh
- Empty-state handling and request parameter validation
- Responsive layout built with Thymeleaf and CSS
- Clickable delivery IDs linking to individual detail pages
- Full delivery, event, and endpoint UUIDs
- Persisted attempt history with attempt numbers, HTTP codes, durations, timestamps, and errors
- Manual replay action available for DEAD deliveries
- POST-based replay with redirect and flash-message feedback
- Next scheduled attempt displayed only for PENDING deliveries
- Compact layout for improved desktop viewport utilization

The UI reuses the existing delivery query and replay services without duplicating business logic or changing the REST API contract. Replay eligibility is enforced by the backend rather than relying solely on button visibility.

### Example URLs

| URL | Description |
| --- | --- |
| `/ui/deliveries` | View all deliveries |
| `/ui/deliveries?status=DEAD` | View dead-letter deliveries |
| `/ui/deliveries?status=SUCCEEDED` | View successful deliveries |
| `/ui/deliveries?page=1&size=20` | View the second page |
| `/ui/deliveries?status=DEAD&page=1&size=10` | Filtered pagination |
| `/ui/deliveries/{id}` | Inspect delivery details and attempt history |
| `POST /ui/deliveries/{id}/replay` | Request replay of an eligible dead-letter delivery |

Pagination uses zero-based page numbers. The default page size is 10, and supported page sizes range from 1 to 100.

Invalid status values, negative page numbers, invalid page sizes, and malformed endpoint or delivery UUIDs return HTTP `400`. Unknown delivery IDs return HTTP `404`.

Replay conflicts are handled through redirect-based navigation with an error message. Replay is not permitted through GET requests.

### Delivery details and manual replay

Select a delivery ID from the history table to inspect its metadata and recorded attempts.

To replay an eligible DEAD delivery:

1. Open the delivery detail page.
2. Inspect the previous HTTP response and error.
3. Select **Replay delivery**.
4. The application delegates the replay request to the existing replay service and redirects back to the detail page.
5. Refresh the page to inspect the asynchronous delivery result.

Replay preserves the existing delivery identity and recorded attempt history. A successfully queued replay does not guarantee successful HTTP delivery.

The Post/Redirect/Get pattern prevents a normal browser refresh from resubmitting the replay form. Backend state validation prevents ineligible deliveries from being replayed.

Claimed attempt counts may exceed persisted attempt records if a worker terminates before recording its result. The UI displays only persisted attempt records.

Returning to the delivery history page does not currently preserve the previous filter selection.

![Delivery Details](assets/delivery-detail.png)

*Delivery status, execution details, and recorded attempt history.*

### Manual replay validation

A previously failed delivery was successfully replayed through the local operations console on November 28, 2026.

| Metric | Before replay | After replay |
| --- | --- | --- |
| Delivery status | DEAD | SUCCEEDED |
| Last HTTP status | 401 | 200 |
| Attempt count | 1 | 2 |
| Recorded attempts | 1 | 2 |
| Delivery identity | Original UUID | Unchanged |
| Original failure record | Present | Preserved |
| Replay button | Visible | Hidden |
| Replay attempt duration | N/A | 122 ms |

The original attempt failed with an invalid webhook signature. The subsequent replay completed successfully with HTTP 200.

This controlled local experiment verifies the UI-to-service-to-worker replay workflow and preservation of historical attempt records. It does not establish that every dead-letter delivery can be recovered successfully.

The operations console is intended for local development and demonstration. Authentication and authorization are not currently provided. Replay actions must not be exposed publicly without appropriate access controls and CSRF protection.
