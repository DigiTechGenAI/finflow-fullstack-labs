# Lab 18 — Test Design, JUnit and Mockito

Companion code for **Chapter 18** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `06-backend-testing/ch18-junit-mockito`

> **Educational simulation.** FinFlow is not banking or payment software. The test strategy here is sized for a
> book project. The Keycloak realm in `keycloak/finflow-realm.json` contains demo users that are committed on purpose,
> runs over plain HTTP in development mode, and must never be used outside a laptop.

This lab starts from the Chapter 17 API. The BFF side lab stays in Chapter 17 and is not carried forward.

## What this lab adds to Chapter 17

- **Two speeds.**
  - `./mvnw test` runs the fast tests: unit tests, small configuration contexts and architecture rules. It needs no
    Docker.
  - `./mvnw verify` adds every `*IntegrationTest`, run by Failsafe.
  - `TransactionBoundaryLearningTest` is renamed `TransactionBoundaryLearningIntegrationTest`.
- **Mockito loaded as a Java agent** (Mockito Javadoc section 0.3): `maven-dependency-plugin:properties` plus
  `-javaagent:${org.mockito:mockito-core:jar}`. The "self-attaching" warnings are gone.
- **`AccountOwners` interface.** Its implementation, `account/persistence/JdbcAccountOwners`, holds the two owner
  queries that used to live inside `AccountAccessPolicy`. The SQL is unchanged.
- **New and extended unit tests: 54 in total.**
  - Access policy: 16, as a decision table.
  - Duplicate-transfer prevention at service level: 8 in `TransferProcessorTest`, 5 in `TransferServiceTest`.
  - Lock-taking contract: 4.
  - Freezing: 6.
  - Audit search rules: 9.
  - Architecture rules: 6.
- **ArchUnit 1.5.1** (`ArchitectureTest`) enforces the module rules and the test-naming rule. The `shared` module's
  existing dependencies on feature modules are frozen in `src/test/resources/archunit_store`: new ones fail the
  build.
- **Optional mutation testing** with PIT 1.30.2 and pitest-junit5-plugin 1.2.3 (profile `mutation`).
- **Totals:** 257 tests. 142 fast (`test`) and 115 integration (`verify`).

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 12 December 2026 on 4.2.0)

PIT re-run on 4.2.1 on 22 December 2026: 84 mutations, 77 killed (92%), test strength 100%, as before.

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21) |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (JUnit Jupiter 6.1.3, Mockito 5.24.0, AssertJ 3.27.7, Testcontainers 2.0.5) |
| ArchUnit | 1.5.1 |
| PIT | 1.30.2 with pitest-junit5-plugin 1.2.3 |
| Keycloak | 26.8.2 (`quay.io/keycloak/keycloak:26.8.2`) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Docker | 29.6.2 |

## Run the tests

```
./mvnw test                   # fast: 142 tests, no Docker
./mvnw verify                 # everything: 142 + 115 tests, Docker must be running
.\mvnw.cmd test               # Windows PowerShell
```

Expected for `verify`:

- Surefire: `Tests run: 142, Failures: 0, Errors: 0, Skipped: 0`
- Failsafe: `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`

The log contains `APPLICATION FAILED TO START` reports. They come from `SecretsHandlingTest`, which checks that a
missing secret stops the start.

### Random order

```
./mvnw test "-Djunit.jupiter.testmethod.order.default=org.junit.jupiter.api.MethodOrderer`$Random" "-Djunit.jupiter.testclass.order.default=org.junit.jupiter.api.ClassOrderer`$Random" "-Djunit.jupiter.execution.order.random.seed=2026"
```

That is the PowerShell form: the backtick keeps `$Random` literal. In Bash, use single quotes and no backticks.

### Mutation testing (optional, about 2–3 minutes)

```
./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage
```

The report is in `target/pit-reports/index.html`.

Keep `test-compile` in the command. PIT copies Surefire's `argLine`, which needs the property set by the dependency
plugin. Without it, PIT fails with `MINION_DIED`.

Recorded result: 84 mutants, 77 killed (92%), test strength 100%, 7 without coverage. The 7 are thin delegations
that the integration tests own.

## The ArchUnit store

`src/test/resources/archunit.properties` keeps `freeze.store.default.allowStoreCreation=false`, so a missing store
fails the build. The store must only shrink. To refreeze deliberately (for example after moving an exception type),
set the property to `true` for one local run, review the diff of `archunit_store`, and set it back.

## Deliberate failure exercises

1. In `TransferProcessor.findEarlierResult`, skip the fingerprint check. Run `./mvnw test`. Which test fails?
2. In `AccountService.lockForTransfer`, lock source and destination with two separate calls. Why does Mockito
   report a `PotentialStubbingProblem`?
3. Change the limit check from `> 0` to `>= 0`. Which test, added because of mutation testing, catches it?
4. Add a field of type `com.digitechgenai.finflow.transfer.domain.Transfer` to any class in
   `shared.web`, and run `./mvnw test -Dtest=ArchitectureTest`.

## Troubleshooting

See Chapter 18.6.6. Most common:

- **`verify` runs no integration tests.** Failsafe's `include` is missing.
- **`UnnecessaryStubbingException`.** A `when(...)` that the test never uses: delete it rather than making it
  lenient.
- **`StoreInitializationFailedException`.** The `archunit_store` folder is missing: restore it from version control.
