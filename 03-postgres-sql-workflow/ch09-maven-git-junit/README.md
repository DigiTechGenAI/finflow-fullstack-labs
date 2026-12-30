# Lab 9 — Maven, Git and JUnit Foundations

Companion code for **Chapter 9** of *Java Full-Stack Engineering* (DigiTechGenAI). Works toward milestone
**M3: FinFlow SQL Workflow**, which Chapter 10 reaches. Starts from the Chapter 7 lab; the domain code is unchanged.
Repository path: `03-postgres-sql-workflow/ch09-maven-git-junit`

> **Educational simulation.** FinFlow is not banking software. No money moves anywhere. All names, accounts and
> amounts are fictional.

## Objective

A build that behaves the same on every machine. It needs:

- a checksummed Maven Wrapper;
- pinned plugins and an enforcer;
- unit tests in `test` and integration tests against the packaged jar in `verify`;
- tests in random order;
- repository hygiene;
- two Git practice exercises;
- a first CI workflow.

## What is here

| Path | Contents |
|---|---|
| `pom.xml` | JUnit BOM import; 12 plugins pinned in `pluginManagement` (the versions Spring Boot 4.2.0 manages, plus site 3.12.1); enforcer rules; surefire for `*Test`, failsafe for `*IT`; jar manifest |
| `.mvn/wrapper/maven-wrapper.properties` | Maven 3.9.16 with `distributionSha256Sum` |
| `src/test/resources/junit-platform.properties` | Random class and method order, seed `20261218` |
| `src/test/java/.../demo/TransferDemoJarIT.java` | Runs the packaged jar with `java -jar` (4 tests) |
| `src/test/java/.../account/domain/AccountTest.java` | Grouped with `@Nested` |
| `src/test/java/.../transfer/TransferOutcomeTest.java` | Failures as `@ParameterizedTest` + `@MethodSource` rows |
| `.gitignore`, `.gitattributes`, `.editorconfig` | Repository hygiene; `.gitattributes` keeps `mvnw` LF and `*.cmd` CRLF |
| `.github/pull_request_template.md`, `.github/workflows/ci.yml` | PR checklist; CI on JDK 21 and 25 |
| `git-kata/conflict.sh`, `git-kata/check-conflict.sh` | Merge-conflict exercise and its checker |
| `git-kata/bisect.sh` | `git bisect` exercise |
| `starter/` | A small separate build of the same code with four faulty tests (Chapter 9, section 9.6.1) |

## Tested versions (18 December 2026)

| Tool | Version |
|---|---|
| JDK | 21.0.12 and 25.0.5.1 (JDK 19.0.1 to show the enforcer's refusal) |
| Maven | 3.9.16 through the Maven Wrapper 3.3.4 |
| JUnit / AssertJ | 6.1.3 / 3.27.7 |
| Git | 2.55.0 (Git Bash for the kata scripts on Windows) |

## Setup and verify

`JAVA_HOME` must point to JDK 21 or later. On Windows PowerShell, write `.\mvnw` instead of `./mvnw`.

```
./mvnw verify                          # expected: Tests run: 156 (surefire), then Tests run: 4 (failsafe), BUILD SUCCESS
./mvnw test -DexcludedGroups=slow      # 155 tests
./mvnw test -Dgroups=slow              # 1 test
./mvnw -f starter/pom.xml verify       # fails: no test runs (see "Starter")
java -jar target/finflow-ch09-maven-git-junit-9.0.0.jar data/opening-balances.csv data/transfers.txt
```

What was run:

- **`./mvnw clean verify`:** on JDK 21.0.12 (12.2 s) and JDK 25.0.5.1 (10.7 s).
- **JDK 19.0.1:** stopped at `validate` with "FinFlow needs JDK 21 or later. Point JAVA_HOME at one."
- **A wrong `distributionSha256Sum`:** refused on a fresh download by `mvnw` (Git Bash) and by `mvnw.cmd` (Windows PowerShell 5.1).

## Git exercises

Run these in Git Bash, which comes with Git for Windows, or any POSIX shell. Each script creates a **new practice
repository in a temporary folder** (or in the folder you pass as an argument). It never changes this lab and needs no remote.

```
./git-kata/conflict.sh            # then follow its instructions; check with: ./git-kata/check-conflict.sh
./git-kata/bisect.sh              # then: git bisect start HEAD known-good
                                  #       git bisect run ./mvnw -q -B test -Dtest=MoneyTest
```

Results on 18 December 2026:

- **Conflict checker:** before resolving, 1 pass and 5 failures; after resolving, 6 passes.
- **Bisect:** named "Simplify Money construction" (commit 13 of 20) after 5 builds, in 1 min 46 s.

## Starter

`starter/` fails in layers:

1. **No test runs** (`org/junit/platform/engine/OutputDirectoryCreator`), because the JUnit modules have mixed versions.
2. With the JUnit BOM imported, **5 tests run, with 3 failures and 1 error**:
   - shared `static` state under random order;
   - a path relative to the IDE's working directory;
   - a jar test that runs before `package`.

With all four fixed, the starter passed. That was checked on a copy.

## Not verified

- The CI workflow was not run on GitHub. Every command in it was run locally on both JDKs. `actionlint` and `act` were not installed.
- macOS and Linux shells were not used, except for a Linux container used in the `.gitattributes` experiment.
- Exercises (b) and (c) have no reference solutions.

## Troubleshooting

- **`./mvnw: not found` on Linux although the file is there.** The file has CRLF line endings. With `.gitattributes` committed, delete
  `mvnw` and run `git checkout -- mvnw` to check it out again with LF endings.
- **`./mvnw: Permission denied`.** Run `chmod +x mvnw`.
- **`mvnw.cmd`: "Cannot index into a null array".** Seen with Windows PowerShell 5.1 when `MAVEN_USER_HOME` pointed into
  the temp folder, under a short `TRIPRU~1`-style path. Leave `MAVEN_USER_HOME` unset or use an ordinary folder.
- **"Failed to validate Maven distribution SHA-256".** The download does not match the checksum. If you changed
  `distributionUrl` on purpose, update `distributionSha256Sum` too.
- **Tests fail only in a certain order.** Look for shared `static` state; the seed is in `junit-platform.properties`.
