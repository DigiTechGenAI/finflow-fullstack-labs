# Lab 12 — Spring Data JPA, Persistence and Transactional Services

Companion code for **Chapter 12** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `04-spring-boot-rest-api/ch12-jpa-transactions`

> **Educational simulation.** FinFlow is not banking or payment software. All people, accounts and
> amounts are fictional.

## What this lab contains

- Flyway schema `V1__core_schema.sql`: `customer`, `account` (with `opening_balance`, `balance`, `version`), `transfer`, `ledger_entry`, named constraints and the two history indexes
- JPA entities `Account`, `Transfer`, `LedgerEntry`; aggregates reference each other by ID
- `TransferService.transfer(...)` — one transaction: ordered pessimistic row locks, debit, credit, transfer row, balanced ledger pair
- `LedgerService.history(...)` — account history, newest first, keyset pagination with an opaque cursor, one SQL statement per page
- `LedgerReconciliation` — the two queries that must always return nothing
- 57 automated tests (26 for this chapter's code, 10 for `Money` from Chapter 5, 21 carried from Chapter 11)

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 8 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21) |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (Framework 7.1.1, Hibernate ORM 7.4.18.Final, Flyway 12.11.0) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Testcontainers | 2.0.5 with Docker 29.6.2 |

## Run the tests

Docker must be running: the integration tests start PostgreSQL with Testcontainers.

```
./mvnw verify            # macOS / Linux
.\mvnw.cmd verify        # Windows PowerShell
```

Expected: `Tests run: 57, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.
`AccountLockingIntegrationTest` prints a line such as `Optimistic only: 2 succeeded, 18 version conflicts, ...`;
the numbers vary between machines and runs. The assertions do not depend on them.

## Run the application against a local database

```
docker compose up -d --wait
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The `local` profile adds the repeatable migration `db/seed/R__demo_data.sql` (Asha: USD 5,000.00 and EUR 1,200.00; Ben: USD 1,000.00).
This chapter adds no new HTTP endpoints; `GET /api/v1/transfer-policy` from Chapter 11 is still there.
If port 5432 is taken, set `FINFLOW_DB_PORT=55433` for Compose and
`FINFLOW_DB_URL=jdbc:postgresql://localhost:55433/finflow` for the application.

## Deliberate failure exercises

1. In `LedgerEntryRepository.findHistoryBefore`, replace the row-value comparison with
   `(e.createdAt < :createdAt or (e.createdAt = :createdAt and e.id < :entryId))`. The tests still pass.
   Explain why the tests are not enough, using the plans in Chapter 12.6.4.
2. Change `AccountService.lockForTransfer` to lock the two accounts one at a time, source first, through a new
   repository method `@Lock(LockModeType.PESSIMISTIC_WRITE) Optional<Account> findWithLockById(UUID id)`. Run
   `AccountLockingIntegrationTest` and explain the `deadlock detected` failures (Chapter 12.3.4).

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `Could not find a valid Docker environment` | Docker is not running | Start Docker Desktop, then rerun |
| `Schema-validation: missing column [opening_balance]` | An old database from another chapter | `docker compose down -v`, then start again |
| `Invalid argument: connect` from `sun.nio.ch` on Windows | The JDK's AF_UNIX loopback pipe cannot connect on some Windows builds | See Chapter 13.6.5 for the `jdk.net.unixdomain.tmpdir` workaround |
