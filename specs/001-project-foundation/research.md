# Research: Project Foundation

Versions were checked on 2026-12-09 against the authoritative registries: Spring Initializr
metadata, Maven Central, the npm registry, the Node.js release index and Docker Hub. Each
decision lists what was chosen, why, and what was rejected.

## R1. Backend framework version

- **Decision**: Spring Boot **4.2.0** (Initializr default; Java 17/21/25/27 supported).
  Boot-managed versions are used for Flyway (12.11.0), the PostgreSQL driver (42.7.14),
  Testcontainers (2.0.5), JUnit Jupiter (6.1.3) and Mockito (5.24.0).
- **Rationale**: Latest stable line with first-class Java 25 support. Using the managed
  versions avoids hand-pinning transitive libraries.
- **Alternatives**: 4.1.3 or 4.0.10 (older lines; 4.0 reaches end of OSS support soon).

## R2. Java and Maven toolchain

- **Decision**: `maven.compiler.release=25`. Maven Enforcer 3.7.0 requires Java `[25,26)`
  and Maven `[3.9,)`. Maven Wrapper 3.3.4 in **script-only** mode downloads Maven **3.9.16**.
- **Rationale**: Satisfies ADR-0003 and FR-002 (fails early on the wrong JDK). Script-only
  mode commits no binary JAR.
- **Alternatives**: Maven 4.0 (still a release candidate); Maven toolchains.xml (extra
  per-machine setup).

## R3. Node.js and frontend toolchain

- **Decision**: Node.js **26 LTS** ("Lithium", Active LTS from October 2026, EOL April 2029),
  pinned via `.nvmrc`, `engines: ">=26 <27"` and `.npmrc engine-strict=true`.
  - **Owner action**: the machine currently has Node 22, so Node 26 must be installed.
- **Rationale**: Longest support window for a new project. Node 22 reaches end of life in
  April 2027, likely during the MVP. `engine-strict` makes `npm install` fail with a clear
  message on the wrong version (FR-002).
- **Alternatives**: Node 24 (Maintenance LTS, EOL April 2028; acceptable fallback); keep
  Node 22 (rejected: EOL in four months).

## R4. Frontend libraries

- **Decision**:

  | Package | Version | Purpose |
  |---|---|---|
  | react, react-dom | 19.3.x | UI |
  | vite | 8.4.x | Dev server, build, proxy |
  | @vitejs/plugin-react | 6.3.x | React support |
  | typescript | **6.0.3** | Type checking |
  | vitest | 5.1.x | Component tests |
  | jsdom | 31.x | Test DOM |
  | @testing-library/react, jest-dom, user-event | 16.3 / 6.x / 14.6 | Component testing |
  | @playwright/test | 1.65.x | End-to-end smoke (Chromium only) |
  | eslint, typescript-eslint, eslint-plugin-react-hooks, globals | 10.16 / 8.75 / 7.1 / 17.x | Linting |
  | prettier | 3.10.x | Formatting |

  Exact versions are pinned by the committed `package-lock.json`.
- **Rationale**: TypeScript 7.0 is out, but typescript-eslint 8.75 requires
  `typescript <6.1.0`, so **TypeScript 6.0.3** is pinned until the linter supports 7. All
  other packages are current majors with compatible peer ranges (Vitest 5 supports Vite 8
  and Node 22/24/26).
- **Deferred (Principle II)**: React Router and TanStack Query. One page needs neither;
  each is added with the first feature that needs routing or server-state caching.

## R5. Status endpoint vs. Spring Boot Actuator

- **Decision**: Our own `GET /api/v1/status`. `DatabaseStatusCheck` runs `SELECT 1` with a
  2 s query timeout, and the Hikari connection timeout is set to 2 s. The response is HTTP
  200 with `UP`, or HTTP 503 with `DEGRADED`; the body has the same shape either way
  ([contract](contracts/status-api.md)).
- **Rationale**: FR-017 puts APIs under `/api/v1`. FR-008 forbids exposing internals, and a
  small owned endpoint is easier to keep minimal than Actuator's health output (disk space,
  ping, SSL components). Bounded timeouts keep the page responsive when the database is down
  (SC-004).
- **Alternatives**: Actuator `/actuator/health` with `show-components` (outside `/api/v1`,
  exposes more components than wanted, adds a dependency).

## R6. Error response format

- **Decision**: RFC 9457 Problem Details (`application/problem+json`) via Spring's
  `ProblemDetail`. `ApiExceptionHandler` extends `ResponseEntityExceptionHandler` so framework
  errors (404 `NoResourceFoundException`, 405, 400) are converted automatically. A catch-all
  handler returns a generic 500 and logs the exception server-side with a correlation ID that
  is also returned in the response. `server.error.include-stacktrace=never` and
  `include-message=never` apply as well.
- **Rationale**: A standard, documented format that Spring supports natively (FR-015, FR-016,
  NFR-SEC-07). Because this convention outlives the feature, it is proposed as **ADR-0014**.
- **Alternatives**: A custom error envelope (non-standard, more code).

## R7. Configuration and the `.env` file

- **Decision**: One git-ignored root `.env`, read by both Docker Compose (natively) and the
  backend via `spring.config.import: optional:file:../.env[.properties]`. The backend runs
  from `backend/`, and the `[.properties]` hint lets Spring parse `KEY=value`. Vite reads the
  same file with `loadEnv(mode, '..', 'COOKNOTE_')` for proxy settings only; nothing is
  exposed to browser code.
  - `COOKNOTE_DB_PASSWORD` has no default. Compose uses `${COOKNOTE_DB_PASSWORD:?…}`, and the
    backend checks it in an `EnvironmentPostProcessor` before any bean (including the
    DataSource and Flyway) is created, so a missing value fails startup and names the setting
    (FR-013). `@ConfigurationProperties` validation was rejected: it runs only when that bean
    is created, which can be after Flyway has already tried to connect.
  - The `.env` import sits in a YAML document activated for every profile except `test`.
  - Non-secret settings have safe local defaults.
- **Rationale**: A single source of local configuration (FR-011, FR-012); nothing secret is
  committed.
- **Alternatives**: Spring Boot Docker Compose integration (auto-starts containers inside the
  backend process, which hides the explicit start/stop commands FR-004 requires); separate
  env files per application (duplication).

## R8. Local database

- **Decision**: Root `compose.yaml` with `postgres:18-alpine`, named volume `cooknote-pgdata`,
  port `${COOKNOTE_DB_PORT:-5432}`, and a `pg_isready` health check.
  - Commands: `docker compose up -d --wait` (start; returns when healthy),
    `docker compose stop` (stop), `docker compose down -v` (reset).
  - Testcontainers uses the same image tag.
- **Rationale**: PostgreSQL 18 is mature (released 2025, now 18.7). PostgreSQL 19 is only a
  few months old, and Flyway may warn on brand-new majors. Pinning the major version keeps
  local and test databases identical. A named volume keeps data across restarts (FR-004).
- **Alternatives**: PostgreSQL 19 (newer than tooling support); bind-mount data directory
  (Windows permission issues).

## R9. Schema versioning

- **Decision**: Flyway via `spring-boot-starter-flyway` (Boot 4 requires the explicit starter).
  `V1__baseline.sql` contains only a comment and creates no tables (FR-028).
  - `spring.flyway.ignore-migration-patterns` is set to empty, so a database whose schema is
    newer than the code fails validation instead of being ignored (edge case: newer schema).
- **Rationale**: FR-005; Constitution VI.
- **Alternatives**: Liquibase (no advantage here; Flyway is already decided).

## R10. Startup diagnostics and failure messages

- **Decision**:
  - `StartupDiagnostics` (on `ApplicationReadyEvent`) logs the active profiles, database
    host, port and name parsed from the JDBC URL (never credentials), and Flyway's current
    schema version (FR-014).
  - `DatabaseUnavailableFailureAnalyzer` turns connection-refused failures into
    "Cannot reach PostgreSQL at host:port. Start it with `docker compose up -d --wait`."
  - Port conflicts use Spring Boot's built-in failure analyzer, which already names the port.
- **Rationale**: Spec edge cases; Spring's FailureAnalyzer is the standard hook.
- **Alternatives**: Starting without a database (rejected: Flyway must run before serving).

## R11. Backend test architecture

- **Decision**:
  - Surefire runs `*Test` (unit, `@WebMvcTest`); Failsafe runs `*IT` (Testcontainers). One
    command, `./mvnw verify`, runs both and `spotless:check`.
  - A single shared PostgreSQL container (a static container exposed through
    `@ServiceConnection` in an imported test configuration) is reused across ITs for speed
    (SC-003).
  - All test runs activate the `test` profile (set in Surefire and Failsafe). It supplies a
    dummy required password and skips the `.env` import, so tests pass on a fresh clone and
    cannot read local settings.
  - Degraded status is tested with `@WebMvcTest` and a mocked `DatabaseStatusCheck`, not by
    stopping the shared container.
  - If Docker is not running, Testcontainers fails fast with "Could not find a valid Docker
    environment".
- **Rationale**: FR-018, FR-021; integration tests never touch the developer's database
  (Story 2, scenario 2).
- **Alternatives**: Embedded PostgreSQL libraries (non-standard; still a different
  environment); H2 (forbidden by Constitution III).

## R12. Deliberately deferred backend dependencies

- **Decision**: No Spring Data JPA, Spring Security, Spring Session, Actuator or MapStruct in
  this feature.
- **Rationale**: Principle II: each is added by the first feature that uses it (JPA with the
  first entity; Security and Session with authentication).

## R13. Code style

- **Decision**:
  - Backend: Spotless Maven plugin 3.12.0 with palantir-java-format, `spotless:check` bound to
    `verify`, and `./mvnw spotless:apply` to fix.
  - Frontend: `npm run lint` (ESLint flat config with typescript-eslint strict and React hooks
    rules) and `npm run format:check` (Prettier).
- **Rationale**: FR-025; deterministic formatting avoids review noise.
  palantir-java-format is google-java-format with a 120-column width, which reads better for
  Spring code.
- **Alternatives**: Checkstyle (reports but doesn't fix); google-java-format (100 columns).

## R14. Line endings and editor settings

- **Decision**:
  - `.gitattributes`: `* text=auto eol=lf`, with `*.cmd` and `*.bat` kept CRLF and images and
    fonts treated as binary.
  - `.editorconfig`: UTF-8, LF, final newline; 4-space indentation for Java and XML; 2 spaces
    for TS, JS, JSON, YAML, CSS and Markdown.
- **Rationale**: FR-023, FR-024. This stops the LF→CRLF warnings seen so far. LF everywhere
  keeps `mvnw` runnable in Git Bash and WSL, and PowerShell reads LF scripts fine.
- **Alternatives**: Relying on `core.autocrlf` (per-machine, inconsistent).

## R15. End-to-end smoke test

- **Decision**: Playwright, Chromium only, in `frontend/e2e/`.
  - `npm run test:e2e` runs against the already-running app (`COOKNOTE_E2E_BASE_URL`, default
    `http://localhost:5173`).
  - The browser is installed once with `npx playwright install chromium` (documented).
- **Rationale**: FR-020. Not auto-starting servers keeps the command simple and honest about
  what it tests.
- **Alternatives**: Playwright `webServer` auto-starting both apps (starting Java from npm
  scripts is brittle on Windows); Cypress (heavier).

## R16. Visual design of the status page

- **Decision**: Plain CSS with custom properties for the Warm Cookbook palette and the
  system sans-serif font stack (no web-font download).
  - Each state is shown as text plus an icon; colour is never the only signal.
  - Contrast checks (computed with the WCAG formula):

    | Text | Background | Ratio |
    |---|---|---|
    | Charcoal `#343A35` | Ivory `#F8F6EF` | 10.77:1 |
    | Forest `#244C3B` | Ivory | 8.94:1 |
    | Degraded `#8A2A1F` | Ivory | 7.99:1 |
    | White | Forest | 9.67:1 |
    | Charcoal | Sage `#DDE7D9` | 9.16:1 |

    All exceed the AA threshold of 4.5:1 (SC-007).
- **Rationale**: FR-009 with no UI library (Principle II).
- **Alternatives**: A component library or Tailwind (premature for one page).

## R17. Java package root

- **Decision**: `com.nikhilamin.cooknote`, Maven `groupId` `com.nikhilamin`, `artifactId`
  `cooknote-backend`.
- **Rationale**: Reverse-domain convention based on the owner's domain.
