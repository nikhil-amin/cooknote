# Implementation Plan: AI Recipe Creation

**Branch**: `003-ai-recipe-creation` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/003-ai-recipe-creation/spec.md`

## Summary

A signed-in user describes a recipe in free text; CookNote stores the text as an immutable
submission, analyses it in the background with the deterministic fake analyzer, validates the
output, and lets the owner review, edit and explicitly save a private recipe. Failures never
lose text, and the owner can retry after a cooldown, up to a limit.

**Backend.**
- New `submission` capability: REST endpoints under `/api/v1/submissions` (submit, list, get,
  retry, save), a PostgreSQL-backed job model exactly as in ADR-0007 (the submission row is the
  job; `FOR UPDATE SKIP LOCKED` claims; conditional updates fenced by the attempt number;
  lease-based recovery), an `analysis_attempt` history, and a scheduled poller with a 2-thread
  executor.
- Sub-package `submission.analysis`: the `RecipeAnalyzer` contract, the rule-based
  `FakeRecipeAnalyzer` (word lists, explicit-only durations, deliberate failure simulation behind
  a setting), and the strict `DraftValidator` that turns untrusted output into a `Draft` or a
  categorised failure.
- New `recipe` capability: relational `Recipe` entity (ordered ingredients and steps) created
  only by the save transaction.
- Submissions and attempts use `JdbcClient`; recipes use JPA; both share one transaction.
- Account deletion needs no code change: new foreign keys cascade inside the existing
  transaction.

**Frontend.** Four screens (Add Recipe, Pending AI submissions, Submission, Review), a polling
hook with backoff, a retry countdown, and an accessible draft editor with move up/down buttons.
The landing page gains Add Recipe and Pending AI submissions.

**Tests.** Unit tests for the fake analyzer (reference set), validator, content rules,
transitions and retry policy; Testcontainers integration tests for claiming, fencing, timeout,
recovery, retry and save concurrency, immutability, ownership, deletion cascade and logging;
component tests; end-to-end tests for journeys §7.1 and §7.7 plus axe and keyboard checks.

Decisions are justified in [research.md](research.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: **None new** (research R16). Uses Spring Boot 4.2 (MVC, Data JPA,
JDBC `JdbcClient`, scheduling, `ThreadPoolTaskExecutor`), Jackson 3 (already present), Java 25
virtual threads; React 19 and React Router 8.

**Storage**: PostgreSQL 18. New Flyway migrations `V4__submission.sql` (submission,
analysis_attempt, immutability trigger) and `V5__recipe.sql` (recipe, recipe_ingredient,
recipe_step) ([data-model.md](data-model.md)). Fake-analyzer word lists as text resources under
`backend/src/main/resources/submission/fake-analyzer/`.

**Testing**: JUnit, Mockito, AssertJ, Spring Boot Test with Testcontainers PostgreSQL and
`MutableTestClock`; Vitest with Testing Library; Playwright with axe. Mapping to success
criteria in [quickstart.md](quickstart.md).

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**:
- Draft visible within 10 s of Analyse Recipe in 95% of local runs (SC-002): 1 s poller, fake
  analysis in milliseconds, UI polling from 1 s → typically 2–3 s.
- List and status endpoints use the partial indexes in data-model.md; the list is paged in the
  database (NFR-PERF-01).

**Constraints**:
- No paid or live AI calls; the fake is the only analyzer (Constitution V).
- Original text immutable in application and database (trigger).
- No table, column or endpoint for publishing, photos, recipe management or admin.
- Nothing from submission text, drafts or recipes in logs.

**Scale/Scope**: Local MVP. About 30 backend classes, 2 migrations, 5 endpoints; about 15
frontend modules, 4 new screens; 4 new e2e specs.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one Maven module; capability packages; thin controllers; DTOs only | ✅ | ✅ New `submission` and `recipe` capability packages (R1); controller delegates to `SubmissionService`; request/response records; entities and `Draft` JSON never exposed directly |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; no speculative code | ✅ | ✅ No new dependencies (R16). No visibility, published-at, photo or admin columns (data-model). Only spec-required settings are configurable; poll interval and pool size are constants (R3). No discard action (spec Assumptions). FR-AI-18 not built (OD-06) |
| III. Testing | Unit tests for rules, transitions, validation, authorization; Testcontainers ITs for persistence, locking, transactions, API; component and e2e tests | ✅ | ✅ Every SC-001–SC-011 mapped in [quickstart.md](quickstart.md); concurrency tests for claim, retry and save; journeys §7.1 and §7.7 as e2e |
| IV. Security and privacy | Server-side authorization with ownership; CSRF; validation at the boundary; nothing sensitive in logs | ✅ | ✅ Owner predicate in every statement, 404 for foreign IDs (R14); CSRF unchanged for new `POST`s; code-point limits and NUL check (R12); `SubmissionEventLog` cannot take text (R17) |
| V. Trustworthy AI | Text persisted first and immutable; contract-only dependency; strict validation; no invention; no auto-save; PostgreSQL jobs with transitions, concurrency, idempotent retry, recovery; fake only | ✅ | ✅ R4–R11, R15. Save only by explicit owner `POST`. Failure simulation off by default |
| VI. Data integrity | Immutable owner IDs; Flyway only; FK-backed atomic deletion; explicit concurrency; DB pagination and indexes | ✅ | ✅ V4, V5; `ON DELETE CASCADE` to `user_account`; conditional updates + fencing; unique `source_submission_id`; recipe `version`; partial indexes |
| VII. Local-first | No cloud; non-interactive commands; config from env with example | ✅ | ✅ Six settings in [contracts/configuration.md](contracts/configuration.md) and `.env.example` |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ Two dated ADR notes (ADR-0005, ADR-0007) approved by the owner and added (no new ADR needed) |

**Result**: PASS. The owner approved both ADR notes on 2026-12-10. No violations, so Complexity
Tracking is empty.

## Owner decisions at plan review (2026-12-10)

All five items below were **approved** by the project owner, including both ADR notes, which
have been added to ADR-0005 and ADR-0007.

1. **ADR-0005 note** (research R5): the analyzer request carries the attempt number as well as
   the text, so the deterministic fake can fail on attempt 1 and succeed on a retry. Real
   providers ignore it.
2. **ADR-0007 note** (research R3, R4, R8, R9): records the settled details — OD-03 resolved
   (60 s cooldown, 5 owner retries, both configurable; automatic recoveries do not count);
   2-minute lease, 3 automatic recoveries, 30 s timeout (configurable); 1 s poll and 2 worker
   threads (constants); column names as in data-model.md.
3. **Confirm**: the draft is stored as `jsonb` on the submission (research R6) — requirements §5
   requires relational storage for *saved recipes*, which this plan keeps.
4. **Confirm**: no `visibility` column until the publishing feature (data-model.md, recipe);
   every recipe is private because nothing can publish.
5. **Note**: the §7.7 end-to-end test waits the real 60 s cooldown (research R19).

The ADR notes are part of this feature's change; the `CLAUDE.md`
"Current state" update is made during implementation.

## Project Structure

### Documentation (this feature)

```text
specs/003-ai-recipe-creation/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R19
├── data-model.md                # Phase 1: submission, analysis_attempt, recipe (+ children), transitions
├── quickstart.md                # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── submissions-api.md       # 5 endpoints, error codes, logged events
│   ├── analyzer-contract.md     # RecipeAnalyzer, output schema, validation stages, simulation
│   ├── configuration.md         # 6 new settings
│   └── ui-screens.md            # Routes, screens, components, error → UI behaviour
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
.env.example                                   # + 6 analysis/retry settings (simulation true)

backend/src/main/
├── java/com/nikhilamin/cooknote/
│   ├── submission/                                    # Capability: AI submissions
│   │   ├── SubmissionController.java                  # /api/v1/submissions …
│   │   ├── SubmissionService.java                     # submit, list, get, retry, save (transactions)
│   │   ├── SubmissionRepository.java                  # JdbcClient: insert, page, find, retry, save, claim, complete
│   │   ├── AnalysisAttemptRepository.java             # JdbcClient: insert, finish, interrupt
│   │   ├── SubmissionStatus.java                      # enum + allowed transitions
│   │   ├── AttemptTrigger.java, AttemptOutcome.java
│   │   ├── RetryPolicy.java                           # cooldown/limit arithmetic (Clock)
│   │   ├── AnalysisPoller.java                        # @Scheduled 1 s; skipped when poller disabled
│   │   ├── AnalysisWorker.java                        # claim → analyse (virtual thread, timeout) → validate → complete; runOnce()
│   │   ├── AnalysisRecovery.java                      # @Scheduled 30 s + ApplicationReadyEvent
│   │   ├── SubmissionProperties.java                  # cooknote.analysis.*; validated
│   │   ├── SubmissionEventLog.java                    # cooknote.submission logger
│   │   ├── SubmissionErrors.java                      # codes in contracts/submissions-api.md
│   │   ├── dto/                                       # SubmitRequest, SubmissionResponse, SubmissionPage, SaveRecipeRequest, SaveRecipeResponse …
│   │   └── analysis/
│   │       ├── RecipeAnalyzer.java, AnalysisRequest.java, AnalyzerResult.java, FailureCategory.java
│   │       ├── Draft.java                             # record (+ ingredient record)
│   │       ├── DraftValidator.java                    # empty → JSON → object → schema → rules
│   │       ├── FakeRecipeAnalyzer.java                # rule-based parser (research R10)
│   │       ├── FakeFailureSimulation.java             # #fake:<mode>[-once] (research R11)
│   │       └── WordLists.java                         # loads fake-analyzer resources once
│   ├── recipe/                                        # Capability: recipes (creation only in this feature)
│   │   ├── Recipe.java                                # JPA entity; @ElementCollection ingredients/steps with @OrderColumn; @Version
│   │   ├── RecipeIngredient.java                      # @Embeddable
│   │   ├── RecipeRepository.java
│   │   ├── RecipeService.java                         # createFromReview(owner, submissionId, RecipeContent)
│   │   ├── RecipeContent.java                         # record (reviewed values)
│   │   └── RecipeContentRules.java                    # FR-022 limits; ANALYZER_OUTPUT / SAVE modes; field paths
│   └── shared/
│       ├── config/SchedulingConfig.java               # @EnableScheduling + analysisExecutor (2 threads)
│       └── config/StartupDiagnostics.java             # + "Analysis: …" line
└── resources/
    ├── application.yaml                               # + cooknote.analysis.*
    ├── submission/fake-analyzer/ingredients.txt, non-veg.txt, units.txt, vague-quantities.txt, main-ingredients.txt
    └── db/migration/V4__submission.sql, V5__recipe.sql

backend/src/test/
├── resources/application-test.yaml                    # + poller-enabled false, fake-failure-simulation true
├── resources/submission/fake-analyzer/reference/      # ≥ 10 NN-name.txt + NN-name.expected.json
└── java/com/nikhilamin/cooknote/
    ├── submission/analysis/FakeRecipeAnalyzerTest.java          # reference set (SC-006) + rules
    ├── submission/analysis/FakeFailureSimulationTest.java
    ├── submission/analysis/DraftValidatorTest.java              # one case per stage/rule (SC-007)
    ├── submission/SubmissionStatusTest.java, RetryPolicyTest.java, SubmissionPropertiesTest.java
    ├── submission/SubmissionApiIT.java                          # submit/get/list, validation, paging
    ├── submission/AnalysisWorkerIT.java                         # claim concurrency, outcomes, timeout, fencing
    ├── submission/AnalysisPollerIT.java                         # poller enabled: submit → ANALYSIS_READY
    ├── submission/AnalysisRecoveryIT.java
    ├── submission/RetryIT.java                                  # cooldown, limit, parallel retries (SC-004)
    ├── submission/SaveRecipeIT.java                             # save, validation, parallel saves (SC-004)
    ├── submission/OriginalTextImmutabilityIT.java               # SC-003 + trigger
    ├── submission/SubmissionOwnershipIT.java                    # SC-008
    ├── recipe/RecipeContentRulesTest.java
    ├── account/AccountDeletionIT.java                           # extended (SC-009)
    ├── shared/security/SensitiveLoggingIT.java, CsrfIT.java     # extended (SC-010, FR-027)
    ├── shared/web/ApiDocsIT.java                                # extended
    ├── shared/config/StartupDiagnosticsTest.java                # analysis line
    └── shared/config/FlywayMigrationIT.java                     # version 5

frontend/
├── src/
│   ├── App.tsx                                        # + 4 routes
│   ├── auth/returnTo.ts (+ test)                      # + new routes, ID patterns
│   ├── components/forms/TextAreaField.tsx (+ test)
│   ├── features/account/LandingPage.tsx (+ test)      # + Add Recipe, Pending AI submissions
│   └── features/submissions/
│       ├── submissionsApi.ts (+ test)                 # typed calls + error-code mapping
│       ├── usePolling.ts (+ test)                     # backoff, visibility pause
│       ├── AddRecipePage.tsx (+ test)
│       ├── SubmissionsPage.tsx (+ test)
│       ├── SubmissionPage.tsx (+ test)                # pending/processing/failed/ready/saved views
│       ├── RetryCountdown.tsx (+ test)
│       ├── ReviewPage.tsx (+ test)
│       ├── IngredientListEditor.tsx, StepListEditor.tsx, NotesEditor.tsx (+ tests)
│       └── submissions.css
└── e2e/
    ├── helpers.ts                                     # + addRecipeViaUi, waitForStatus
    ├── ai-recipe-journey.spec.ts                      # §7.1 (SC-001)
    ├── ai-failure-retry.spec.ts                       # §7.7 (SC-005), 3-minute timeout
    ├── keyboard.spec.ts                               # + Add Recipe and review flow
    └── accessibility.spec.ts                          # + new screens (SC-011)

docs: README.md (adding a recipe, failure simulation), CLAUDE.md (current state), 001
configuration contract (new rows), ADR-0005 and ADR-0007 notes (added at plan review).
```

**Structure Decision**: The monorepo layout is unchanged. Backend code goes into two new
capability packages, `submission` (with the `analysis` sub-package for the analyzer contract,
fake and validator) and `recipe`; scheduling configuration goes into `shared/config`. Frontend
code goes into a new `features/submissions` folder, with one new shared form component.

## Complexity Tracking

No violations. The table is intentionally empty.
