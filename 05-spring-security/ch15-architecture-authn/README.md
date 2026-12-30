# Lab 15 — Security Architecture and Authentication

Companion code for **Chapter 15** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `05-spring-security/ch15-architecture-authn`

> **Educational simulation.** FinFlow is not banking or payment software. The Keycloak realm in
> `keycloak/finflow-realm.json` contains demo users whose passwords are committed on purpose,
> runs over plain HTTP in development mode, and must never be used outside a laptop.

## What this lab adds to Chapter 14

- FinFlow is an OAuth2 resource server. Keycloak issues the tokens; the API checks signature, issuer,
  audience (`finflow-api`) and expiry, and maps Keycloak realm roles to `ROLE_*` authorities.
- The Chapter 13 `X-Demo-Customer-Id` header is gone. The acting customer is found from the token's `sub`
  through `customer.external_subject`.
- `401` and `403` as Problem Details with `traceId`; `403 customer-profile-missing` for a signed-in user
  without a FinFlow customer
- Deny by default; no HTTP session; actuator health and info open, other actuator endpoints `ADMIN` only
- Keycloak 26.8.2 in `compose.yaml`, with the realm imported on first start
- 125 tests: 24 new (security 14, signing keys unavailable 2, Keycloak 4, password encoding 4) and the 101 carried from Chapter 14
- An unreachable Keycloak gives `503 authentication-unavailable` with `Retry-After`, not a bare `500`; every rejection writes one log line with its `traceId`

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 9 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21); 21.0.13 in the image |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (Spring Security 7.2.1, Framework 7.1.1, Nimbus JOSE + JWT 10.9.1, Testcontainers 2.0.5) |
| Keycloak | 26.8.2 (`quay.io/keycloak/keycloak:26.8.2`) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Docker | 29.6.2 |

## Run the tests

```
./mvnw verify            # macOS / Linux
.\mvnw.cmd verify        # Windows PowerShell
```

Expected: `Tests run: 125, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`. Docker must be running. `KeycloakIntegrationTest` starts a
Keycloak container; allow a few minutes on the first run while the image downloads.

## Demo users

| User | Password | Realm role | FinFlow customer |
|---|---|---|---|
| `asha` | `asha-demo-only` | CUSTOMER | Asha Verma (USD and EUR accounts) |
| `ben` | `ben-demo-only` | CUSTOMER | Ben Carter (USD account) |
| `nora` | `nora-demo-only` | CUSTOMER | none: shows `403 customer-profile-missing` |
| `tina` | `tina-demo-only` | TELLER | none (Chapter 16) |
| `adam` | `adam-demo-only` | ADMIN | none (Chapter 16) |

## Run the API from the IDE

```
docker compose up -d                                   # PostgreSQL, risk-check simulator, Keycloak (port 8180)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

## Get a token on the command line (Device Authorization Grant)

```
curl -s -X POST http://localhost:8180/realms/finflow/protocol/openid-connect/auth/device \
  -d client_id=finflow-cli -d scope=openid
```

Open the `verification_uri_complete` from the answer in a browser, sign in as `asha`, and approve. Then exchange
the `device_code` for a token:

```
curl -s -X POST http://localhost:8180/realms/finflow/protocol/openid-connect/token \
  -d grant_type=urn:ietf:params:oauth:grant-type:device_code \
  -d client_id=finflow-cli -d device_code=<device_code>
```

Use the `access_token` (valid for five minutes):

```
curl -i -X POST http://localhost:8080/api/v1/transfers \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 6d0f3a2e-1b7c-4e9a-8f51-c2d4e6a8b0f3" \
  -d '{"sourceAccountId":"aaaaaaaa-0000-4000-8000-000000000001","destinationAccountId":"bbbbbbbb-0000-4000-8000-000000000001","amount":"25.00","currency":"USD","reference":"Lab 15"}'
```

The realm has no client that allows the password grant, by design (Chapter 15.3.4).

## Run the whole stack in containers

```
./mvnw clean package
docker compose --profile app up -d --build
```

Keycloak's issuer is fixed to `http://localhost:8180/realms/finflow` (`KC_HOSTNAME`), so tokens obtained on the
host are accepted by the API container, which fetches the signing keys from `http://keycloak:8080`.
If you change `FINFLOW_KEYCLOAK_PORT`, both follow automatically.

## Deliberate failure exercise

In `application.yaml`, remove the `audiences: finflow-api` line and run `./mvnw verify`. Explain which tests fail
and why, using Chapter 15.3.4 and the `partner-portal` client.

## Troubleshooting

See Chapter 15.6.5. Most common: Keycloak still starting (a valid token gets `503 authentication-unavailable` until the API can fetch Keycloak's keys; once fetched, keys are cached and tokens keep working while Keycloak restarts),
an issuer mismatch after changing ports, and Docker not running.
