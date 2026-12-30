# FinFlow full-stack labs

Companion code for ***Java Full-Stack Engineering*** by T.K. Ray (DigiTechGenAI): one lab for each of the book's 28
chapters. Volume 1 uses the labs of Chapters 1–20, and Volume 2 those of Chapters 21–28.

> **Educational simulation.** FinFlow is a teaching system. It is not banking or payment software, and it moves no real
> money. All names, accounts and amounts are fictional. The passwords in the Keycloak realms are demo passwords, there
> on purpose: never reuse them, and never run these labs on a public server.

## Start

1. Install Node.js 24, JDK 21 and Docker, as your chapter needs them.
2. Check your tools. The script only reads versions:

   ```
   node orientation/check-workstation.mjs
   ```

3. Open your chapter's folder below and follow its `README.md`. It gives the commands and the expected results.

You can start at any chapter: each lab is complete in its own folder, so the labs repeat code on purpose.

## The labs

### Web foundations: `01-web-foundations/`

| Chapter | Title | Lab |
|---|---|---|
| 1 | Semantic HTML, Document Architecture and Accessibility | [`ch01-semantic-accessible-ui`](01-web-foundations/ch01-semantic-accessible-ui/) |
| 2 | Responsive Layout, CSS Architecture and Theming | [`ch02-responsive-theming`](01-web-foundations/ch02-responsive-theming/) |
| 3 | DOM Events, Forms and Client-Side Validation | [`ch03-dom-forms-validation`](01-web-foundations/ch03-dom-forms-validation/) |
| 4 | Async JavaScript, Browser Storage and Frontend Workflow | [`ch04-async-storage-workflow`](01-web-foundations/ch04-async-storage-workflow/) |

### Java core engine: `02-java-core-engine/`

| Chapter | Title | Lab |
|---|---|---|
| 5 | Java Program Structure, Control Flow, OOP and Utility Operations | [`ch05-domain-model`](02-java-core-engine/ch05-domain-model/) |
| 6 | Robust Exception Handling, Collections and Generics | [`ch06-exceptions-collections`](02-java-core-engine/ch06-exceptions-collections/) |
| 7 | Functional Java and Modern Platform Features (JDK 21, with JDK 25 Notes) | [`ch07-functional-modern-java`](02-java-core-engine/ch07-functional-modern-java/) |

### PostgreSQL and the build: `03-postgres-sql-workflow/`

| Chapter | Title | Lab |
|---|---|---|
| 8 | Relational Modeling, SQL, Joins, Indexes and Transactions | [`ch08-schema-sql-transactions`](03-postgres-sql-workflow/ch08-schema-sql-transactions/) |
| 9 | Maven, Git and JUnit Foundations | [`ch09-maven-git-junit`](03-postgres-sql-workflow/ch09-maven-git-junit/) |
| 10 | Building a Database-Aware Java Workflow | [`ch10-database-aware-workflow`](03-postgres-sql-workflow/ch10-database-aware-workflow/) |

### Spring Boot REST API: `04-spring-boot-rest-api/`

| Chapter | Title | Lab |
|---|---|---|
| 11 | Spring Boot Foundations and Environment-Specific Configuration | [`ch11-boot-foundations`](04-spring-boot-rest-api/ch11-boot-foundations/) |
| 12 | Spring Data JPA, Persistence and Transactional Services | [`ch12-jpa-transactions`](04-spring-boot-rest-api/ch12-jpa-transactions/) |
| 13 | Designing a Reliable Fund Transfer REST API with Spring Boot | [`ch13-reliable-transfer-api`](04-spring-boot-rest-api/ch13-reliable-transfer-api/) |
| 14 | Observability, Packaging and Production Readiness | [`ch14-observability-packaging`](04-spring-boot-rest-api/ch14-observability-packaging/) |

### Spring Security: `05-spring-security/`

| Chapter | Title | Lab |
|---|---|---|
| 15 | Security Architecture and Authentication | [`ch15-architecture-authn`](05-spring-security/ch15-architecture-authn/) |
| 16 | Authorization, Roles and Domain-Level Protection | [`ch16-authorization-ownership`](05-spring-security/ch16-authorization-ownership/) |
| 17 | Stateless REST Security, OAuth2/OIDC and Secure Operations | [`ch17-stateless-oauth2-oidc`](05-spring-security/ch17-stateless-oauth2-oidc/) |

### Backend testing: `06-backend-testing/`

| Chapter | Title | Lab |
|---|---|---|
| 18 | Test Design, JUnit and Mockito | [`ch18-junit-mockito`](06-backend-testing/ch18-junit-mockito/) |
| 19 | Spring Boot Web and Persistence Testing | [`ch19-web-persistence-tests`](06-backend-testing/ch19-web-persistence-tests/) |
| 20 | Integration, Contract and Security Testing | [`ch20-integration-contract-security`](06-backend-testing/ch20-integration-contract-security/) |

### TypeScript API client: `07-typescript-api-client/`

| Chapter | Title | Lab |
|---|---|---|
| 21 | ES6+ Foundations, Functional Operations and Modules | [`ch21-es6-modules`](07-typescript-api-client/ch21-es6-modules/) |
| 22 | Resilient Asynchronous JavaScript and Debugging | [`ch22-resilient-async`](07-typescript-api-client/ch22-resilient-async/) |
| 23 | TypeScript Types, API Contracts and Maintainable Tooling | [`ch23-typescript-contracts`](07-typescript-api-client/ch23-typescript-contracts/) |

### Angular frontend: `08-angular-frontend/`

| Chapter | Title | Lab |
|---|---|---|
| 24 | Angular Components, Templates, Dependency Injection and Business Services | [`ch24-components-di`](08-angular-frontend/ch24-components-di/) |
| 25 | Change Detection, Signals, Routing and State Management | [`ch25-signals-routing-state`](08-angular-frontend/ch25-signals-routing-state/) |
| 26 | RxJS, Reactive Forms, HTTP Communication and Sign-In | [`ch26-rxjs-forms-http`](08-angular-frontend/ch26-rxjs-forms-http/) |
| 27 | UI Architecture, Accessibility, Security and Performance | [`ch27-ui-a11y-security-perf`](08-angular-frontend/ch27-ui-a11y-security-perf/) |
| 28 | Angular Testing, Tooling and Production Readiness | [`ch28-testing-production`](08-angular-frontend/ch28-testing-production/) |

## Starters

Chapters 1–10, 21, 22 and 24–28 have a `starter/` folder; Chapter 23's is `client/starter/`. **Starter tests are meant to
fail**, for the reasons the chapter names. Chapters 11–20 have no starter: their exercises begin from the finished lab.

## Running the tests

| Labs | Commands, in the lab's folder | Docker |
|---|---|---|
| 1–4, 21, 22, 24–28, and `client/` in 23 | `npm ci`, `npx playwright install chromium`, `npm test` | No |
| 5–7, 11 | `./mvnw test` (5–7), `./mvnw verify` (11) | No |
| 8 | `./run-tests.sh`, or `.\run-tests.ps1` in PowerShell | Yes |
| 9 | `./mvnw verify` | No |
| 10, 12–20, and `api/` in 23 | `./mvnw verify` | Yes |

In Windows PowerShell, write `.\mvnw` for `./mvnw`. The labs were tested on Windows 11.

## Continuous integration

`.github/workflows/` has one workflow for each group of labs, which runs only when that group changes. Chapters 9, 10, 20
and 23 also contain the workflow files their text explains. GitHub does not run those copies, because it reads workflows
only from the repository's root.

## Problems and corrections

Open an issue with the chapter, the lab folder, the command and its full output, or write to contact@digitechgenai.com.
Remove passwords, tokens and personal data first.

## Licence

The code is under the [MIT License](LICENSE). Third-party files keep their own licences; for example, the Maven Wrapper
scripts are under the Apache License 2.0. The licence does not cover the text of the book.
