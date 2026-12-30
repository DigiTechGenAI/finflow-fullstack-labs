# Lab 7 — Functional Java and Modern Platform Features

Companion code for **Chapter 7** of *Java Full-Stack Engineering* (DigiTechGenAI). Reaches milestone
**M2: FinFlow Core Engine**. Starts from the Chapter 6 lab.
Repository path: `02-java-core-engine/ch07-functional-modern-java`

> **Educational simulation.** FinFlow is not banking software. No money moves anywhere, and the risk check is a
> simulator that only waits. All names, accounts and amounts are fictional.

## Objective

Report transfer outcomes as a sealed type, build statements and analytics with streams, and run blocking risk checks
on virtual threads, measuring when that helps.

## What is here

| Path | Contents |
|---|---|
| `src/main/java/.../transfer/domain/` | `TransferRequest`; sealed `TransferOutcome` (`Completed`, `Refused`, `NotFound`, `Invalid`) |
| `src/main/java/.../ledger/application/InMemoryLedger.java` | Chapter 6's ledger plus `attempt(...)` and `journal()` |
| `src/main/java/.../ledger/statement/` | Monthly `AccountStatement` with running balances |
| `src/main/java/.../ledger/analytics/` | Refusals by code, volume per currency, busiest accounts |
| `src/main/java/.../risk/` | `RiskCheck`, `SimulatedRiskCheck`, `BatchRiskChecker` (one virtual thread per check) |
| `src/main/java/.../demo/ThreadingComparison.java` | Timings: platform pool vs virtual threads, blocking vs CPU-bound. Asserts nothing |
| `src/test/java/` | 153 tests: Chapter 6's 131 and 22 new (table in the chapter, section 7.6) |
| `starter/src/main/java/` | Chapter 6 solved, plus Chapter 7's code written the usual wrong way: not-found reported as refused, `toMap` without filtering, `double` totals, `parallelStream()`, a fixed pool of 10. **The tests are meant to fail here.** |
| `jdk25/RunningBalanceCheck.java` | JDK 24 or later: running balance with `Gatherers.scan` |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| JDK | 21.0.12 and 25.0.5.1 (code compiled with `--release 21`, `-Xlint:all,-serial`, warnings as errors) |
| Maven | 3.9.16 through the Maven Wrapper 3.3.4 |
| JUnit / AssertJ | 6.1.3 / 3.27.7 |

## Setup and verify

`JAVA_HOME` must point to JDK 21 or later. On Windows PowerShell write `.\mvnw` instead of `./mvnw`.

```
./mvnw test                 # expected: Tests run: 153, Failures: 0
./mvnw test -Pstarter       # expected: Tests run: 153, Failures: 6, Errors: 4
./mvnw compile
java -cp target/classes com.digitechgenai.finflow.demo.TransferDemo data/opening-balances.csv data/transfers.txt
java -cp target/classes com.digitechgenai.finflow.demo.ThreadingComparison     # about 15 seconds
java -cp target/classes jdk25/RunningBalanceCheck.java                         # JDK 24 or later
```

## Deliberate failure exercises

1. Add a fifth record, `Pending`, to `TransferOutcome`'s `permits` list. Which files stop compiling, and why is that
   what you want?
2. Add `default -> "unknown"` to the demo's switch, then repeat exercise 1. What changes?
3. In `StatementBuilder`, delete the `myTransfers` filter. Which tests fail, and with what message?
4. In `BatchRiskChecker`, replace `newVirtualThreadPerTaskExecutor()` with `newCachedThreadPool()`. Which test fails?
   Run `ThreadingComparison` with a cached pool and compare.

## Troubleshooting

- **`./mvnw: Permission denied` on macOS or Linux.** Run `chmod +x mvnw`.
- **`ThreadingComparison` numbers differ from the chapter.** They depend on the machine; only the shape matters.
- **`RunningBalanceCheck.java` says "cannot find symbol Gatherers".** You are running JDK 21; gatherers need JDK 24+.
