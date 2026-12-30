# Lab 19 — Spring Boot Web and Persistence Testing

Companion code for **Chapter 19** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `06-backend-testing/ch19-web-persistence-tests`

> **Educational simulation.** FinFlow is not banking or payment software. The volumes used by the performance guards
> (200,000 ledger rows) are realistic enough for PostgreSQL's planner, and far smaller than a real bank's. The Keycloak
> realm in `keycloak/finflow-realm.json` contains demo users that are committed on purpose, runs over plain HTTP in
> development mode, and must never be used outside a laptop.

This lab starts from the Chapter 18 solution.

## What this lab adds to Chapter 18

- **Repository slices on real PostgreSQL** (`@DataJpaTest` + `@Import(PostgresTestcontainersConfig.class)`, no H2):
  - `LedgerEntryRepositoryIntegrationTest` (4): keyset pages, equal timestamps, microsecond rounding, empty history.
  - `DatabaseConstraintsIntegrationTest` (13): `uq_transfer_idempotency` and all nine check constraints by name,
    the ledger foreign key, valid rows accepted, and a catalogue check that no check constraint is untested.
  - `HistoryQueryPerformanceIntegrationTest` (4): seeds 200,000 ledger entries once per class, then
    - a **plan guard**: `EXPLAIN (FORMAT JSON)` of both history queries must use `ix_ledger_account_created`,
      with no `Seq Scan` and no `Sort` (no costs or timings asserted);
    - a **statement-count guard**: two pages cost two statements at page sizes 1, 20 and 100.
  - `SqlRecorder`: a test-only Hibernate `StatementInspector` that records the SQL, so failures print it.
- **Web slices** (`@WebMvcTest` + `@WebSliceSecurity`, real security rules, `@MockitoBean` services):
  `AccountControllerTest` (16), `TellerControllerTest` (4), `AdminControllerTest` (10).
- **JSON contracts** (`@JsonTest`, strict): `AccountJsonContractTest` (5), `TransferJsonContractTest` (3).
- **Bean Validation without Spring:** `CreateTransferRequestValidationTest` (20),
  `FreezeAccountRequestValidationTest` (11).
- **One production change:** `ApiExceptionHandler` now answers a parameter constraint (`size=0`) and an
  unconvertible parameter (`not-a-uuid`, `size=twenty`, a bad `Instant`) with the same Problem Details as an
  invalid body (`type` `…/validation-error`, `errors` list), without echoing the rejected value.
- **ArchUnit naming rule widened:** a test that imports `PostgresTestcontainersConfig` must be named
  `*IntegrationTest`, like a `@SpringBootTest`.
- **Chapter 18 correction:** `TransferServiceTest` now uses the real constraint name `uq_transfer_idempotency`.
- **Totals:** 347 tests. 211 fast (`test`) and 136 integration (`verify`).

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 15 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21) |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (Hibernate ORM 7.4.18, JUnit Jupiter 6.1.3, Mockito 5.24.0, AssertJ 3.27.7, Testcontainers 2.0.5) |
| ArchUnit | 1.5.1 |
| PIT | 1.30.2 with pitest-junit5-plugin 1.2.3 |
| Keycloak | 26.8.2 (`quay.io/keycloak/keycloak:26.8.2`) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Docker | 29.6.2 |

## Run the tests

```
./mvnw test                   # fast: 211 tests, no Docker
./mvnw verify                 # everything: 211 + 136 tests, Docker must be running
.\mvnw.cmd test               # Windows PowerShell
```

Expected for `verify`:

- Surefire: `Tests run: 211, Failures: 0, Errors: 0, Skipped: 0`
- Failsafe: `Tests run: 136, Failures: 0, Errors: 0, Skipped: 0`

The log contains `APPLICATION FAILED TO START` reports. They come from `SecretsHandlingTest`, which checks that a
missing secret stops the start. `HistoryQueryPerformanceIntegrationTest` prints one line,
`Seeded 200000 ledger entries in … ms`.

### Random order

```
./mvnw test "-Djunit.jupiter.testmethod.order.default=org.junit.jupiter.api.MethodOrderer`$Random" "-Djunit.jupiter.testclass.order.default=org.junit.jupiter.api.ClassOrderer`$Random" "-Djunit.jupiter.execution.order.random.seed=19"
```

That is the PowerShell form: the backtick keeps `$Random` literal. In Bash, use single quotes and no backticks.

### Mutation testing (optional, about 2–3 minutes)

```
./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage
```

The report is in `target/pit-reports/index.html`.

Keep `test-compile` in the command. PIT copies Surefire's `argLine`, which needs the property set by the dependency
plugin. Without it, PIT fails with `MINION_DIED`.

Recorded in Chapter 18: 84 mutants, 77 killed (92%). Chapter 19 adds no new unit-tested production logic, so it was
not rerun.

## The ArchUnit store

`src/test/resources/archunit.properties` keeps `freeze.store.default.allowStoreCreation=false`, so a missing store
fails the build. The store must only shrink. To refreeze deliberately (for example after moving an exception type),
set the property to `true` for one local run, review the diff of `archunit_store`, and set it back.

## Deliberate failure exercises

1. Add `src/test/resources/db/migration/V4__drop_history_index.sql` with `drop index ix_ledger_account_created;` and
   run `HistoryQueryPerformanceIntegrationTest`. Read the plan in the failure message. Remove the file afterwards.
2. In `LedgerService.history`, look up each row's counterparty with its own query. How many statements does the
   guard report for page size 20, and why that number?
3. Rename `DatabaseConstraintsIntegrationTest` to `DatabaseConstraintsTest` and run `./mvnw test`. Which rule fails?
4. Remove the `handleTypeMismatch` override from `ApiExceptionHandler`. Which web-slice tests fail?

## Troubleshooting

See Chapter 19.6.5 and Chapter 18.6.6. Most common:

- **`verify` runs no integration tests.** Failsafe's `include` is missing.
- **`UnnecessaryStubbingException`.** A `when(...)` that the test never uses: delete it rather than making it
  lenient.
- **`StoreInitializationFailedException`.** The `archunit_store` folder is missing: restore it from version control.
- **`./mvnw test` needs Docker.** A container-backed test is not named `*IntegrationTest`: `ArchitectureTest` names it.
- **The plan guard reports `Seq Scan`.** Check the `Seeded …` line and that `ANALYZE` ran.
- **A stale class keeps an ArchUnit rule failing** after you delete a test: run `./mvnw clean test`.
