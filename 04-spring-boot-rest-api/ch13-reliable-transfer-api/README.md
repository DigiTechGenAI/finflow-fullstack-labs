# Lab 13 — Reliable Fund Transfer REST API

Companion code for **Chapter 13** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `04-spring-boot-rest-api/ch13-reliable-transfer-api`

> **Educational simulation.** FinFlow is not banking or payment software. `X-Demo-Customer-Id` is a
> teaching placeholder, not authentication — never deploy this lab to a shared environment.

## What this lab contains

- `POST /api/v1/transfers` — idempotent (`Idempotency-Key` header), concurrency-safe transfer
- `GET /api/v1/transfers/{id}` — owner-only read
- RFC 9457 Problem Details for every error
- Per-currency transfer limits from Chapter 11, enforced on every new transfer (`transfer-limit-exceeded`, `currency-not-supported`)
- Builds on Chapter 12: its schema (`V1__core_schema.sql`, unchanged), entities, ordered row locks, account history and reconciliation queries
- `V2__transfer_idempotency.sql` — adds the idempotency columns and the unique constraint to `transfer`
- 81 automated tests: 28 for this chapter, 22 from Chapter 12, 10 for `Money`, 21 from Chapter 11; the concurrency tests end with the reconciliation queries

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 8 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21) |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (manages Framework 7.1.1, Hibernate 7.4.18.Final, Jackson 3.1.9, JUnit Jupiter 6.1.3, Mockito 5.24.0, Testcontainers 2.0.5, Flyway 12.11.0) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |

## Prerequisites

- JDK 21 or later
- Docker Desktop / Docker Engine running (integration tests use Testcontainers)

## Run the tests

```
./mvnw verify            # macOS / Linux
.\mvnw.cmd verify        # Windows PowerShell
```

Expected: `Tests run: 81, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.

## Run the API locally

```
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The `local` profile seeds two fictional customers through the repeatable migration `db/seed/R__demo_data.sql`. A database created by the Chapter 12 lab upgrades in place: Flyway applies `V2` only.

| Customer | Customer ID | Account | Currency | Balance |
|---|---|---|---|---|
| Asha Verma | `11111111-1111-4111-8111-111111111111` | `aaaaaaaa-0000-4000-8000-000000000001` | USD | 5,000.00 |
| Asha Verma | same | `aaaaaaaa-0000-4000-8000-000000000002` | EUR | 1,200.00 |
| Ben Carter | `22222222-2222-4222-8222-222222222222` | `bbbbbbbb-0000-4000-8000-000000000001` | USD | 1,000.00 |

```
curl -i -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 3f6c1e2a-8b7d-4e51-9a0c-2d4b6f8e1a73" \
  -H "X-Demo-Customer-Id: 11111111-1111-4111-8111-111111111111" \
  -d '{"sourceAccountId":"aaaaaaaa-0000-4000-8000-000000000001","destinationAccountId":"bbbbbbbb-0000-4000-8000-000000000001","amount":"1250.00","currency":"USD","reference":"December rent"}'
```

If port 5432 is already in use, run `FINFLOW_DB_PORT=55433 docker compose up -d` and start the API with `FINFLOW_DB_URL=jdbc:postgresql://localhost:55433/finflow`.

Send it twice: the second response has `Idempotent-Replayed: true` and no money moves.
The `local` profile allows up to USD 50,000.00 per transfer (`GET /api/v1/transfer-policy` shows the limits in force); try `"amount":"60000.00"` to see `transfer-limit-exceeded`.

## Deliberate failure exercise

Remove `order by a.id` from `AccountRepository.lockAllByIdOrdered` and run
`./mvnw verify -Dtest=TransferApiIntegrationTest#opposingTransfersDoNotDeadlock` a few times.
Explain the failure you see using Chapter 13.5.6. (A deadlock may not occur on every run;
that is part of the lesson.)

## Troubleshooting

See Chapter 13.6.5. Most common: Docker not running (`Could not find a valid Docker environment`).
