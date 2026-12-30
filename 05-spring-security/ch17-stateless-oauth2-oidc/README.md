# Lab 17 — Stateless REST Security, OAuth2/OIDC and Secure Operations

Companion code for **Chapter 17** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `05-spring-security/ch17-stateless-oauth2-oidc`

> **Educational simulation.** FinFlow is not banking or payment software. The OWASP mapping in Chapter 17 is a
> learning exercise, not a security assessment. The Keycloak realm in `keycloak/finflow-realm.json` contains demo
> users and a BFF client secret that are committed on purpose, runs over plain HTTP in development mode, and must
> never be used outside a laptop.

## What this lab adds to Chapter 16

- CORS for the Angular app: exact origins from `finflow.cors.allowed-origins` (empty by default, `http://localhost:4200`
  in the local profile), validated at start-up; methods GET and POST; exposed `Location`, `Retry-After`,
  `Idempotent-Replayed`, `WWW-Authenticate`; no credentials mode
- Security headers for a JSON API on every response: Spring Security's defaults plus
  `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, `Referrer-Policy: no-referrer`,
  `Cross-Origin-Resource-Policy: same-origin`
- Token rules pinned by tests: RS256 only (`jws-algorithms`), 60 seconds of clock skew, a new signing key picked up
  without a restart
- A build check that shared configuration contains no credentials, and a test of mounted secret files
- `bff/`: a separate Backend-for-Frontend side lab (see below), and its Keycloak client `finflow-bff`
- API: 203 tests, 28 new (browser security 15, CORS origins 9, secrets 4). BFF: 9 tests

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 10 December 2026 on 4.2.0)

| Tool | Version |
|---|---|
| JDK | 21.0.12 (compile target 21); 21.0.13 in the image |
| Maven | 3.9.16 via Maven Wrapper |
| Spring Boot | 4.2.1 (Spring Security 7.2.1, Framework 7.1.1, Testcontainers 2.0.5) |
| Keycloak | 26.8.2 (`quay.io/keycloak/keycloak:26.8.2`) |
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Docker | 29.6.2 |

## Run the tests

```
./mvnw verify                 # the API (this folder)
cd bff && ./mvnw verify       # the BFF
.\mvnw.cmd verify             # Windows PowerShell, in either folder
```

Expected: `Tests run: 203, Failures: 0, Errors: 0, Skipped: 0` for the API and 9 passing tests for the BFF. Docker
must be running; both suites start Keycloak in a container. The API build log contains one
`APPLICATION FAILED TO START` report: that is `SecretsHandlingTest` checking that a missing secret stops the start.

## Demo users

As in Lab 16: `asha` and `ben` (customers), `nora` (customer without a FinFlow profile), `tina` (teller, BR-EAST),
`adam` (admin). Passwords are `<name>-demo-only`.

## Run the API and check CORS

```
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
curl -i -X OPTIONS http://localhost:8080/api/v1/transfers \
  -H "Origin: http://localhost:4200" \
  -H "Access-Control-Request-Method: POST" \
  -H "Access-Control-Request-Headers: authorization,content-type,idempotency-key"
```

Expected: `200` with `Access-Control-Allow-Origin: http://localhost:4200`. With `-H "Origin: https://evil.example"`:
`403 Invalid CORS request`. Keycloak in Compose keeps its data inside the container: after pulling this lab,
recreate it so that the realm with the `finflow-bff` client is imported (`docker compose up -d --force-recreate keycloak`).

## The BFF side lab (`bff/`)

A separate Spring Boot application. The browser signs in through it and gets only an `HttpOnly` session cookie;
calls to `/api/**` are passed on to the FinFlow API with the user's access token.

```
docker compose --profile app up -d --build        # API on 8080, Keycloak on 8180
cd bff
FINFLOW_BFF_CLIENT_SECRET=bff-local-only-not-a-secret ./mvnw spring-boot:run
# Windows PowerShell: $env:FINFLOW_BFF_CLIENT_SECRET='bff-local-only-not-a-secret'; .\mvnw.cmd spring-boot:run
```

Open `http://localhost:8090/oauth2/authorization/keycloak` and sign in. Then, from that origin, `fetch('/api/v1/accounts')`.
POSTs need the `X-XSRF-TOKEN` header with the value of the `XSRF-TOKEN` cookie. `POST /logout` (with that header)
answers `202`; send the browser to the URL in its `Location` header to end the Keycloak session too.

If port 8090 is taken on your machine, set `FINFLOW_BFF_PORT` and change the client's redirect URI and post-logout
URI to match, in `keycloak/finflow-realm.json` or with Keycloak's admin CLI.

## Deliberate failure exercise

In `SecurityConfiguration`, comment out `.cors(Customizer.withDefaults())` and run
`./mvnw verify -Dtest=BrowserSecurityIntegrationTest`. Which tests fail, and why does the preflight not even reach the
CORS rules (Chapter 17.4.1)? Then set `finflow.cors.allowed-origins: "*"` in the local profile and start the
application.

## Troubleshooting

See Chapter 17.6.5. Most common: the page's origin differs from the configured one by port or scheme, a request header
the app sends is not allowed (the preflight answers `200` and the browser blocks the request; read the console), and
Keycloak not recreated after the realm change (the BFF gets "Invalid parameter: redirect_uri").
