---

description: "Task list for 001-project-foundation"
---

# Tasks: Project Foundation

**Input**: Design documents from `specs/001-project-foundation/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: REQUIRED. Constitution Principle III and spec FR-021 make tests mandatory. Within
each story, test tasks come first and must fail before the implementation tasks make them pass.

**Organization**: Tasks are grouped by user story so each story can be implemented and
verified independently.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on incomplete tasks)
- **[Story]**: User story from spec.md (US1â€“US5)

## Path Conventions

Web application layout (ADR-0002): `backend/src/main/java/com/nikhilamin/cooknote/â€¦`,
`backend/src/test/java/com/nikhilamin/cooknote/â€¦`, `frontend/src/â€¦`, `frontend/e2e/â€¦`.
Below, `BJ` = `backend/src/main/java/com/nikhilamin/cooknote`,
`BT` = `backend/src/test/java/com/nikhilamin/cooknote`,
`BR` = `backend/src/main/resources`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Repository hygiene and the two empty application skeletons, so that builds and
installs never pollute the working tree.

- [X] T001 Create root `.gitignore` excluding `backend/target/`, `frontend/node_modules/`, `frontend/dist/`, `frontend/test-results/`, `frontend/playwright-report/`, `frontend/coverage/`, `.idea/`, `*.iml`, `.vscode/` (except a future shared `extensions.json`), `.env`, `*.log`, `logs/`, OS files (`Thumbs.db`, `.DS_Store`); keep `.env.example` tracked (FR-022, research R14)
- [X] T002 [P] Create root `.gitattributes` with `* text=auto eol=lf`, `*.cmd text eol=crlf`, `*.bat text eol=crlf`, and binary rules for `*.png *.jpg *.jpeg *.webp *.gif *.ico *.woff *.woff2` (FR-023, research R14)
- [X] T003 [P] Create root `.editorconfig`: UTF-8, LF, final newline, trim trailing whitespace (except `*.md`); indent 4 for `*.java`/`*.xml`, 2 for `*.{ts,tsx,js,json,yaml,yml,css,html,md}` (FR-024, research R14)
- [X] T004 Run `git add --renormalize .` after T002 and confirm `git status` shows no unintended content changes (FR-023)
- [X] T005 [P] Create root `.nvmrc` containing `26` (FR-002, research R3)
- [X] T006 Create the backend Maven Wrapper in script-only mode: `backend/mvnw`, `backend/mvnw.cmd`, `backend/.mvn/wrapper/maven-wrapper.properties` with `distributionType=only-script` and Maven 3.9.16 distribution URL; ensure `mvnw` is committed with the executable bit (`git update-index --chmod=+x backend/mvnw`) (FR-003, research R2)
- [X] T007 Create `backend/pom.xml`: parent `spring-boot-starter-parent` 4.2.0; `groupId` `com.nikhilamin`, `artifactId` `cooknote-backend`; `java.version`/`maven.compiler.release` 25; dependencies `spring-boot-starter-webmvc`, `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, `spring-boot-starter-validation`, `org.postgresql:postgresql` (runtime), `springdoc-openapi-starter-webmvc-ui` 3.2.1; test dependencies `spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-junit-jupiter`, `org.testcontainers:testcontainers-postgresql`; Maven Enforcer 3.7.0 rules `requireJavaVersion [25,26)` and `requireMavenVersion [3.9,)` bound to `validate` with a message naming Java 25; Failsafe plugin running `*IT` in `integration-test`/`verify`; configure both Surefire and Failsafe with `systemPropertyVariables` `spring.profiles.active=test` so every test run, including `@WebMvcTest` slices, uses the test profile (research R1, R2, R11, R12)
- [X] T008 Create `BJ/CookNoteApplication.java` (`@SpringBootApplication`, `@ConfigurationPropertiesScan`) and run `.\mvnw -q validate` from `backend/` to confirm the enforcer passes on JDK 25 (FR-001, FR-002)
- [X] T009 [P] Create `frontend/package.json` (`"private": true`, `"type": "module"`, `engines.node` `">=26 <27"`; scripts `dev`, `build` = `tsc -b && vite build`, `preview`, `test` = `vitest run`, `test:e2e` = `playwright test`, `lint` = `eslint .`, `format:check` = `prettier --check .`, `format` = `prettier --write .`), `frontend/.npmrc` with `engine-strict=true`, and install the dependencies listed in research R4 with TypeScript pinned to `6.0.3`; commit `frontend/package-lock.json` (FR-002, research R3, R4)
- [X] T010 [P] Create frontend TypeScript and Vite scaffolding: `frontend/tsconfig.json`, `frontend/tsconfig.app.json` (strict, `jsx: react-jsx`), `frontend/tsconfig.node.json`, `frontend/index.html` (title "CookNote", `lang="en"`, viewport meta), `frontend/src/main.tsx`, `frontend/src/App.tsx` (placeholder render), `frontend/src/vite-env.d.ts` (FR-001)
- [X] T011 [P] Create root `compose.yaml` with service `postgres` using `postgres:18-alpine`, env `POSTGRES_DB=${COOKNOTE_DB_NAME:-cooknote}`, `POSTGRES_USER=${COOKNOTE_DB_USERNAME:-cooknote}`, `POSTGRES_PASSWORD=${COOKNOTE_DB_PASSWORD:?Set COOKNOTE_DB_PASSWORD in .env}`, port `${COOKNOTE_DB_PORT:-5432}:5432`, named volume `cooknote-pgdata`, `pg_isready` health check (FR-004, research R8)
- [X] T012 [P] Create root `.env.example` listing every setting in [contracts/configuration.md](contracts/configuration.md) with a one-line comment and placeholder value (`COOKNOTE_DB_PASSWORD=change-me`) (FR-012)

**Checkpoint**: `git status` is clean apart from intended files; `.\mvnw -q validate` and `npm ci` succeed.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Configuration loading, database connectivity, schema versioning, the shared test
container, and the dev proxy. Every user story depends on these.

**âš ï¸ CRITICAL**: No user story work can begin until this phase is complete.

- [X] T013 Create `BR/application.yaml`: `spring.datasource.url: jdbc:postgresql://${COOKNOTE_DB_HOST:localhost}:${COOKNOTE_DB_PORT:5432}/${COOKNOTE_DB_NAME:cooknote}`, `username: ${COOKNOTE_DB_USERNAME:cooknote}`, `password: ${cooknote.database.password}`; `cooknote.database.password: ${COOKNOTE_DB_PASSWORD:}` (single source for the required-setting check); `spring.datasource.hikari.connection-timeout: 2000`; `server.port: ${COOKNOTE_BACKEND_PORT:8080}`; `server.error.include-stacktrace: never`, `include-message: never`; `spring.mvc.problemdetails.enabled: true`; `spring.flyway.ignore-migration-patterns: ""`; plus a second YAML document activated with `spring.config.activate.on-profile: "!test"` holding `spring.config.import: optional:file:../.env[.properties]`, so tests never read the developer's `.env` (FR-005, FR-011, research R5, R6, R7, R9, R11)
- [X] T014 [P] Create `BR/db/migration/V1__baseline.sql` containing only an explanatory comment and no database objects, per [data-model.md](data-model.md) "Database" (FR-005, FR-028)
- [X] T015 [P] Create `BT/PostgresTestcontainer.java`: a `@TestConfiguration(proxyBeanMethods = false)` exposing a static, reused `PostgreSQLContainer` on image `postgres:18-alpine` as a `@Bean @ServiceConnection`; also create `backend/src/test/resources/application-test.yaml` setting `cooknote.database.password: test-only-not-a-secret` (satisfies the required-setting check; the container connection overrides datasource credentials) (Story 2 scenario 1, FR-018, research R11)
- [X] T016 [P] Create `frontend/vite.config.ts`: React plugin; `loadEnv(mode, '..', 'COOKNOTE_')` for `COOKNOTE_BACKEND_PORT` (default 8080) and `COOKNOTE_FRONTEND_PORT` (default 5173); `server.port`, `server.strictPort: true`, and proxy `/api` â†’ `http://localhost:<backend port>`; no `COOKNOTE_` values exposed to client code (FR-006, research R7)
- [X] T017 [P] Create `frontend/vitest.config.ts` (jsdom environment, `src/**/*.test.tsx`, setup file) and `frontend/src/test/setup.ts` importing `@testing-library/jest-dom/vitest` (FR-019)
- [X] T018 Create `frontend/src/api/client.ts`: `getJson<T>(path)` wrapper over `fetch` that returns `{ ok, status, body }` and parses `application/problem+json` bodies into a `ProblemDetail` type with fields per [data-model.md](data-model.md) `ApiError.type`, `ApiError.title`, `ApiError.status`, `ApiError.detail`, `ApiError.instance`, `ApiError.code`, `ApiError.correlationId`; network failures resolve to a typed `unreachable` result instead of throwing (FR-010, FR-015)

**Checkpoint**: With `.env` created and `docker compose up -d --wait` running, `.\mvnw spring-boot:run` starts and Flyway reports schema version 1.

---

## Phase 3: User Story 1 - Run CookNote locally from a fresh clone (Priority: P1) ðŸŽ¯ MVP

**Goal**: A developer follows documented steps and sees a branded status page reporting that
the backend and database are healthy, through the same origin.

**Independent Test**: With the database, backend and frontend running, `http://localhost:5173`
shows the CookNote name, tagline, and "Backend: running" / "Database: connected"; stopping the
database switches it to unavailable within 30 s (quickstart Â§4, Â§6).

### Tests for User Story 1 âš ï¸ (write first; they must fail)

- [X] T019 [P] [US1] Unit test `BT/system/StatusServiceTest.java`: overall `UP` when the database check passes, `DEGRADED` with database `DOWN` when it fails or throws, backend always `UP`, `checkedAt` set from an injected `Clock` â€” per [data-model.md](data-model.md) `SystemStatus.status`, `SystemStatus.components.backend`, `SystemStatus.components.database`, `SystemStatus.checkedAt` (FR-007, FR-021)
- [X] T020 [P] [US1] Controller test (`@WebMvcTest`) `BT/system/StatusControllerTest.java` with a mocked `StatusService`: healthy â†’ 200 and JSON exactly matching [contracts/status-api.md](contracts/status-api.md); degraded â†’ 503 with the same shape; `Cache-Control: no-store`; response contains no keys other than `status`, `components.backend`, `components.database`, `checkedAt` (FR-007, FR-008, FR-021)
- [X] T021 [P] [US1] Integration test `BT/system/StatusApiIT.java` (`@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@Import(PostgresTestcontainer.class)`): `GET /api/v1/status` returns 200 `UP` with database `UP` against real PostgreSQL (FR-007, FR-018, FR-021)
- [X] T022 [P] [US1] Integration test `BT/shared/config/FlywayMigrationIT.java`: after startup `flyway.info().current().getVersion()` is `1`, `flyway_schema_history` has exactly one successful row, and no other tables exist in schema `public` (FR-005, FR-021, FR-028)
- [X] T023 [P] [US1] Component test `frontend/src/features/status/StatusPage.test.tsx` with a mocked `getJson`: healthy renders "Backend: running" and "Database: connected"; degraded (503 body) renders "Database: unavailable"; unreachable renders the "backend unreachable" message; heading "CookNote" and the tagline "Your recipes, your way." are present; each state is conveyed in text (FR-009, FR-010, FR-021, SC-007)

### Implementation for User Story 1

- [X] T024 [P] [US1] Create `BJ/system/SystemStatusResponse.java`: record with `status` (enum `UP`/`DEGRADED`) per [data-model.md](data-model.md) `SystemStatus.status`; nested `components` record with `backend` per [data-model.md](data-model.md) `SystemStatus.components.backend` (always `UP`; typed with the shared component enum but never set to `DOWN`) and `database` per [data-model.md](data-model.md) `SystemStatus.components.database` (`UP`/`DOWN`); `checkedAt` (`Instant`, ISO-8601 UTC) per [data-model.md](data-model.md) `SystemStatus.checkedAt`
- [X] T025 [P] [US1] Create `BJ/system/DatabaseStatusCheck.java`: uses `JdbcTemplate` with a 2-second query timeout to run `SELECT 1`; returns `true`/`false` and never propagates exceptions; logs failures at DEBUG without connection details (FR-007, FR-008, research R5)
- [X] T026 [US1] Create `BJ/system/StatusService.java` composing `DatabaseStatusCheck` and a `Clock` bean into `SystemStatusResponse`; register `Clock.systemUTC()` in a small `BJ/shared/config/ClockConfig.java` (FR-007; depends on T024, T025)
- [X] T027 [US1] Create `BJ/system/StatusController.java`: `GET /api/v1/status` returning 200 for `UP` and 503 for `DEGRADED`, header `Cache-Control: no-store`, with OpenAPI annotations describing both responses (FR-007, FR-017; depends on T026)
- [X] T028 [P] [US1] Create `BJ/shared/config/StartupDiagnostics.java`: on `ApplicationReadyEvent`, log active profiles (or "default"), database host/port/name parsed from the JDBC URL (never username or password), and the Flyway current schema version (FR-014, research R10)
- [X] T029 [P] [US1] Create `BJ/shared/config/DatabaseUnavailableFailureAnalyzer.java` (an `AbstractFailureAnalyzer` for connection-refused root causes) with the message "Cannot reach PostgreSQL at <host>:<port>." and the action "Start it with `docker compose up -d --wait`"; register it in `BR/META-INF/spring.factories`; add a unit test `BT/shared/config/DatabaseUnavailableFailureAnalyzerTest.java` asserting the message contains host and port and no credentials (spec edge cases, research R10)
- [X] T030 [P] [US1] Create `frontend/src/styles/tokens.css` (custom properties for Warm Ivory `#F8F6EF`, Forest Green `#244C3B`, Muted Sage `#DDE7D9`, Charcoal `#343A35`, degraded text `#8A2A1F`, spacing, radius, system sans-serif stack) and `frontend/src/styles/global.css` (base typography, visible focus outline, readable sizes); import both in `frontend/src/main.tsx` (FR-009, research R16)
- [X] T031 [US1] Create `frontend/src/features/status/useSystemStatus.ts`: polls `getJson('/api/v1/status')` every 10 s while `document.visibilityState === 'visible'`; maps 200/503 bodies to states and anything else to `unreachable`; cleans up the timer on unmount (FR-010, [contracts/status-api.md](contracts/status-api.md) "Client behaviour"; depends on T018)
- [X] T032 [US1] Create `frontend/src/features/status/StatusPage.tsx`: CookNote heading and tagline, a status card with one row per component (icon + text label), an overall summary, a "last checked" time, a friendly unreachable message, and `aria-live="polite"` on the status region; render it from `frontend/src/App.tsx` (FR-009, FR-010, NFR-A11Y-01; depends on T030, T031)
- [X] T033 [US1] Run `.\mvnw verify` in `backend/` and `npm test` in `frontend/`; all US1 tests pass (FR-021)

**Checkpoint**: Story 1 is independently demonstrable (quickstart Â§2â€“Â§6).

---

## Phase 4: User Story 2 - Run all automated tests with one command each (Priority: P1)

**Goal**: One non-interactive command per suite: backend (unit + integration), frontend
components, and end-to-end smoke; integration tests are isolated from local data.

**Independent Test**: On a clean checkout with Docker running, `.\mvnw verify`, `npm test` and
(with the app running) `npm run test:e2e` each exit 0 without prompts (quickstart Â§7).

### Tests for User Story 2 âš ï¸

- [X] T034 [P] [US2] Create `frontend/playwright.config.ts`: Chromium project only, `baseURL` from `COOKNOTE_E2E_BASE_URL` (default `http://localhost:5173`), no `webServer`, `reporter: 'list'` in the terminal plus an HTML report written without auto-opening (`open: 'never'`), `testDir: 'e2e'` (FR-020, research R15)
- [X] T035 [US2] Create `frontend/e2e/status.spec.ts`: open `/`, expect the heading "CookNote", "Backend: running" and "Database: connected" to be visible (FR-020; depends on T034)
- [X] T036 [P] [US2] Add `BT/shared/config/TestIsolationIT.java` asserting the integration-test `DataSource` URL points to the Testcontainers host/port and not to the `COOKNOTE_DB_PORT` local database, that the `test` profile is active, and that no `.env`-sourced property source is present (Story 2, scenario 2)

### Implementation for User Story 2

- [X] T037 [US2] Exclude `e2e/**` from Vitest in `frontend/vitest.config.ts` and from the app `tsconfig.app.json`; add `frontend/tsconfig.e2e.json` for Playwright files (FR-019, FR-020)
- [X] T038 [US2] Verify non-interactive behaviour: run `.\mvnw -B verify` and `npm test` with stdin closed (`$null | â€¦`) and confirm both exit with the correct status on pass and on a deliberately failing temporary test (revert afterwards); confirm `mvnw verify` with Docker Desktop stopped fails fast with a Docker-not-found message (FR-018, FR-019, SC-002, spec edge case)
- [X] T039 [US2] Run `npx playwright install chromium` and `npm run test:e2e` against the running app from Phase 3; the smoke test passes (FR-020)

**Checkpoint**: All three test commands work independently (SC-002, SC-003).

---

## Phase 5: User Story 3 - Configure the application without committing secrets (Priority: P2)

**Goal**: All settings come from the environment; `.env` is ignored; a missing required
setting fails startup with a clear message; logs never show secrets.

**Independent Test**: Remove `COOKNOTE_DB_PASSWORD` from `.env`, start the backend, and see a
failure naming the setting; `git status` never shows `.env` (quickstart Â§1, Â§8).

### Tests for User Story 3 âš ï¸

- [X] T040 [P] [US3] Unit test `BT/shared/config/RequiredSettingsCheckTest.java`: the post-processor throws `MissingRequiredSettingException` naming `COOKNOTE_DB_PASSWORD` when `cooknote.database.password` is missing or blank, and passes when set; the failure analyzer's description names the setting and `.env.example`, and never contains any configured value (FR-013)
- [X] T041 [P] [US3] Test `BT/shared/config/StartupDiagnosticsTest.java` using `OutputCaptureExtension`: the diagnostics output contains host, port, database name and schema version, and does not contain the configured password or username (FR-013, FR-014, NFR-SEC-08)

### Implementation for User Story 3

- [X] T042 [US3] Create `BJ/shared/config/RequiredSettingsCheck.java` (an `EnvironmentPostProcessor` ordered after config-data loading, so `.env` values are visible) that fails with `MissingRequiredSettingException` when `cooknote.database.password` is blank, and `BJ/shared/config/MissingRequiredSettingFailureAnalyzer.java` with description "Required setting COOKNOTE_DB_PASSWORD is not set." and action "Copy .env.example to .env and set a value."; register both in `BR/META-INF/spring.factories` (FR-013)
- [X] T043 [US3] Reconcile `.env.example` with [contracts/configuration.md](contracts/configuration.md) and every `${COOKNOTE_â€¦}` placeholder in `BR/application.yaml`, `compose.yaml`, `frontend/vite.config.ts` and `frontend/playwright.config.ts`: each setting appears exactly once with a description and placeholder (FR-012)
- [X] T044 [US3] Manually verify quickstart Â§1 and Â§8 (copy example, `.env` ignored, missing password fails startup naming the setting, no secret in output); record the results in the PR description (FR-012, FR-013)

**Checkpoint**: Configuration is complete and safe (SC-006 secrets part).

---

## Phase 6: User Story 4 - Receive consistent, safe API errors (Priority: P2)

**Goal**: Every API error uses RFC 9457 problem details, internal failures are generic, and
the API documentation is browsable locally.

**Independent Test**: `GET /api/v1/nope` returns a 404 problem-details body; a simulated
internal failure returns a generic 500 with a correlation ID and no stack trace (quickstart Â§5).

### Tests for User Story 4 âš ï¸

- [X] T045 [P] [US4] Error-format test (`@WebMvcTest`) `BT/shared/web/ApiErrorsTest.java` with a test-only controller that throws `RuntimeException`: (a) an unknown `/api/v1/nope` returns 404, content type `application/problem+json`, body members per [data-model.md](data-model.md) `ApiError.type`, `ApiError.title`, `ApiError.status`, `ApiError.detail`, `ApiError.instance`; (b) the throwing endpoint returns 500 with the generic `detail` from [contracts/error-format.md](contracts/error-format.md), a UUID `ApiError.correlationId`, and a body that does not contain the exception message, the class name or "at com." (FR-015, FR-016, FR-021, SC-005)
- [X] T046 [P] [US4] Integration test `BT/shared/web/ApiDocsIT.java`: `GET /v3/api-docs` returns 200 and documents `/api/v1/status` with responses 200 and 503 (FR-017)

### Implementation for User Story 4

- [X] T047 [US4] Create `BJ/shared/web/ApiExceptionHandler.java`: `@RestControllerAdvice` extending `ResponseEntityExceptionHandler`; set `instance` to the request path on every `ProblemDetail`; give 404 the `detail` "No resource exists at this path."; a catch-all `@ExceptionHandler(Exception.class)` returns 500 with the generic detail and a random-UUID `correlationId` property, logging the exception at ERROR with the same ID â€” per [data-model.md](data-model.md) `ApiError.type`, `ApiError.title`, `ApiError.status`, `ApiError.detail`, `ApiError.instance`, `ApiError.correlationId` (FR-015, FR-016, research R6)
- [X] T048 [P] [US4] Configure springdoc in `BR/application.yaml` (`springdoc.api-docs.path: /v3/api-docs`, `springdoc.swagger-ui.path: /swagger-ui.html`, `springdoc.paths-to-match: /api/**`) and add an OpenAPI info bean (title "CookNote API", version "v1") in `BJ/shared/config/OpenApiConfig.java` (FR-017)
- [X] T049 [P] [US4] Write `docs/adr/0014-api-error-format.md` (status **Proposed**): RFC 9457 problem details, `/api/v1` prefix, `code` and `correlationId` extension members; add the row to `docs/adr/README.md` (Constitution VIII, research R6)

**Checkpoint**: Error contract is enforced by tests (SC-005).

---

## Phase 7: User Story 5 - Work in a consistent repository (Priority: P3)

**Goal**: Code-style checks per application; IDE and build output never appear in git.

**Independent Test**: Introduce a formatting violation and see each check fail naming the
file; after a full build, run and IDE session, `git status --short` shows nothing generated
(quickstart Â§9).

### Tests for User Story 5 âš ï¸

- [X] T050 [US5] Verify the checks reject violations: temporarily misformat one Java file and one TSX file, confirm `.\mvnw spotless:check` and `npm run lint` / `npm run format:check` fail and name the files, then revert (FR-025)

### Implementation for User Story 5

- [X] T051 [US5] Add the Spotless Maven plugin 3.12.0 to `backend/pom.xml` with `palantirJavaFormat`, `removeUnusedImports`, `trimTrailingWhitespace`, `endWithNewline`, and the `check` goal bound to `verify`; run `.\mvnw spotless:apply` once to format existing code (FR-025, research R13)
- [X] T052 [P] [US5] Create `frontend/eslint.config.js` (flat config: `@eslint/js` recommended, typescript-eslint `strictTypeChecked`, `eslint-plugin-react-hooks` recommended, `globals.browser`; ignore `dist`, `playwright-report`, `test-results`), `frontend/.prettierrc.json` and `frontend/.prettierignore`; run `npm run format` once (FR-025, research R13)
- [X] T053 [US5] Hygiene verification: after `.\mvnw verify`, `npm run build`, `npm test`, `npm run test:e2e` and opening the project in an IDE, `git status --short` lists no generated files; fix `.gitignore` if anything appears (FR-022, SC-006)

**Checkpoint**: All five stories are complete.

---

## Phase 8: Polish & Cross-Cutting Concerns

- [X] T054 [P] Update `README.md`: prerequisites (JDK 25, Node 26, Docker Desktop), configuration (`.env`), start/stop/reset database, run backend, run frontend, all test and code-style commands, and troubleshooting for the edge cases in spec.md (FR-026)
- [X] T055 [P] Update `CLAUDE.md`: replace "Current state" and the Node line under "Local environment" with the real state and Node 26; add a "Commands" section listing build, run, test, e2e, lint/format and database commands (FR-027)
- [X] T056 Run the full [quickstart.md](quickstart.md) from a fresh clone of the branch into a temporary directory (Â§1â€“Â§9), timing setup against SC-001 and test durations against SC-003; record the results in the PR description
- [X] T057 Final gate: confirm no `TODO`/debug leftovers, no secrets (`git grep -nI -E "password|secret" -- . ':!*.md' ':!.env.example'` reviewed), every FR-001â€“FR-029 traced to a task, and all test commands pass; report any failure verbatim

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies. T004 after T002; T008 after T006â€“T007.
- **Foundational (Phase 2)**: Depends on Setup. Blocks all user stories.
- **US1 (Phase 3)**: Depends on Foundational.
- **US2 (Phase 4)**: Depends on Foundational. Its e2e smoke test (T035, T039) needs US1's
  status page to exist.
- **US3 (Phase 5)**: Depends on Foundational. T041 tests `StartupDiagnostics` from US1 (T028).
- **US4 (Phase 6)**: Depends on Foundational. T046 documents the US1 endpoint.
- **US5 (Phase 7)**: Depends on code existing in both applications (after US1 is practical).
- **Polish (Phase 8)**: After all stories.

### User Story Dependencies

```text
Setup â”€â–º Foundational â”€â–º US1 â”€â”¬â”€â–º US2 (e2e needs status page)
                              â”œâ”€â–º US3 (diagnostics test)
                              â”œâ”€â–º US4 (API docs test)
                              â””â”€â–º US5 â”€â–º Polish
```

US3 and US4 are otherwise independent of each other and of US2.

### Within Each User Story

Tests first (they must fail) â†’ models/DTOs â†’ services â†’ endpoints/UI â†’ story test run.

### Parallel Opportunities

- Setup: T002, T003, T005, T009, T010, T011, T012 in parallel after T001.
- Foundational: T014, T015, T016, T017 in parallel after T013.
- US1 tests T019â€“T023 in parallel; implementation T024, T025, T028, T029, T030 in parallel.
- After US1: US3 and US4 phases can proceed in parallel.

---

## Parallel Example: User Story 1

```text
# Tests together:
T019 StatusServiceTest       T020 StatusControllerTest     T021 StatusApiIT
T022 FlywayMigrationIT       T023 StatusPage.test.tsx

# Independent implementation pieces together:
T024 SystemStatusResponse    T025 DatabaseStatusCheck      T028 StartupDiagnostics
T029 FailureAnalyzer         T030 tokens.css/global.css
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Phase 1 Setup â†’ Phase 2 Foundational.
2. Phase 3 (US1) â†’ stop and validate with quickstart Â§2â€“Â§6.

### Incremental Delivery

US1 â†’ US2 (test commands, e2e) â†’ US3 (config safety) â†’ US4 (error contract) â†’ US5 (style,
hygiene) â†’ Polish. Run the story checkpoint after each phase.

### Single Developer Strategy

Work sequentially in the order above. Use [P] markers only to batch file creation, not to skip
tests.

---

## Notes

- **Prerequisite (owner)**: install Node.js 26 LTS before T009; the machine currently has
  Node 22 and `engine-strict` will block `npm ci`.
- **Package name**: `com.nikhilamin.cooknote` (research R17).
- **Formatter**: palantir-java-format (research R13).
- Commit after each phase or logical group, only when the owner asks.
- Never mark a task done unless its tests or verification actually ran.
