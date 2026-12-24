<!--
Sync Impact Report
- Version change: 3.2.0 → 3.2.1 (PATCH: says when the live move of feature 016 is done)
- Previous change, same day: 3.1.0 → 3.2.0 (MINOR: hosting widened by accepted decisions)
- Principle VII: hosting is limited to accepted decisions 0020 to 0022 and 0026 to 0028 (Amplify
  Hosting, Lambda and Neon replace the Lightsail server once the live move of feature 016 is done).
- Principle V and the "Async processing" baseline: decision 0027 lets an asynchronous Lambda
  invocation start an analysis; the job itself stays in PostgreSQL.
- Approved by the project owner on 2026-12-23.
-->

# CookNote Constitution

## Core Principles

### I. Mandated Stack and Monorepo Structure

- The frontend MUST be React (with TypeScript); the backend MUST be Java. These are not
  open to substitution.
- The repository MUST be a monorepo with the frontend in `frontend/` (one npm project) and
  the backend in `backend/` (one Maven application module).
- Backend code MUST be organized by business capability (e.g. `account`, `submission`,
  `recipe`, `bookmark`, `admin`), not by technical layer. Additional Maven modules MUST NOT
  be introduced without an accepted ADR.
- Controllers MUST stay thin; business rules live in capability services; JPA entities
  MUST NOT be exposed through the API — request/response DTOs are used instead.

Rationale: a single deployable needs one backend module; capability packages keep each
feature cohesive and avoid dependency cycles between artificial modules.

### II. Simplicity and Scope Discipline

- Every feature MUST trace to the product description in `docs/product.md`.
- Features listed as MVP exclusions MUST NOT be built, partially built, hidden behind
  flags, or anticipated with unused tables, columns or endpoints.
- New dependencies, abstractions, modules or infrastructure MUST be justified in the
  feature plan's Complexity Tracking table; the simplest option that meets the requirement
  wins.
- Speculative generality (unused extension points, premature configurability) MUST NOT be
  added.

Rationale: a small, focused product stays maintainable only if scope and complexity are
actively defended.

### III. Test-Driven Quality (NON-NEGOTIABLE)

- Automated tests are mandatory for every feature. This overrides any template wording that
  marks tests as optional: generated task lists MUST include test tasks.
- Business rules, state transitions, authorization and validation MUST have unit tests.
- Persistence, transactions, locking and API behaviour MUST have integration tests against
  real PostgreSQL via Testcontainers; in-memory database substitutes MUST NOT be used.
- Frontend components with behaviour MUST have component tests; the critical user journeys
  (register and add a recipe, publish, save, edit, make private, delete, owner and admin retry,
  account deletion) MUST be covered by end-to-end tests before the MVP is declared done.
- Tests for a change SHOULD be written before or alongside the implementation, and MUST
  fail without it.
- Tests MUST NOT be reported as passing unless they were actually executed; failures are
  reported verbatim.

Rationale: privacy, deletion and AI-failure rules are easy to break silently; only tests
make them dependable.

### IV. Security and Privacy by Default

- Authentication MUST use server-side sessions with secure, HttpOnly, SameSite cookies and
  CSRF protection; sessions MUST be invalidated on logout, password change and account
  deletion. Tokens MUST NOT be stored in browser storage.
- Every protected operation MUST be authorized on the server (role and ownership checks).
  Hiding UI elements is never an access control.
- Credentials, keys, passwords and secrets MUST NOT be committed to source control. Only
  example configuration files with placeholder values are committed.
- Passwords, session identifiers, tokens and sensitive user data MUST NOT appear in logs or
  API responses; stack traces MUST NOT be returned to clients.
- All input MUST be validated at the API boundary; queries MUST be parameterized; uploads
  MUST be validated by content as well as declared type.
- Recipes are private by default; private data MUST never be visible to anyone except its
  owner.

Rationale: CookNote holds personal data and accounts without email recovery; mistakes
cannot be undone by users.

### V. Trustworthy AI Processing

- The user's submitted text MUST be persisted before analysis and stored independently of AI
  output; analysis MUST never modify or overwrite it, and it MUST never be lost. Only its owner
  may edit it, and only before analysis starts or after analysis fails.
- Business logic MUST depend only on the analyzer contract, never on a specific provider.
- Every analyzer result (real or simulated) MUST be validated against a strict schema and
  business rules before a recipe is created from it; invalid output results in a recorded
  failure.
- AI MUST NOT invent ingredients, quantities or durations. A recipe is created only from a
  validated analysis of its owner's text, and always as private. AI and admin actions MUST
  never publish a recipe; publishing is always the owner's own action.
- Analysis MUST run asynchronously through PostgreSQL-backed jobs with defined state
  transitions, concurrency control, idempotent retries and crash recovery (ADR-0007, ADR-0027).
- No paid or live AI API call may be made except under an accepted ADR that sets the rules for
  choosing the provider, the model and the cost limits (ADR-0018). Recipes are analysed only by a
  configured live analyzer; without one, entries wait. Automated tests use simulated provider
  servers, never a live provider.

Rationale: AI output is untrusted input; the user's own words are the system of record.

### VI. Data Integrity

- Ownership MUST reference immutable internal user IDs, never usernames.
- Database schema changes MUST be made only through versioned Flyway migrations; applied
  migrations MUST NOT be edited.
- Operations that must be atomic — privacy changes with bookmark removal, recipe deletion,
  account deletion — MUST execute in a single database transaction, backed by foreign-key
  constraints (ADR-0011).
- Non-transactional side effects (e.g. file deletion) MUST run after commit and MUST be
  recoverable by an automatic cleanup process.
- Concurrent updates MUST be handled explicitly (row locks or optimistic versioning), never
  by last-write-wins by accident.
- List endpoints MUST paginate in the database; common access paths MUST be indexed.

Rationale: bookmarks, privacy and deletion rules are only true if the database enforces them.

### VII. Local-First Reproducible Development

- The complete application MUST run and be tested locally without cloud services.
- The JDK version (Java 25 LTS) and Node version MUST be pinned; Maven MUST be invoked via
  the committed Maven Wrapper.
- Local PostgreSQL MUST run through Docker Compose; configuration MUST come from
  environment variables documented in a committed example file.
- Every build and test MUST run through non-interactive, committed commands so CI can be
  added later without build changes.
- Deployment, hosting and cloud infrastructure are limited to what accepted decisions bring
  in: 0021 and 0022 (S3, GitHub Actions) and 0026 to 0028 (AWS Amplify Hosting, AWS Lambda and Neon).
  The Lightsail server of 0020 and GitHub Container Registry stay in use until the live move of
  feature 016 is done, which is when the site's address is switched. After that the server only
  holds the old data until it has been imported.

Rationale: reproducible local builds are the foundation for every later stage.

### VIII. Explicit Decisions and Approval Gates

- Significant architecture or technology decisions MUST be recorded as numbered decisions (ADRs)
  in `docs/architecture.md`;
  a decision is binding only once the project owner accepts it.
- Product requirements MUST NOT be changed, and product decisions MUST NOT be made, without
  the project owner's approval.
- Ambiguity MUST be resolved by asking the owner, not by assumption; unresolved questions
  are recorded as open decisions.
- Work proceeds one approved feature at a time; nothing is merged without owner review.

Rationale: the owner is accountable for the product; assistants and contributors propose,
the owner decides.

## Technology and Architecture Constraints

| Area | Baseline | Source |
|---|---|---|
| Frontend | React, TypeScript, Vite | Mandatory / ADR-0002 |
| Backend | Java 25 LTS, Spring Boot (latest stable compatible release chosen at planning), Spring MVC, Spring Security, Spring Data JPA, Bean Validation | Mandatory / ADR-0003 |
| Build | Maven Wrapper (backend), npm (frontend) | ADR-0003 |
| Database | PostgreSQL, Flyway | ADR-0004 |
| Local runtime | Docker Desktop, Docker Compose | ADR-0004 |
| Testing | JUnit 5, Mockito, Spring Boot Test, Testcontainers; frontend and E2E tooling chosen in the foundation plan | Principle III |
| Authentication | Server-side sessions (Spring Security; Spring Session JDBC evaluated) | ADR-0006 |
| AI | `RecipeAnalyzer` contract; one live analyzer over any Spring AI chat model, configured by the owner; simulated providers in tests | ADR-0005, ADR-0018, ADR-0019 |
| Async processing | PostgreSQL-backed job state; no message broker; started in process or by an asynchronous Lambda invocation | ADR-0007, ADR-0027 |
| API | REST under `/api/v1`, OpenAPI documentation, consistent error responses | `docs/product.md` |

Changing any baseline requires an accepted ADR and, where a principle is affected, a
constitution amendment.

## Development Workflow and Quality Gates

**Document hierarchy** (ADR-0001). Precedence when documents conflict:

1. This constitution — permanent engineering principles.
2. `docs/product.md` — product scope, rules and exclusions.
3. Accepted decisions in `docs/architecture.md` — architecture and technology.
4. Spec Kit feature artifacts in `specs/###-feature/`.
5. `CLAUDE.md` — repository working instructions.

A conflict is resolved by amending the higher document, never by silently diverging.

**Feature workflow.** Each feature follows Spec Kit: specify → (clarify) → plan → tasks →
implement, with owner review after the spec and after the plan. The plan's Constitution
Check MUST pass, or each violation MUST be justified in Complexity Tracking and approved.

**Branching** (ADR-0013). Each numbered feature has its own branch created from
`master`. Every change reaches `master` through a pull request, merged only after owner
review; nothing is merged automatically.

**Definition of done** for a feature:

- All tasks complete and traced to the product description.
- All automated tests written for the feature pass when executed locally.
- No secrets, credentials or debug leftovers in the change.
- Documentation, decisions and the example configuration updated where behaviour or setup changed.
- Owner has reviewed the change.

**CI/CD and license.** GitHub Actions runs the checks and deploys (decision 0022); builds MUST
stay non-interactive so CI and local runs use the same commands. The license is the owner's
choice recorded in decision 0023 and MUST NOT be changed without the owner.

## Governance

- This constitution supersedes all other practices and documents in this repository.
- Amendments are proposed as a change to this file with a Sync Impact Report, reviewed and
  approved by the project owner, and committed with the version and amendment date updated.
- Versioning follows semantic versioning:
  - MAJOR: removal or incompatible redefinition of a principle or governance rule.
  - MINOR: a new principle or section, or materially expanded guidance.
  - PATCH: clarifications and wording fixes with no change in meaning.
- Compliance is checked at every plan (Constitution Check), at task generation, and at
  owner review of each feature. Non-compliance blocks the merge unless an approved
  Complexity Tracking justification exists.
- Runtime working guidance for AI assistants lives in `CLAUDE.md` and MUST NOT contradict
  this constitution.

**Version**: 3.2.1 | **Ratified**: 2026-12-07 | **Last Amended**: 2026-12-23
