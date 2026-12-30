# Lab 11 — Spring Boot Foundations and Environment-Specific Configuration

Companion code for **Chapter 11** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `04-spring-boot-rest-api/ch11-boot-foundations`

> **Educational simulation.** FinFlow is not banking or payment software. The `local` profile's
> risk-check key is a visibly fake value and protects nothing.

## What this lab contains

- `TransferPolicyProperties` — per-currency transfer limits, validated at startup
- `RiskCheckProperties` — endpoint, timeouts and an API key that has no default outside `local` and is masked in `toString()`
- Profiles `local`, `test`, `prod`; secrets from environment variables or mounted files (config tree)
- `GET /api/v1/transfer-policy` — the limits in force, amounts as JSON strings
- 25 automated tests, including tests that start the real application per profile

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 8 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21) |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (Framework 7.1.1, Hibernate Validator 9.1.6, Jackson 3.1.9, JUnit Jupiter 6.1.3, Tomcat 11.0.30) |

No database and no Docker are needed for this lab.

## Run the tests

```
./mvnw verify            # macOS / Linux
.\mvnw.cmd verify        # Windows PowerShell
```

Expected: `Tests run: 25, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.
`APPLICATION FAILED TO START` blocks in the log come from the tests that prove startup fails; they are expected.

## Run the API

```
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
curl http://localhost:8080/api/v1/transfer-policy
```

Without a profile the application refuses to start and lists the missing `finflow.risk-check.*` properties.
That is intended (Chapter 11.5.6).

## Production-style configuration

| Property | Environment variable | Mounted file (under `FINFLOW_SECRETS_DIR`, default `/run/secrets/`) |
|---|---|---|
| `finflow.risk-check.base-url` | `FINFLOW_RISKCHECK_BASEURL` | `finflow/risk-check/base-url` |
| `finflow.risk-check.api-key` | `FINFLOW_RISKCHECK_APIKEY` | `finflow/risk-check/api-key` |
| `finflow.transfers.max-single-amount.USD` | `FINFLOW_TRANSFERS_MAXSINGLEAMOUNT_USD` | — |

## Deliberate failure exercise

Remove the quotes from `USD: "10000.00"` in `application.yaml` and run `./mvnw verify`.
Explain which test fails and why, using Chapter 11.3.7.

## Troubleshooting

See Chapter 11.6.5.
