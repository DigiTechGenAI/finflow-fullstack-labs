# Lab 5 — Java Program Structure, Control Flow, OOP and Utility Operations

Companion code for **Chapter 5** of *Java Full-Stack Engineering* (DigiTechGenAI). First lab of Part II
(milestone M2, reached in Chapter 7).
Repository path: `02-java-core-engine/ch05-domain-model`

> **Educational simulation.** FinFlow is not banking software. No money moves anywhere. All names, accounts and
> amounts are fictional.

## Objective

Model money exactly (`Money`), identify accounts with a type (`AccountId`), and protect an account's rules inside
the class (`Account`). Plain Java 21: no Spring, no database.

## What is here

| Path | Contents |
|---|---|
| `src/main/java/.../shared/money/Money.java`, `InvalidMoneyException.java` | The value object used unchanged by Chapters 12–20 |
| `src/main/java/.../account/domain/AccountStatus.java` | Also unchanged from Chapters 12–20 |
| `src/main/java/.../account/domain/AccountId.java` | A record around a UUID, with strict parsing |
| `src/main/java/.../account/domain/Account.java` | No setters; `credit`, `debit`, `freeze`, `close` enforce the rules |
| `src/main/java/.../demo/AccountDemo.java` | A command-line walk through the rules (switch expressions, a text block) |
| `src/test/java/` | 75 JUnit tests (table in the chapter, section 5.6.1) |
| `starter/src/main/java/` | The same classes written the usual wrong way: `double`, silent `HALF_UP`, setters, an `if` chain that forgets `CLOSED`. **The tests are meant to fail here.** |
| `jdk25/` | JDK 25 only: `MoneyCheck.java` (compact source file, JEP 512), `InsufficientFunds.java` (JEP 513 and 511). Not part of the Maven build |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| JDK | 21.0.12 and 25.0.5.1 (code compiled with `--release 21`) |
| Maven | 3.9.16 through the Maven Wrapper 3.3.4 (`mvnw`) |
| JUnit / AssertJ | 6.1.3 / 3.27.7 |
| maven-compiler-plugin / maven-surefire-plugin | 3.16.0 / 3.6.1 |

## Setup and verify

`JAVA_HOME` must point to JDK 21 or later. On Windows PowerShell write `.\mvnw` instead of `./mvnw`.

```
./mvnw test                 # expected: Tests run: 75, Failures: 0
./mvnw test -Pstarter       # expected: Tests run: 75, Failures: 46
./mvnw compile
java -cp target/classes com.digitechgenai.finflow.demo.AccountDemo
java jdk25/MoneyCheck.java  # JDK 25 only
java jdk25/InsufficientFunds.java
```

The first run downloads Maven and the test libraries.

## Deliberate failure exercises

1. In `Account.canMoveMoney`, replace `case FROZEN, CLOSED -> false;` with `case FROZEN -> false;`. What does the
   compiler say? Now add `default -> true;` instead. Which test catches it?
2. In `Money`'s compact constructor, replace `RoundingMode.UNNECESSARY` with `RoundingMode.HALF_UP` and delete the
   decimal-places check. Which tests fail?
3. Add `public void setBalance(Money balance)` to `Account`. Which test fails?
4. Add a field `private double rate;` anywhere under `src/main/java`. Which test fails, and why does a comment
   mentioning `double` not fail it?

## Troubleshooting

- **`./mvnw: Permission denied` on macOS or Linux.** Zip files do not keep the executable flag: run `chmod +x mvnw`.
- **`JAVA_HOME` not set / wrong version.** `./mvnw -v` shows the JDK Maven uses.
- **`SharedCodeIdentityTest` fails after editing `Money.java`.** That is the point: `Money` is shared with
  Chapters 12–20. Revert the change, or change those labs too and update the hash.
- **`java jdk25/MoneyCheck.java` reports "unnamed classes are a preview feature".** You are running JDK 21.
