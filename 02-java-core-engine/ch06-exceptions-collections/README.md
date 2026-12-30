# Lab 6 — Robust Exception Handling, Collections and Generics

Companion code for **Chapter 6** of *Java Full-Stack Engineering* (DigiTechGenAI). Part II, milestone M2 (reached in
Chapter 7). Starts from the Chapter 5 lab.
Repository path: `02-java-core-engine/ch06-exceptions-collections`

> **Educational simulation.** FinFlow is not banking software. No money moves anywhere. All names, accounts and
> amounts are fictional.

## Objective

Give FinFlow's rules their own exceptions with stable codes, keep accounts and ledger entries in deliberately chosen
collections, make a transfer all-or-nothing without a database, and use generics without raw types.

## What is here

| Path | Contents |
|---|---|
| `src/main/java/.../shared/error/` | `BusinessRuleViolationException`, `ResourceNotFoundException`: unchanged from Chapters 12–20 |
| `src/main/java/.../account/domain/` | Chapter 5's account, now throwing domain exceptions; five exceptions copied from Chapter 20; `AccountNotEmptyException` (Chapter 6 only) |
| `src/main/java/.../ledger/application/InMemoryLedger.java` | Accounts in a `HashMap`, entries in an append-only list; `transfer`, `entries`, `history` (pages), `reconcile` |
| `src/main/java/.../shared/collect/` | `Page<T>` and `Identified<K>` with the bounded generic `indexById` |
| `src/main/java/.../account/importer/` | CSV import of opening balances with a checked exception |
| `src/main/java/.../demo/TransferDemo.java` | The boundary: exceptions become messages and exit codes |
| `data/` | `opening-balances.csv` and `transfers.txt` for the demo (fictional) |
| `src/test/java/` | 131 tests (table in the chapter, section 6.6.1) |
| `starter/src/main/java/` | Generic `RuntimeException`s, debit-before-check, `catch (Exception e) { return null; }`, a live internal list, a raw `Page`, a swallowed `IOException`, `printStackTrace`. **The tests are meant to fail here.** |
| `jdk25/NotEmptyCheck.java` | JDK 25 only: an exception that checks its argument before `super(...)` (JEP 513) |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| JDK | 21.0.12 and 25.0.5.1 (code compiled with `--release 21`, `-Xlint:all,-serial`, warnings as errors) |
| Maven | 3.9.16 through the Maven Wrapper 3.3.4 |
| JUnit / AssertJ | 6.1.3 / 3.27.7 |

## Setup and verify

`JAVA_HOME` must point to JDK 21 or later. On Windows PowerShell write `.\mvnw` instead of `./mvnw`.

```
./mvnw test                 # expected: Tests run: 131, Failures: 0
./mvnw test -Pstarter       # expected: Tests run: 131, Failures: 15 (and compiler warnings)
./mvnw compile
java -cp target/classes com.digitechgenai.finflow.demo.TransferDemo data/opening-balances.csv data/transfers.txt
java -cp target/classes jdk25/NotEmptyCheck.java      # JDK 25 only
```

## Deliberate failure exercises

1. In `InMemoryLedger.transfer`, delete `destination.checkCredit(amount);`. Which test fails, and what state does it
   find?
2. Change `entries()` to `return Collections.unmodifiableList(entries);`. Which test fails, and why does the
   `clear()` assertion still pass?
3. In `OpeningBalanceImport.load`, drop `ex` from the new exception. Which test fails?
4. Add `catch (Exception unexpected) { outcome = "error"; }` to the demo. Which test fails? Why does
   `anUnexpectedProblemIsNotSwallowed` still pass, and what script line would the catch-all now hide?

## Troubleshooting

- **`./mvnw: Permission denied` on macOS or Linux.** Zip files do not keep the executable flag: run `chmod +x mvnw`.
- **The build fails with a compiler warning.** Warnings are errors in this lab (`failOnWarning`). Fix the warning;
  add `@SuppressWarnings` only with a comment saying why.
- **`SharedCodeIdentityTest` fails after editing an exception.** Those files are shared with Chapters 12–20.
- **`java jdk25/NotEmptyCheck.java` says "call to super must be first statement".** You are running JDK 21.
