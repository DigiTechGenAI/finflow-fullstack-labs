# Lab 16 — Authorization, Roles and Domain-Level Protection

Companion code for **Chapter 16** of *Java Full-Stack Engineering* (DigiTechGenAI).
Repository path: `05-spring-security/ch16-authorization-ownership`

> **Educational simulation.** FinFlow is not banking or payment software. Its access rules, branch model and
> audit trail are simplified for teaching. The Keycloak realm in `keycloak/finflow-realm.json` contains demo
> users whose passwords are committed on purpose, runs over plain HTTP in development mode, and must never be
> used outside a laptop.

## What this lab adds to Chapter 15

- Account endpoints: `GET /api/v1/accounts`, `GET /api/v1/accounts/{id}`, `GET /api/v1/accounts/{id}/transactions`
- `AccountAccessPolicy`, applied with `@PreAuthorize` on `AccountQueries`: customers see their own accounts,
  tellers the accounts of customers in their branches
- Another customer's account answers `404 account-not-found`, exactly like a missing one (`@HandleAuthorizationDenied`)
- Tellers: branch from the Keycloak group `/branches/<code>` (token claim `groups`); `GET /api/v1/teller/customers/{id}/accounts`
- Admins: `POST /api/v1/admin/accounts/{id}/freeze` (reason code + case reference) and `GET /api/v1/admin/audit-events`
- Append-only `audit_event` table (migration `V3`): denials and teller reads in their own transaction; transfers and
  freezes in the same transaction as the change
- A token must carry exactly one FinFlow role (`403 caller-role-invalid` otherwise)
- 175 tests: 50 new (access 37, admin 8, method-security learning 3, Keycloak 2) and the 125 carried from Chapter 15

## Tested versions (22 December 2026 on Spring Boot 4.2.1, JDK 21.0.12; first tested 9 December 2026 on 4.2.0)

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
./mvnw verify            # macOS / Linux
.\mvnw.cmd verify        # Windows PowerShell
```

Expected: `Tests run: 175, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`. Docker must be running.
`KeycloakIntegrationTest` starts a Keycloak container; allow a few minutes on the first run while the image downloads.

## Demo users

| User | Password | Realm role | Scope |
|---|---|---|---|
| `asha` | `asha-demo-only` | CUSTOMER | Asha Verma, branch BR-EAST (USD and EUR accounts) |
| `ben` | `ben-demo-only` | CUSTOMER | Ben Carter, branch BR-WEST (USD account) |
| `nora` | `nora-demo-only` | CUSTOMER | no FinFlow customer: `403 customer-profile-missing` |
| `tina` | `tina-demo-only` | TELLER | group `/branches/BR-EAST`: can serve Asha, not Ben |
| `adam` | `adam-demo-only` | ADMIN | can freeze accounts and search the audit trail; cannot read accounts |

## Run the API from the IDE

```
docker compose up -d                                   # PostgreSQL, risk-check simulator, Keycloak (port 8180)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Get a token as in Lab 15 (Device Authorization Grant, client `finflow-cli`), signing in as the user you want.
Then, for example:

```
curl -s http://localhost:8080/api/v1/accounts -H "Authorization: Bearer <asha's access_token>"
curl -s http://localhost:8080/api/v1/accounts/bbbbbbbb-0000-4000-8000-000000000001 -H "Authorization: Bearer <asha's access_token>"
                                                      # 404: Ben's account
curl -s -X POST http://localhost:8080/api/v1/admin/accounts/bbbbbbbb-0000-4000-8000-000000000001/freeze \
  -H "Authorization: Bearer <adam's access_token>" -H "Content-Type: application/json" \
  -d '{"reasonCode":"SUSPECTED_FRAUD","caseReference":"CASE-1042"}'
curl -s "http://localhost:8080/api/v1/admin/audit-events?size=20" -H "Authorization: Bearer <adam's access_token>"
```

## Upgrading a Chapter 15 database

`V3__branches_and_audit.sql` gives existing customers the branch `UNASSIGNED`, which no teller can see. The
repeatable seed then assigns the two demo customers. In your own data, assign branches deliberately. Checked by hand
in Chapter 16.5.9, starting from a running Chapter 15 stack.

Keycloak in this stack keeps its data inside the container. After `git pull`, recreate it so that the new realm file
(with the branch groups) is imported: `docker compose up -d --force-recreate keycloak`.

## Run the whole stack in containers

```
./mvnw clean package
docker compose --profile app up -d --build
```

## Deliberate failure exercise

In `AccountQueries`, remove `@HandleAuthorizationDenied` from `history(...)` and run `./mvnw verify`. Which matrix
rows fail, with which status, and why does that matter (Chapter 16.3.2)? Then remove `@EnableMethodSecurity` from
`SecurityConfiguration` instead and compare.

## Troubleshooting

See Chapter 16.6.6. Most common: Keycloak not recreated after the realm change (tellers get `403 teller-scope-missing`
because the token has no `groups` claim), customers still `UNASSIGNED`, and Docker not running.
