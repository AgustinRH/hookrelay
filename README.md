# HookRelay

Live demo: [https://hookrelay.agustinrh.me](https://hookrelay.agustinrh.me) · OpenAPI / Swagger UI: [https://hookrelay.agustinrh.me/swagger-ui.html](https://hookrelay.agustinrh.me/swagger-ui.html)

HookRelay is a reliable webhook delivery engine in the spirit of Svix and Stripe Webhooks. Producers ingest an event once. HookRelay persists it, signs every outbound request, retries transient failures, and parks exhausted deliveries in a dead-letter queue.

The repository contains the delivery API, a background worker, a controllable demo receiver, a recruiter dashboard, observability assets, load and chaos scripts, and Kubernetes manifests for a small k3s node.

## Architecture

```mermaid
flowchart LR
  Client[Producer or dashboard] -->|API key + Idempotency-Key| API[API]
  API -->|same transaction| PG[(PostgreSQL)]
  PG -->|unpublished outbox rows| Outbox[Outbox publisher]
  Outbox --> MQ[RabbitMQ]
  MQ --> Worker[Delivery worker]
  Worker -->|HMAC signed POST| Dest[Customer endpoint or demo sink]
  Worker -->|attempt history| PG
  Worker -->|exhausted retries| DLQ[Dead letter queue]
  API --> Prom[Prometheus]
  Worker --> Prom
  Prom --> Grafana[Grafana]
```

### Request path

1. `POST /v1/events` requires `Idempotency-Key`.
2. The API writes the event, one delivery per matching endpoint, and an outbox row in a single PostgreSQL transaction.
3. The outbox publisher sends delivery ids to RabbitMQ only after that commit.
4. A worker claims the delivery, signs the payload, and POSTs it with strict timeouts.
5. Failures are scheduled with exponential backoff and full jitter. After the configured attempt budget, the delivery moves to `DLQ`.
6. `POST /v1/deliveries/{id}/replay` puts a DLQ or retry-scheduled delivery back on the work path.

## Design decisions

**Transactional outbox.** Publishing to RabbitMQ inside the request thread can lose events if the broker ack and the database commit diverge. HookRelay commits first and publishes from the outbox. A crashed publisher simply retries unpublished rows.

**Idempotency.** `(tenant_id, idempotency_key)` is unique. A client retry returns the original event and does not create a second set of deliveries.

**HMAC signatures.** Each attempt sends `X-HookRelay-Timestamp`, `X-HookRelay-Event-Id`, and `X-HookRelay-Signature: t=<unix>,v1=<hex>`. The signed string is `timestamp.eventId.body`. Receivers should reject signatures outside a five-minute window to blunt replay attacks.

**Backoff and DLQ.** The default budget is five attempts. Delay uses full jitter: a uniform sample from `[0, min(cap, base * 2^(attempt-1))]`. Jitter prevents synchronized retry storms. Exhausted deliveries become `DLQ` and are also copied to `hookrelay.delivery.dlq`.

**Circuit breaker.** Resilience4j keeps one breaker per destination endpoint. Repeated 5xx responses, 429s, and timeouts open the circuit so workers fail fast instead of saturating on a sick receiver.

**Why RabbitMQ.** Delivery work is a competing-consumer queue with explicit acknowledgements. RabbitMQ gives independent worker scaling, back-pressure, and a durable hand-off without turning PostgreSQL into a job queue. PostgreSQL remains the source of truth; RabbitMQ is the dispatch fabric.

**SSRF guard.** Production rejects destinations that resolve to loopback, link-local, unique-local, site-local, or metadata addresses. Demo and in-cluster sinks can opt in with `HOOKRELAY_SSRF_ALLOW_PRIVATE=true`.

**At-least-once delivery.** A worker crash after the receiver accepted the POST but before the success commit can produce a duplicate. Receivers must treat `X-HookRelay-Event-Id` as an idempotency key. The chaos script checks that events are not lost; it does not claim exactly-once side effects.

## API

Interactive docs are served at `/swagger-ui.html`.

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/v1/demo/sessions` | Create an isolated demo tenant and API key |
| `POST` | `/v1/endpoints` | Register a URL, event subscriptions, and signing secret |
| `GET` | `/v1/endpoints` | List tenant endpoints |
| `POST` | `/v1/events` | Ingest an event. `Idempotency-Key` is required |
| `GET` | `/v1/deliveries` | List delivery history |
| `GET` | `/v1/deliveries/{id}` | Inspect attempts, latency, and HMAC headers |
| `POST` | `/v1/deliveries/{id}/replay` | Replay a DLQ or retry-scheduled delivery |

Authenticate with `X-Api-Key` or `Authorization: Bearer <key>`. Only the SHA-256 hash of the API key is stored.

## Local demo

Requirements: Docker Compose. Images are built locally; nothing is compiled on a production node.

```bash
docker compose up --build
```

- Dashboard: http://localhost:3000
- API and Swagger UI: http://localhost:8080/swagger-ui.html
- Prometheus: http://localhost:9090
- Grafana: http://localhost:3001

The dashboard creates a demo session, points the tenant at the demo sink, and lets you force `500`, `429`, timeout, or latency. Watch retries, circuit state, and DLQ depth, then replay a dead-lettered delivery.

Compose memory limits are intentionally conservative: PostgreSQL 256 MiB, RabbitMQ 256 MiB, API 384 MiB, worker 384 MiB, sink 192 MiB.

## Observability

- Liveness and readiness: `/actuator/health/liveness`, `/actuator/health/readiness`
- Prometheus scrape: `/actuator/prometheus`
- Custom metrics: `hookrelay_deliveries_total`, `hookrelay_delivery_duration_seconds`, `hookrelay_dlq_total`, `hookrelay_circuit_breaker_state`
- JSON logs include `eventId`, `deliveryId`, and `endpointId` in MDC
- Import `infra/observability/grafana-dashboard.json` or use the provisioned Compose Grafana

## Tests

```bash
cd backend && mvn test
cd ../sink && mvn test
cd ../dashboard && npm install && npm run build
```

Backend tests use JUnit 5 and Testcontainers with real PostgreSQL and RabbitMQ. They cover idempotent ingest, HMAC headers, retry exhaustion, DLQ, and replay.

## Load and chaos

```bash
k6 run loadtest/k6.js
bash loadtest/chaos.sh
```

Point `BASE_URL` at the API. Set `SINK_URL` to the demo sink origin when the run should register its signing secret, for example `SINK_URL=http://localhost:8090`.

`loadtest/chaos.sh` accepts a burst of events, kills the worker, restarts it, and waits until every delivery is `SUCCEEDED` or `DLQ`.

### k6 results

Measured on the k3s node on 23 Dec 2026 with `k6 run loadtest/k6.js` against the API (`BASE_URL` pointed at the API Service). Scenario: constant arrival rate of 20 iterations/s for 1 minute. Each accepted event created one delivery to the in-cluster demo sink.

```
accepted events: 1201
achieved rate: 19.94 req/s
http_req_failed: 0.00%
http_req_duration: p95 20.99 ms, p99 30.81 ms
deliveries: 1201 SUCCEEDED, 0 DLQ, 0 lost
```

## Kubernetes and ArgoCD

The Helm chart in `deploy/k8s` targets a k3s node with roughly 1 to 1.5 GiB of free RAM. API, worker, sink, dashboard, PostgreSQL, and RabbitMQ all declare requests, limits, and probes. The worker has a CPU HorizontalPodAutoscaler.

```bash
kubectl apply -f deploy/argocd/application.yaml
```

Update `deploy/argocd/application.yaml` with the Git remote that holds this chart. CI publishes:

- `ghcr.io/agustinrh/hookrelay-api`
- `ghcr.io/agustinrh/hookrelay-worker`
- `ghcr.io/agustinrh/hookrelay-sink`
- `ghcr.io/agustinrh/hookrelay-dashboard`

GitHub Actions runs tests in `.github/workflows/ci.yml` and publishes images from `.github/workflows/publish.yml`. Production nodes pull those images; they do not run Maven or npm builds.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `HOOKRELAY_ROLE` | `all` | `api`, `worker`, or `all` |
| `HOOKRELAY_MAX_ATTEMPTS` | `5` | Attempts before DLQ |
| `HOOKRELAY_SSRF_ALLOW_PRIVATE` | `false` | Allow private demo destinations |
| `HOOKRELAY_DEMO_ENABLED` | `true` | Enable unauthenticated demo sessions |
| `HOOKRELAY_DEMO_SINK_URL` | `http://localhost:8090/hooks` | Default demo destination |
