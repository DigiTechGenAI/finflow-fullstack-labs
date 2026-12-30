# Lab 10 — Building a Database-Aware Java Workflow

Companion code for **Chapter 10** of *Java Full-Stack Engineering* (DigiTechGenAI). Reaches milestone
**M3: FinFlow SQL Workflow**. Starts from the Chapter 9 lab; the domain gains one method, `Account.restore`.
Repository path: `03-postgres-sql-workflow/ch10-database-aware-workflow`

> **Educational simulation.** FinFlow is not banking software. No money moves anywhere. All names, accounts and
> amounts are fictional.

## Objective

`finflow`, a command-line tool that runs FinFlow's core engine on PostgreSQL. It uses:

- plain JDBC and explicit transactions;
- Flyway migrations and reproducible demo data;
- Testcontainers integration tests against PostgreSQL 18.7.

There is no framework: Chapter 11 hands the wiring to Spring Boot.

## What is here

| Path | Contents |
|---|---|
| `src/main/resources/db/migration/V1__core_schema.sql` | The schema: byte-for-byte Chapter 12's V1 (SHA-256 checked by `MigrationFilesTest`) |
| `src/main/resources/db/seed/R__demo_data.sql` | Fictional demo data, applied only by `migrate --seed` |
| `src/main/java/.../config/DatabaseSettings.java` | `FINFLOW_DB_URL`, `FINFLOW_DB_USER`, `FINFLOW_DB_PASSWORD` (required); never prints the password |
| `src/main/java/.../persistence/` | `Database` (HikariCP pool), `Migrations` (Flyway API), `Transactions` (the transaction boundary) |
| `src/main/java/.../account/persistence/`, `.../ledger/persistence/` | JDBC repositories: lock, update, statement (keyset), reconcile |
| `src/main/java/.../transfer/application/JdbcTransferService.java` | One transfer = one transaction, accounts locked in ID order |
| `src/main/java/.../cli/FinflowCli.java` | `migrate [--seed]`, `transfer`, `statement`, `reconcile` |
| `src/test/java/.../testsupport/TestDatabase.java` | One `postgres:18.7-alpine` container for all `*IT` tests |
| `compose.yaml` | PostgreSQL 18.7 for running the tool by hand: container `finflow-ch10-postgres`, port `${FINFLOW_CH10_DB_PORT:-5439}` |
| `starter/src/main/java/` | The same code with five faults (Chapter 10, Table 10.2) |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| JDK | 21.0.12 and 25.0.5.1 |
| Maven | 3.9.16 through the Maven Wrapper 3.3.4 |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`), Docker 29.6.2 |
| Libraries | JDBC driver 42.7.14, HikariCP 7.1.0, Flyway 12.11.0, Logback 1.6.6, Testcontainers 2.0.5, JUnit 6.1.3, AssertJ 3.27.7 |

## Setup and verify

`JAVA_HOME` must point to JDK 21 or later. Integration tests need Docker. On Windows PowerShell, write `.\mvnw`.

```
./mvnw test                  # 174 unit tests, no Docker needed
./mvnw verify                # + 38 integration tests against PostgreSQL 18.7 (Testcontainers); about 35 s
./mvnw verify -Pstarter -Dmaven.test.failure.ignore=true   # the starter: 174 pass, 11 of 38 integration tests fail
```

What was run:

- **`./mvnw clean verify`:** on JDK 21.0.12 (35.8 s) and JDK 25.0.5.1 (34.3 s), with 174 unit and 38 integration tests passing.
- **The starter:** 11 of its 38 integration tests failed. Two faults hidden by others were each checked alone on a copy:
  - request-order locking deadlocked (`40P01`) in 3 of 3 runs;
  - string-built SQL returned Asha's account for `' or '1'='1`.

## Run the tool by hand

```
docker compose up -d --wait
./mvnw -DskipTests package
```

Then, in PowerShell:

```
$env:FINFLOW_DB_PASSWORD = "finflow-local-only"     # the lab's compose.yaml password, for this laptop only
java -jar target/finflow-ch10-database-aware-workflow-10.0.0.jar migrate --seed
java -jar target/finflow-ch10-database-aware-workflow-10.0.0.jar transfer FF00ASHA0001 FF00BENC0001 25.00 USD
java -jar target/finflow-ch10-database-aware-workflow-10.0.0.jar statement FF00ASHA0001
java -jar target/finflow-ch10-database-aware-workflow-10.0.0.jar reconcile
docker compose down -v    # -v also deletes the database's data volume (demo data only)
```

In Git Bash, use `export FINFLOW_DB_PASSWORD=finflow-local-only` instead.

Exit codes:

- **0:** done.
- **2:** refused, not found, invalid, or not reconciled.
- **64:** wrong usage or a missing setting.
- **1:** a failure such as an unreachable database.

## Not verified

- `./mvnw test` was not run with Docker stopped. No unit test references Testcontainers, so it should not need Docker, but stopping Docker would have stopped unrelated containers on the author's machine.
- macOS and Linux were not tested.
- The CI workflow carried over from Chapter 9 was not run on GitHub.
- Exercises (b) and (c) have no reference solutions.

## Troubleshooting

- **`Could not connect to the database at … password authentication failed`:** `FINFLOW_DB_PASSWORD` does not match
  `POSTGRES_PASSWORD` in `compose.yaml`.
- **Port 5439 is in use:** start Compose with `FINFLOW_CH10_DB_PORT=55439`, and set
  `FINFLOW_DB_URL=jdbc:postgresql://localhost:55439/finflow`.
- **Integration tests cannot find Docker:** start Docker Desktop. `./mvnw test` still runs without it.
- **`Migration checksum mismatch`:** an applied migration was edited. Restore it and write the next version instead.
- **`refused (duplicate-transfer)`:** a transfer with that `--id` exists. Nothing was changed.
