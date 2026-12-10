# Feature Specification: Project Foundation

**Feature Branch**: `001-project-foundation`

**Created**: 2026-12-09

**Status**: Draft

**Input**: User description: "Project foundation for CookNote. Establish the runnable, testable monorepo skeleton so every later feature starts from a working base: a backend application and a frontend application that a developer can start locally with documented steps; a local database started with one command; database schema versioning in place; a health/status capability that shows the backend is running and can reach the database, and a minimal frontend page (CookNote brand, Warm Cookbook colours) that displays that status through the same origin; environment-based configuration with a committed example file and no secrets in source control; automated test harnesses for backend (unit and integration against a real database) and frontend, each runnable with one non-interactive command; pinned toolchain versions; consistent API error response format; repository hygiene (ignore rules incl. IDE folders like .idea, line-ending normalization, editor config); local setup instructions in the README and commands recorded in CLAUDE.md. No product features (no accounts, recipes, AI), no deployment, no CI."

**Traces to**: NFR-DEV-01, NFR-DEV-02, NFR-DEV-03, NFR-DEV-04, NFR-SEC-07, NFR-SEC-08, NFR-SEC-09;
Constitution principles I, III, VII; ADR-0002, ADR-0003, ADR-0004.

## User Scenarios & Testing *(mandatory)*

The primary actor for this feature is the **developer** (initially the project owner) who
works on CookNote locally. The secondary actor is a **visitor** who opens the application in a
browser and sees the status page.

### User Story 1 - Run CookNote locally from a fresh clone (Priority: P1)

A developer clones the repository onto a machine that has the documented prerequisites
installed, follows the README, starts the local database, the backend and the frontend, and
opens the application in a browser. They see a CookNote-branded status page confirming that
the backend is running and can reach the database.

**Why this priority**: Every later feature depends on a working, documented local
environment. Without it nothing else can be built or verified.

**Independent Test**: On a clean checkout, follow only the README steps and confirm the status
page shows the backend and database as healthy.

**Acceptance Scenarios**:

1. **Given** a fresh clone and the documented prerequisites installed, **When** the developer
   follows the README setup steps in order, **Then** the application starts without any
   undocumented step and the status page reports the backend as up and the database as reachable.
2. **Given** the local database is started for the first time, **When** the backend starts,
   **Then** the database schema is brought to the current version automatically and the
   applied version is visible in the backend's startup output.
3. **Given** the application is running, **When** the visitor opens the frontend address,
   **Then** the page uses the CookNote name, tagline and Warm Cookbook colours and retrieves
   status through the same browser origin as the page itself.
4. **Given** the developer stops and restarts the local database, **When** they restart the
   backend, **Then** previously stored data is still present.

---

### User Story 2 - Run all automated tests with one command each (Priority: P1)

A developer runs the backend test suite with one command and the frontend test suite with one
command. Neither command prompts for input. Backend integration tests run against a real,
disposable database instance that is isolated from the developer's local data.

**Why this priority**: The constitution makes tests mandatory; every later feature must be
able to add tests to a working harness from day one.

**Independent Test**: On a clean checkout with prerequisites running, execute each documented
test command and confirm it completes, reports results, and exits with success.

**Acceptance Scenarios**:

1. **Given** a fresh clone, **When** the developer runs the documented backend test command,
   **Then** unit tests and database integration tests execute, and the command exits with a
   success status when all pass and a failure status when any fail.
2. **Given** the developer's local database contains data, **When** the backend integration
   tests run, **Then** that data is neither read nor modified.
3. **Given** a fresh clone, **When** the developer runs the documented frontend test command,
   **Then** component tests execute non-interactively and exit with a success or failure status.
4. **Given** the application is running locally, **When** the developer runs the documented
   end-to-end test command, **Then** a smoke test opens the status page in a browser and
   verifies that it reports a healthy system.

---

### User Story 3 - Configure the application without committing secrets (Priority: P2)

A developer copies a committed example configuration file, fills in local values, and runs
the application. Real values stay out of version control.

**Why this priority**: Prevents credential leaks from the very first commit (NFR-SEC-09) and
makes setup repeatable.

**Independent Test**: Inspect the repository for the example file and ignore rules; start the
application with and without required settings and observe the behaviour.

**Acceptance Scenarios**:

1. **Given** the repository, **When** the developer looks for configuration guidance, **Then**
   a committed example file lists every setting with a description and placeholder value only.
2. **Given** the developer creates their local configuration file, **When** they check the
   working tree status, **Then** that file is ignored by version control.
3. **Given** a required setting is missing, **When** the backend starts, **Then** it stops with
   a message naming the missing setting, without printing any secret values.
4. **Given** the application starts successfully, **When** the developer reads the startup
   output, **Then** it shows useful diagnostics (active configuration profile, database
   location, schema version) and never shows passwords or secrets.

---

### User Story 4 - Receive consistent, safe API errors (Priority: P2)

Any client of the backend receives errors in one consistent, documented format, with no
internal details exposed. Later features reuse this format.

**Why this priority**: A shared error contract avoids inconsistent handling across every
future feature and prevents leaking internals (NFR-SEC-07).

**Independent Test**: Request an unknown API address and trigger a simulated internal failure
in a test; compare both responses against the documented format.

**Acceptance Scenarios**:

1. **Given** the backend is running, **When** a client requests an API address that does not
   exist, **Then** the response has a "not found" status and a body in the standard error format.
2. **Given** an unexpected internal failure occurs while handling a request, **When** the
   client receives the response, **Then** it has a server-error status, a body in the standard
   error format with a generic message, and no stack trace or internal detail.
3. **Given** the backend is running, **When** the developer opens the locally available API
   documentation, **Then** the status capability and the error format are described.

---

### User Story 5 - Work in a consistent repository (Priority: P3)

A developer using any editor or IDE produces files with consistent line endings, encoding and
indentation, and IDE or build output never appears as untracked changes.

**Why this priority**: Removes recurring noise (the current line-ending warnings and the
untracked `.idea/` folder) before real code arrives.

**Independent Test**: Build and run everything, open the project in an IDE, then confirm the
working tree shows no untracked generated files; inspect committed files for consistent line
endings.

**Acceptance Scenarios**:

1. **Given** the developer has built and run the application and opened it in their IDE,
   **When** they check the working tree status, **Then** no build output, dependency folders,
   IDE settings, local configuration or runtime data appear as changes.
2. **Given** a text file is committed from Windows, **When** it is stored in the repository,
   **Then** its line endings are normalized, and scripts that require a specific line ending
   keep it.
3. **Given** the developer runs the documented code-style check, **When** files violate the
   project's formatting rules, **Then** the check fails and names the files.

---

### Edge Cases

- **Database not running when the backend starts**: the backend refuses to start and prints a
  clear message naming the database address and how to start it; the status page meanwhile shows
  "backend unreachable" rather than a blank page.
- **Database stops while the application runs**: the status page reflects the outage on its
  next refresh and recovers automatically when the database returns.
- **Backend not running**: the status page shows a friendly "backend unreachable" message.
- **Container runtime not running**: the database start command and the integration tests
  fail fast with a message telling the developer to start it.
- **Port already in use**: startup fails with a message naming the port; ports are
  configurable through the example configuration.
- **Schema migration fails or the stored schema is newer than the code**: the backend refuses
  to start and reports which migration failed.
- **Wrong toolchain version installed**: the build fails early with a message naming the
  required version.
- **Local configuration file missing**: documented defaults suitable for local development
  apply where safe; settings without a safe default stop startup as in Story 3.

## Requirements *(mandatory)*

### Functional Requirements

**Repository structure and toolchain**

- **FR-001**: The repository MUST contain exactly two applications in separate top-level
  directories: one backend application and one frontend application (ADR-0002).
- **FR-002**: Required toolchain versions MUST be pinned in the repository and checked by the
  build, failing early with a clear message on a mismatch.
- **FR-003**: Building and running each application MUST require only the documented
  prerequisites; build tools that can be bootstrapped from the repository MUST be.

**Local runtime**

- **FR-004**: The local database MUST start and stop with one documented command each, and
  MUST keep its data across restarts, with a documented command to reset it.
- **FR-005**: The database schema MUST be versioned and applied automatically on backend
  startup; the foundation MUST include an initial baseline version.
- **FR-006**: In local development the frontend MUST reach the backend through the same
  browser origin as the page itself.

**Status capability**

- **FR-007**: The backend MUST expose a status capability reporting overall state, the
  backend's state and the database connectivity state, without authentication.
- **FR-008**: The status response MUST NOT reveal versions of internal components, connection
  details, hostnames, credentials or other internal information.
- **FR-009**: The frontend MUST provide a status page showing the CookNote name, tagline,
  and each reported state in plain language, using the Warm Cookbook palette and meeting
  WCAG 2.2 AA contrast for its text.
- **FR-010**: The status page MUST refresh the status periodically and handle the backend
  being unreachable with a friendly message.

**Configuration**

- **FR-011**: All environment-specific settings MUST come from environment configuration.
- **FR-012**: A committed example configuration file MUST document every setting with a
  description and placeholder value; the real local file MUST be ignored by version control.
- **FR-013**: Startup MUST fail with a message naming any missing required setting, and logs
  MUST never contain secret values.
- **FR-014**: The backend MUST log startup diagnostics: active profile, database location
  without credentials, and current schema version.

**Errors and API documentation**

- **FR-015**: Every API error MUST use one standard, documented format containing at least a
  status, a short title, a human-readable detail and the requested path.
- **FR-016**: Unexpected failures MUST return a generic message; stack traces and internal
  details MUST NOT appear in responses.
- **FR-017**: API paths MUST be versioned under a common prefix, and the API documentation
  MUST be browsable locally.

**Testing**

- **FR-018**: The backend MUST have one non-interactive command running unit and integration
  tests; integration tests MUST use a real, disposable database separate from local data.
- **FR-019**: The frontend MUST have one non-interactive command running component tests.
- **FR-020**: There MUST be one documented command running an end-to-end smoke test of the
  status page against the locally running application.
- **FR-021**: The foundation MUST ship with tests covering the status capability (healthy and
  database-unavailable states), the error format (not found and internal failure), schema
  migration on startup, and the status page (healthy, degraded and unreachable states).

**Repository hygiene and documentation**

- **FR-022**: Version-control ignore rules MUST exclude build output, dependency folders, IDE
  settings (including `.idea/`), local configuration files, logs and local runtime data.
- **FR-023**: Line endings MUST be normalized by repository rules, preserving required line
  endings for platform-specific scripts.
- **FR-024**: Shared editor settings MUST define encoding, indentation and final-newline rules.
- **FR-025**: Each application MUST have a documented code-style check command that fails on
  violations.
- **FR-026**: The README MUST contain local setup instructions: prerequisites, configuration,
  starting and stopping each component, resetting the database, and running every test command.
- **FR-027**: CLAUDE.md MUST list the build, run, test and code-style commands.

**Scope boundaries**

- **FR-028**: The foundation MUST NOT include accounts, authentication, recipes, submissions,
  AI analysis, photos or any other product capability, and MUST NOT add database tables for them.
- **FR-029**: The foundation MUST NOT include deployment configuration, cloud resources or CI
  pipelines; all commands MUST be non-interactive so CI can be added later (ADR-0010).

### Key Entities

- **System status**: overall state (healthy or degraded) plus a state for each checked
  component (backend, database). Computed on request, not stored.
- **API error**: status, title, detail, requested path; optionally a machine-readable error
  code for later features.
- **Configuration setting**: name, description, whether required, safe local default (if any),
  and whether it is secret.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Starting from a fresh clone on a machine with the prerequisites installed, a
  developer reaches a healthy status page within 15 minutes by following only the README
  (excluding first-time download time).
- **SC-002**: Every documented command runs to completion with zero interactive prompts.
- **SC-003**: The backend test command and the frontend test command each complete in under
  5 minutes on the development machine after the first run.
- **SC-004**: After the database is stopped, the status page shows it as unavailable within
  30 seconds, and shows it as healthy again within 30 seconds of it restarting.
- **SC-005**: 100% of tested error cases return the standard error format, and none contain a
  stack trace or internal detail.
- **SC-006**: The repository contains zero real secrets or credentials, and after a full build,
  run and IDE session the working tree shows zero untracked generated files.
- **SC-007**: The status page text meets WCAG 2.2 AA contrast, and every state is conveyed by
  text, not by colour alone.

## Assumptions

- Prerequisites the developer installs are those in the constitution and ADRs: Java 25 JDK,
  Node.js, and Docker Desktop. The exact Node version to pin is chosen in the plan.
- The status page is a temporary home page and will be replaced when product screens arrive;
  only its branding and colours carry forward.
- The status capability needs no authentication because it reveals only up/down states.
- An end-to-end smoke test harness is part of the foundation, because the constitution
  requires end-to-end coverage of critical journeys before the MVP is done. The owner may
  defer it to a later feature during review.
- A code-style check per application is part of the foundation; automatic formatting on
  commit (hooks) is not.
- Local database data persists between restarts by default; resetting is an explicit command.
- Packaging the frontend into the backend's deliverable is not part of this feature.
- Specific technology choices (frameworks, libraries, tool versions) are made in the plan,
  within the constraints of the constitution and the ADRs.
