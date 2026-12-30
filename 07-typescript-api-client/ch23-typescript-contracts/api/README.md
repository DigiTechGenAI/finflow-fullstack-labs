# Lab 23 (API) — the Chapter 20 application, with its OpenAPI contract

> **Chapter 23.** This folder is Lab 20's application plus springdoc-openapi 3.3.0 and the contract tests; see
> `../README.md` for what changed, how to update `../contract/openapi.json`, and this lab's test counts. The text
> below is Lab 20's README, unchanged: its numbers are Chapter 20's.

## Lab 20 — Integration, Contract and Security Testing

Companion code for **Chapter 20** of *Java Full-Stack Engineering* (DigiTechGenAI). Completes milestone **M6: FinFlow
Test Suite**.
Repository path: `07-typescript-api-client/ch23-typescript-contracts/api`

> **Educational simulation.** FinFlow is not banking or payment software. The risk-check "service" is a WireMock
> simulator with canned answers. The Keycloak realm in `keycloak/finflow-realm.json` contains demo users that are
> committed on purpose, runs over plain HTTP in development mode, and must never be used outside a laptop.

This lab starts from the Chapter 19 solution.

## What this lab adds to Chapter 19

- **Scenario 5 against the real simulator:** `RiskCheckTimeoutIntegrationTest` (10) starts `wiremock/wiremock:3.13.2`
  (the `compose.yaml` image) with `risk-check-sim/mappings` via `WireMockRiskCheck` / `WireMockRiskCheckConfig`:
  timeouts, a slow-then-fast scenario, `EMPTY_RESPONSE`, `RANDOM_DATA_THEN_CLOSE`, an empty `200`, an unknown
  decision, `400`, decline, outage. Call counts come from WireMock's admin API.
- **Contracts:**
  - `RiskCheckContractIntegrationTest` (5): every mapping file is known, every answer is understood, every client call
    matches a mapping, money travels as a decimal string. No Spring context.
  - `ProblemDetailsContractIntegrationTest` (8): one Problem Details shape for every way of failing.
- **Access matrix:** `AccessMatrixIntegrationTest` (55): 9 endpoints × 6 callers, plus a check that the matrix rows equal
  the endpoints Spring MVC serves.
- **Races:** `shared/concurrency/Race` (all threads ready before the start, 60 s deadline). The four HTTP races moved to
  `TransferConcurrencyIntegrationTest`. All races are `@Tag("concurrency")` and parameterised over
  `finflow.concurrency.rounds` (default 1).
- **Coverage:** profile `coverage` (JaCoCo 0.8.16) with floors: overall 95% lines / 80% branches; `shared.money`,
  `transfer.application`, `ledger.application` 95% / 90%. New tests for what the first report showed unreached:
  `409` and `500` handlers (`TransferControllerTest`, 2), a currency without minor units (`MoneyTest`, 1), an empty
  `200` (in the timeout class).
- **Smoke test:** `PackagedImageSmokeIntegrationTest` (3, profile `smoke`): builds the image from the `Dockerfile`, runs
  it with the `prod` profile next to PostgreSQL, WireMock and Keycloak, and calls it over HTTP with real Keycloak tokens.
- **CI:** `.github/workflows/backend-ci.yml`: fast → integration + coverage → smoke on JDK 21 and 25; the concurrency
  races nightly (25 rounds) and by hand.
- **Production changes:**
  - `ApiExceptionHandler`: errors produced by Spring MVC itself (for example `415`) get a FinFlow `type` derived from
    the status instead of `about:blank`.
  - `.dockerignore`: `!Dockerfile`, because the Java Docker client used by Testcontainers refuses to build otherwise.
- **ArchUnit naming rule widened:** a test that uses Testcontainers or `WireMockRiskCheck` directly must be named
  `*IntegrationTest`.
- **Totals:** 431 tests. 214 fast (`test`), 214 integration (`verify`), 3 smoke (`-Psmoke verify`).

## Tested versions (17 December 2026)

| Tool | Version |
|---|---|
| JDK | 21.0.12 and 25.0.5.1, Microsoft Build of OpenJDK (compile target 21) |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.0 (JUnit Jupiter 6.1.3, Mockito 5.24.0, AssertJ 3.27.7, Testcontainers 2.0.5) |
| JaCoCo | 0.8.16 |
| ArchUnit | 1.5.1 |
| PIT | 1.30.2 with pitest-junit5-plugin 1.2.3 |
| WireMock | 3.13.2 (`wiremock/wiremock:3.13.2`) |
| Keycloak | 26.8.2 (`quay.io/keycloak/keycloak:26.8.2`) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Docker | 29.6.2 |

## Run the tests

```
./mvnw test                      # fast: 214 tests, no Docker
./mvnw verify                    # fast + integration: 214 + 214 tests, Docker must be running
./mvnw -Pcoverage verify         # the same, plus the JaCoCo report and floors
./mvnw -Psmoke verify            # packages the jar, builds the image, runs the 3 smoke journeys
.\mvnw.cmd test                  # Windows PowerShell
```

Expected for `-Pcoverage clean verify`:

- Surefire: `Tests run: 214, Failures: 0, Errors: 0, Skipped: 0`
- Failsafe: `Tests run: 214, Failures: 0, Errors: 0, Skipped: 0`
- `All coverage checks have been met.`
- Report: `target/site/jacoco/index.html`

Measured on the author's laptop: 6 min 47 s on JDK 21, 6 min 49 s on JDK 25, 2 min 26 s for the smoke profile.

The log contains `APPLICATION FAILED TO START` reports. They come from `SecretsHandlingTest`, which checks that a
missing secret stops the start. A stack trace for `IllegalStateException: connection to db-primary.internal:5432
refused` comes from `TransferControllerTest`: the `500` handler logs the cause on purpose.

### The repeated concurrency job

```
./mvnw verify "-Dtest=none" "-Dsurefire.failIfNoSpecifiedTests=false" "-Dgroups=concurrency" "-Dfinflow.concurrency.rounds=25"
```

Expected: `Tests run: 176, Failures: 0` (4 HTTP races and 3 service races × 25 rounds, plus one single test). About
2–3 minutes.

### Mutation testing (optional)

```
./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage
```

## The CI workflow

`.github/workflows/backend-ci.yml` assumes this folder is the root of a GitHub repository. Every command in it was run
locally on JDK 21 and 25. **It has not been run on GitHub:** treat your first push as its first run, and read the log.

## Deliberate failure exercises

1. Add `GET /api/v1/accounts/{accountId}/statement` to `AccountController` and run `AccessMatrixIntegrationTest`.
2. In `SecurityConfiguration`, add `"ADMIN"` to the roles allowed on `/api/v1/accounts/*`. Which matrix cells fail,
   and why `404` rather than `200`?
3. Set `RiskCheckClientConfiguration.MAX_RETRIES` to `0` and run `RiskCheckTimeoutIntegrationTest`.
4. Add a mapping file `risk-check-sim/mappings/review.json` answering `{"decision":"REVIEW"}` and run
   `RiskCheckContractIntegrationTest`.
5. Make `AccountService.lockForTransfer` lock the source first and the destination second, then run the concurrency
   job with 5 rounds.
6. Set the overall branch floor to `0.85` and run `./mvnw -Pcoverage verify`.

## Troubleshooting

See Chapter 20.6.6. Most common:

- **`Dockerfile is excluded by pattern '*' in .dockerignore file`.** The `!Dockerfile` line is missing.
- **`"baseDirectory" is null`** when building the image: give `withDockerfile` an absolute path.
- **The smoke test's API never becomes ready.** Run `./mvnw -Psmoke verify`, not `-Dit.test=...` without `package`:
  the image needs `target/finflow-api-*.jar`.
- **JaCoCo reports no data.** A plugin's `argLine` uses `${argLine}` instead of `@{argLine}`.
- **The rounds property has no effect.** Failsafe's `systemPropertyVariables` must pass it on to the test JVM.
- **A race fails with "did not finish within PT1M".** A deadlock or a hang: read the PostgreSQL log in the test
  output, and check the lock order.
