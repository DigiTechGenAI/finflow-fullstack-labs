# Lab 8 — Relational Modeling, SQL, Joins, Indexes and Transactions

Companion code for **Chapter 8** of *Java Full-Stack Engineering* (DigiTechGenAI). First lab of Part III; milestone M3
is reached in Chapter 10. Repository path: `03-postgres-sql-workflow/ch08-schema-sql-transactions`

> **Educational simulation.** FinFlow is not banking software. No money moves anywhere. All names, accounts and
> amounts are fictional.

## Objective

Put FinFlow's books in PostgreSQL with constraints that refuse bad data, query them with joins and window functions,
read query plans, and move money in transactions that stay correct when two sessions collide.

## What is here

| Path | Contents |
|---|---|
| `compose.yaml` | PostgreSQL 18.7 (`postgres:18.7-alpine`), project `finflow-ch08`, container `finflow-ch08-postgres`, host port 5438 (`FINFLOW_CH08_DB_PORT`) |
| `sql/schema.sql` | Five tables, as in Chapter 12's migration V1 plus Chapter 16's `audit_event` |
| `sql/queries.sql` | Prepared statements: `customer_accounts`, `statement_lines`, `month_totals`, `history_first`, `history_after` |
| `sql/transfer.sql` | A transfer as one transaction (psql script with variables) |
| `sql/reconciliation.sql` | The `ledger_reconciliation` view |
| `sql/idempotency.sql` | Chapter 13's unique idempotency key, as a preview |
| `tests/NN_*.sql` | 61 self-checking SQL checks; `tests/fixtures/` holds helpers and seed data (200,000-row load for plans) |
| `run-tests.ps1`, `run-tests.sh` | Run every test file in a fresh database and count PASS / FAIL |
| `demo/setup.sql` | Prepares the database for the two-terminal lost-update walkthrough |
| `starter/sql/` | The same files written the usual wrong way. **The tests are meant to fail here.** |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| PostgreSQL | 18.7 (`postgres:18.7-alpine`) |
| Docker | Docker Desktop with Compose v2 (`docker compose up --wait`) |
| Shells | Windows PowerShell 5.1 and Git Bash on Windows 11. Not tried on macOS or Linux |

## Setup and verify

Docker must be running. No local PostgreSQL client is needed: `psql` runs inside the container.

```
.\run-tests.ps1              # expected: Checks: 61 passed, 0 failed; files stopped by an error: 0
.\run-tests.ps1 -Starter     # expected: Checks: 34 passed, 27 failed
./run-tests.sh               # Git Bash, macOS or Linux; add --starter for the starter
docker compose exec postgres psql -U finflow          # an interactive session
docker compose down                                   # stop and remove the container when done
```

The whole suite takes about 40 seconds, most of it loading the performance data.

## Deliberate failure exercises

1. In `sql/schema.sql`, remove `constraint ck_account_balance_non_negative`. Which checks fail, and does `transfer.sql`
   still refuse an overdraft? Why?
2. In `sql/queries.sql`, change `other.account_id <> $1` to `true`. What does the statement test report?
3. In `sql/transfer.sql`, remove `for update`. Which test fails, and what does the failing check say happened?
4. Change `history_after` to `offset` paging and run `08_performance_test.sql` alone. Read its plan with `EXPLAIN (ANALYZE)`.

## Troubleshooting

- **`port is already allocated`.** Set `FINFLOW_CH08_DB_PORT` to a free port; the tests do not use it.
- **`Could not start PostgreSQL`.** Start Docker Desktop and try again.
- **`./run-tests.sh: Permission denied`.** Run `chmod +x run-tests.sh`.
- **Git Bash rewrites `/lab/...` into a Windows path.** The script sets `MSYS_NO_PATHCONV=1`; do the same for your own `docker compose exec` commands.
- **Plan times differ from the chapter.** Expected: they depend on the machine. The tests check plan shapes only.
