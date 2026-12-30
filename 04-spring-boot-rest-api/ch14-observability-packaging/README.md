# Lab 14 — Observability, Packaging and Production Readiness

Companion code for **Chapter 14** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `04-spring-boot-rest-api/ch14-observability-packaging`

> **Educational simulation.** FinFlow is not banking or payment software. The risk-check service is a
> WireMock simulator. `X-Demo-Customer-Id` is a teaching placeholder, not authentication: never deploy
> this lab to a shared environment.

## What this lab adds to Chapter 13

- A risk-check HTTP client (`risk.client`): connect/read timeouts, HTTP/1.1, one retry for timeouts,
  connection failures and 5xx, fail closed. It is called before the transfer transaction and never for a replay.
- `422 transfer-declined` and `503 risk-check-unavailable` (with `Retry-After: 5`); nothing is written in either case
- `traceId` in every Problem Details body; trace and span IDs in every log line
- Metrics: `finflow.transfers` (tagged by `outcome`), `finflow.account.lock` (lock wait), `finflow.risk.check.retries`,
  plus Spring Boot's `http.server.requests`, `http.client.requests` and `hikaricp.*`
- Actuator on its own port in `prod` and in Compose (8081): health with liveness/readiness probes, info, metrics
- JSON logs (ECS format) in `prod` and in Compose; OTLP export of traces and metrics where a collector exists
- `Dockerfile` (layered jar, non-root user), `.dockerignore`, `compose.yaml` with PostgreSQL, the WireMock
  risk-check simulator and Grafana LGTM
- 101 automated tests: 20 new (risk client 7, transfer service 5, controller 2, integration 6) and the 81 from Chapter 13

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 9 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 on the host (compile target 21); 21.0.13 in the image |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (Framework 7.1.1, Micrometer 1.18.1, Micrometer Tracing 1.8.1, OpenTelemetry Java 1.68.0, Hibernate 7.4.18.Final, Testcontainers 2.0.5) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Images | `eclipse-temurin:21.0.13_9-jre-noble`, `wiremock/wiremock:3.13.2`, `grafana/otel-lgtm:0.42.0` |
| Docker | 29.6.2 |

## Run the tests

```
./mvnw verify            # macOS / Linux
.\mvnw.cmd verify        # Windows PowerShell
```

Expected: `Tests run: 101, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`. Docker must be running (Testcontainers).

## Run the API from the IDE

```
docker compose up -d                                   # PostgreSQL + risk-check simulator (port 8089)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

## Run the whole stack in containers

```
./mvnw clean package
docker compose --profile app up -d --build
docker compose ps                                      # wait for finflow-api (healthy)
```

| URL | What |
|---|---|
| `http://localhost:8080/api/v1/transfers` | The API |
| `http://localhost:8081/actuator/health/readiness` | Readiness probe (management port) |
| `http://localhost:3000` | Grafana (Tempo traces, Prometheus metrics) |

Ports can be changed with `FINFLOW_API_PORT`, `FINFLOW_MGMT_PORT`, `FINFLOW_GRAFANA_PORT`, `FINFLOW_RISK_PORT` and `FINFLOW_DB_PORT`.
LGTM can take several minutes to become healthy on a machine with little memory; the API does not wait for it.

The simulator reacts to the transfer `reference`:

| `reference` | Simulator behaviour | FinFlow response |
|---|---|---|
| anything else | `APPROVE` | `201 Created` |
| `simulate-decline` | `DECLINE` | `422 transfer-declined` |
| `simulate-slow` | Approves after 3 s | `503 risk-check-unavailable` after two read timeouts |
| `simulate-outage` | `503` | `503 risk-check-unavailable` after one retry |

```
curl -i -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 9a4d2c18-7e5b-4f03-a1c6-8b2e0d9f4a57" \
  -H "X-Demo-Customer-Id: 11111111-1111-4111-8111-111111111111" \
  -d '{"sourceAccountId":"aaaaaaaa-0000-4000-8000-000000000001","destinationAccountId":"bbbbbbbb-0000-4000-8000-000000000001","amount":"60.00","currency":"USD","reference":"simulate-slow"}'
```

Copy the `traceId` from the response and follow the drill in Chapter 14.5.11:

```
docker compose logs --no-log-prefix finflow-api | grep <traceId>
```

then search for the same ID in Grafana → Explore → Tempo.

`docker compose --profile app down -v` stops everything and deletes the database volume.

## Deliberate failure exercise

In `RiskCheckClientConfiguration`, remove the line that pins `HttpClient.Version.HTTP_1_1`, rebuild the jar and the
image, and send an ordinary transfer to the container stack. Then run `./mvnw verify`. Explain why the tests still pass
and the stack does not, using Chapter 14.5.10.

## Troubleshooting

See Chapter 14.6.5. Most common: Docker not running (`Could not find a valid Docker environment`), ports already in use,
and LGTM still starting (`Failed to publish metrics to OTLP receiver`, harmless while it starts).
