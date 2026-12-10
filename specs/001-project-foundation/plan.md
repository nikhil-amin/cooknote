# Implementation Plan: Project Foundation

**Branch**: `001-project-foundation` | **Date**: 2026-12-09 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/001-project-foundation/spec.md`

## Summary

Create the runnable, testable monorepo skeleton: a Spring Boot backend in `backend/` and a
React + Vite frontend in `frontend/`, PostgreSQL in Docker Compose, Flyway with an empty
baseline, a `GET /api/v1/status` endpoint that checks database connectivity, a branded status
page that polls it through the Vite proxy, RFC 9457 problem-detail errors, environment-based
configuration from one root `.env`, test harnesses (JUnit + Testcontainers, Vitest, Playwright),
code-style checks, repository hygiene files, and setup documentation. No product capability,
no Spring Security, no JPA entities. Versions and choices are justified in [research.md](research.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS)

**Primary Dependencies**:
- Backend: Spring Boot 4.2.0 (`webmvc`, `jdbc`, `flyway`, `validation`), PostgreSQL JDBC
  driver, springdoc-openapi 3.x. Maven 3.9.16 via Maven Wrapper 3.3.4.
- Frontend: React 19.3, Vite 8.4, `@vitejs/plugin-react` 6.3. No router or data-fetching
  library yet.

**Storage**: PostgreSQL 18 (Docker Compose locally; Testcontainers in tests). Flyway baseline
`V1` only; no tables.

**Testing**: JUnit Jupiter 6 + Mockito + AssertJ + Spring Boot Test + Testcontainers 2.0
(backend); Vitest 5 + Testing Library + jsdom (frontend components); Playwright 1.65,
Chromium only (end-to-end smoke).

**Code style**: Spotless with palantir-java-format (backend); ESLint 10 + typescript-eslint
and Prettier 3 (frontend).

**Target Platform**: Local developer machine (Windows 11 primary; commands portable to
macOS/Linux). Evergreen desktop and mobile browsers.

**Project Type**: Web application (backend + frontend monorepo)

**Performance Goals**: Status endpoint answers in under 3 s even when the database is down,
because the check uses a bounded timeout (SC-004 requires reflection within 30 s).

**Constraints**: No secrets in git; all commands non-interactive; no cloud, CI or deployment;
same-origin API access through the Vite dev proxy.

**Scale/Scope**: About 10 backend classes, about 8 frontend modules, configuration and
documentation files.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; `backend/` single Maven module; `frontend/` single npm project; capability packages; DTOs, no entities exposed | ✅ | ✅ Packages `system` and `shared`; status DTO record |
| II. Simplicity and scope | Traces to requirements; no exclusions; each dependency justified | ✅ | ✅ JPA, Spring Security, Actuator, router and query libraries deliberately deferred (research R5, R12) |
| III. Testing | Tests for every behaviour; integration tests on real PostgreSQL; no in-memory DB | ✅ | ✅ Unit, `@WebMvcTest`, Testcontainers IT, Vitest, Playwright (see [quickstart](quickstart.md)) |
| IV. Security and privacy | No secrets committed; no stack traces; nothing internal in status | ✅ | ✅ `.env` ignored; `include-stacktrace: never`; status exposes states only |
| V. Trustworthy AI | Not applicable (no AI in this feature) | N/A | N/A |
| VI. Data integrity | Schema only via Flyway; future migrations fail startup | ✅ | ✅ `ignore-migration-patterns` cleared so newer DB schemas are rejected |
| VII. Local-first, reproducible | Pinned JDK and Node; Maven Wrapper; Compose; non-interactive commands; no cloud | ✅ | ✅ Enforcer + `engine-strict`; `--wait` compose start |
| VIII. Decisions and approval | Significant decisions recorded; owner approval | ✅ | ✅ New lasting convention (error format) proposed as ADR-0014; Node 26 prerequisite flagged for owner |

**Result**: PASS, with no violations, so Complexity Tracking is empty.

## Project Structure

### Documentation (this feature)

```text
specs/001-project-foundation/
├── spec.md
├── plan.md              # This file
├── research.md          # Phase 0: decisions and versions
├── data-model.md        # Phase 1: non-persistent models + Flyway baseline
├── quickstart.md        # Phase 1: validation guide
├── contracts/
│   ├── status-api.md    # GET /api/v1/status
│   ├── error-format.md  # RFC 9457 problem details
│   └── configuration.md # Environment settings contract
├── checklists/
│   └── requirements.md
└── tasks.md             # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
.editorconfig                 # Encoding, indentation, final newline
.gitattributes                # Line-ending normalization (LF; CRLF for *.cmd/*.bat)
.gitignore                    # Build output, node_modules, IDE folders, .env, logs, runtime data
.env.example                  # Every setting, placeholders only (contract: configuration.md)
.nvmrc                        # Node 26
compose.yaml                  # PostgreSQL 18 with named volume and health check

backend/
├── .mvn/wrapper/maven-wrapper.properties   # Maven 3.9.16, script-only wrapper
├── mvnw, mvnw.cmd
├── pom.xml                   # Boot 4.2.0 parent; Enforcer (Java 25, Maven 3.9); Spotless; Failsafe
└── src/
    ├── main/
    │   ├── java/com/nikhilamin/cooknote/
    │   │   ├── CookNoteApplication.java
    │   │   ├── system/                       # Capability: system status
    │   │   │   ├── StatusController.java     # GET /api/v1/status
    │   │   │   ├── StatusService.java
    │   │   │   ├── DatabaseStatusCheck.java  # Bounded-timeout connectivity probe
    │   │   │   └── SystemStatusResponse.java # DTO record
    │   │   └── shared/
    │   │       ├── web/ApiExceptionHandler.java        # RFC 9457 problem details
    │   │       ├── config/StartupDiagnostics.java      # Profile, DB location, schema version
    │   │       ├── config/DatabaseUnavailableFailureAnalyzer.java
    │   │       ├── config/RequiredSettingsCheck.java   # Fails fast on missing required settings
    │   │       ├── config/MissingRequiredSettingFailureAnalyzer.java
    │   │       ├── config/ClockConfig.java             # UTC Clock bean (testable time)
    │   │       └── config/OpenApiConfig.java           # API title and version
    │   └── resources/
    │       ├── application.yaml                       # .env import skipped under the test profile
    │       ├── META-INF/spring.factories              # Registers post-processor and failure analyzers
    │       └── db/migration/V1__baseline.sql
    ├── test/resources/application-test.yaml           # Test profile: dummy required password
    └── test/java/com/nikhilamin/cooknote/
        ├── PostgresTestcontainer.java                 # Shared @ServiceConnection container
        ├── system/StatusServiceTest.java              # Unit
        ├── system/StatusControllerTest.java           # @WebMvcTest: healthy, degraded
        ├── system/StatusApiIT.java                    # Full stack on real PostgreSQL
        ├── shared/web/ApiErrorsTest.java              # 404 + 500 problem details
        ├── shared/web/ApiDocsIT.java                  # OpenAPI documents the status endpoint
        ├── shared/config/FlywayMigrationIT.java       # Baseline applied, version = 1
        ├── shared/config/TestIsolationIT.java         # Tests never touch local DB or .env
        ├── shared/config/RequiredSettingsCheckTest.java
        ├── shared/config/StartupDiagnosticsTest.java
        └── shared/config/DatabaseUnavailableFailureAnalyzerTest.java

frontend/
├── .npmrc                    # engine-strict=true
├── package.json              # engines: node >=26 <27; scripts: dev, build, test, lint, format:check, test:e2e
├── vite.config.ts            # /api proxy -> backend; reads root .env for port
├── vitest.config.ts
├── playwright.config.ts      # Chromium; baseURL from env; does not start servers
├── eslint.config.js, .prettierrc.json, .prettierignore
├── tsconfig.json, tsconfig.app.json, tsconfig.node.json, tsconfig.e2e.json
├── index.html
├── src/
│   ├── main.tsx, App.tsx
│   ├── test/setup.ts         # jest-dom matchers for Vitest
│   ├── api/client.ts         # fetch wrapper; parses problem details
│   ├── features/status/
│   │   ├── StatusPage.tsx
│   │   ├── useSystemStatus.ts   # 10 s polling
│   │   └── StatusPage.test.tsx  # healthy, degraded, unreachable
│   └── styles/tokens.css, global.css   # Warm Cookbook palette
└── e2e/status.spec.ts        # Smoke: healthy status page

docs/adr/0014-api-error-format.md   # Proposed: RFC 9457 + /api/v1 conventions
README.md, CLAUDE.md                # Setup instructions; command list
```

**Structure Decision**: Web application layout per ADR-0002. Backend packages are organized by
capability (`system` is the only capability so far) plus `shared` for cross-cutting web and
configuration code. The frontend uses `features/<capability>` folders, mirroring the backend.

## Complexity Tracking

No constitution violations; nothing to justify.
