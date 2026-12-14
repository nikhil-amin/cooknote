# Implementation Plan: Remove the Fake Analyzer

**Branch**: `014-remove-fake-analyzer` | **Date**: 2026-12-14 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/014-remove-fake-analyzer/spec.md` (approved 2026-12-14
with its defaults: a retry is refused while AI is not set up; `COOKNOTE_ANALYZER=fake` starts the app
as not configured with a warning; interrupted entries go back to waiting)

## Summary

Delete the fake analyzer and its failure simulation. Analysis then happens only through the live
`ChatModelRecipeAnalyzer` (feature 013), or not at all.

- **Not configured** is the new default. `COOKNOTE_ANALYZER` is empty (or the old `fake`), so
  `AnalyzerDefaults` sets Spring AI's selector to `none`. No provider client and no `RecipeAnalyzer`
  bean exist.
  - The worker claims nothing, so entries stay `PENDING_ANALYSIS`.
  - Recovery returns interrupted entries to waiting.
  - Owner and admin retries answer 503 `ANALYSIS_NOT_CONFIGURED`.
  - The settings endpoint gains `aiConfigured`, and the admin dashboard gains `ai.configured`. The
    entry form, the unfinished-entry page and the dashboard say analysis is not set up.
- **Backend tests** run against a **simulated provider**: the existing `StubOpenAiServer` gains a
  rule-based default answer and `#sim:<mode>[-once]` failure lines. A test-only environment
  post-processor starts one per test JVM and points the `test` profile at it. Tests that bring their
  own stub keep doing so.
- **End-to-end tests** run against a small Node simulated provider in `frontend/e2e/`. It follows the
  same rules and listens on a local port.
  - `scripts\start-local.ps1 -Simulated` starts it and points the backend at it through environment
    variables, so `.env` is not edited.
  - A Playwright global setup refuses to run unless the app reports the simulator as its provider.
- **No migration.** Old usage rows that name `fake` stay valid.

## Technical Context

**Language/Version**: Java 25, TypeScript/React/Vite, Node 26; unchanged.

**Primary Dependencies**: Spring Boot 4.2.0 and Spring AI 2.1.0, unchanged. No dependency is added
or removed: the simulators use the JDK's `HttpServer` (as `StubOpenAiServer` already does) and
Node's built-in `node:http`.

**Storage**: PostgreSQL 18; no schema change ([data-model.md](data-model.md)).

**Testing**: JUnit 5, Mockito, Spring Boot Test and Testcontainers against the simulated provider;
Vitest for the notices and the dashboard; Playwright against the Node simulated provider.

**Target Platform**: local Windows 11 (ADR-0004).

**Project Type**: web application (`backend/`, `frontend/`).

**Performance Goals**: unchanged. The simulator answers at once, so SC-002 of feature 010 (recipe
saved within 10 s) still holds in the journeys.

**Constraints**:

- no live provider is called by any test;
- the app starts with no AI settings;
- no `fake` code, resources or settings are left in `backend/src/main`;
- an `.env` from features 012 and 013 keeps working.

**Scale/Scope**:

- Backend: 4 classes and 4 resource files removed, about 10 classes changed.
- Backend tests: about 20 classes adapted, plus 2 new support classes and 2 new test classes.
- Frontend: 3 components changed.
- E2E: 1 simulator, 1 global setup and 5 specs adapted.
- Docs and scripts.

## Plan-time check (T001, before any other task)

Confirm against the Spring AI 2.1.0 jars or with a throwaway test, and record the results in
research.md:

1. With `spring.ai.model.chat=none`, neither the OpenAI nor the Anthropic starter creates a
   `ChatModel` or asks for a key (R1).
2. A test-only `EnvironmentPostProcessor` listed in `src/test/resources/META-INF/spring.factories`
   is applied with the main ones, and its values beat `application-test.yaml` (R7).
3. `node e2e/simulated-provider/server.ts` runs under Node 26 without a build step (R9).

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-checked after Phase 1 design.*

Checked against constitution 2.1.0. The amended Principle V (3.0.0, approved with the spec) is
applied by task T002.

| Principle | Status | Notes |
|---|---|---|
| I. Spec-driven, requirements traceable | ✅ | Every task traces to FR-001 to FR-015 of the spec and to FR-AI-19, FR-AI-20, FR-AI-27 and FR-ADM-03 |
| II. Simplicity, no speculative work | ✅ | Removes code. Adds no setting except the test-only switch; no new dependency. The `-Simulated` switch is the smallest way to run the e2e tests without editing `.env` |
| III. Tests mandatory | ✅ | Every test that used the fake moves to the simulated provider. New tests cover the not-configured behaviour (FR-011). The e2e journeys keep running (FR-012) |
| IV. Security and privacy | ✅ | No new endpoint. The new 503 problem reveals only that analysis is not set up. The simulators are test-only, bound to `localhost`, and never shipped |
| V. Trustworthy AI processing | ✅ after amendment | As amended: no fake default; tests use simulated providers. Validation, private save, persisted text and the async jobs are all unchanged. Not-configured never loses or alters text (BR-07) |
| VI. Data integrity | ✅ | No migration; states and transitions unchanged |
| VII. Accessibility | ✅ | The new notices use the existing `notice` pattern and are covered by the axe scans at 320, 390 and 1280 px |
| VIII. Local-first, no paid calls | ✅ | No analysis call at all by default; tests never leave the machine |
| Documentation hierarchy | ✅ | Conflicts listed in the spec. Constitution, requirements, ADR-0005, the new ADR-0019 (drafted, Proposed) and `CLAUDE.md` are amended in this feature |

**Post-design re-check**: unchanged; no violation, so Complexity Tracking is empty.

## Project Structure

### Documentation (this feature)

```text
specs/014-remove-fake-analyzer/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── configuration.md       # COOKNOTE_ANALYZER default, removed settings, -Simulated
│   ├── submissions-api.md     # aiConfigured, NOT_CONFIGURED, 503 ANALYSIS_NOT_CONFIGURED
│   ├── admin-api.md           # ai.configured, admin retry 503
│   ├── simulated-provider.md  # the rules both simulators follow
│   └── ui-screens.md          # notices and dashboard text
├── checklists/requirements.md
└── tasks.md                   # /speckit-tasks
```

### Source Code (repository root)

```text
backend/src/main/java/com/nikhilamin/cooknote/
├── shared/config/StartupDiagnostics.java          # "Analysis: not set up …" line
├── admin/ AdminQueryRepository, AdminDashboardService, dto/AdminDashboard   # ai.configured
└── submission/
    ├── AnalysisWorker.java          # optional analyzer; claims nothing without one
    ├── AnalysisRecovery.java        # never FAILED for INTERRUPTED while not configured
    ├── SubmissionService.java       # requireConfigured before budget, owner and admin retry
    ├── SubmissionErrors.java        # AnalysisNotConfiguredException (503)
    ├── RetryPolicy.java             # BlockedBy.NOT_CONFIGURED
    ├── SubmissionController.java, dto/SubmissionSettingsResponse.java   # aiConfigured
    ├── SubmissionProperties.java    # fakeFailureSimulation removed
    └── analysis/
        ├── AiProperties.java, AnalyzerDefaults.java, AnalyzerInfo.java,
        │   ChatModelAnalyzerConfiguration.java, RecipeAnalyzer.java     # "none" instead of "fake"
        └── FakeRecipeAnalyzer, FakeFailureSimulation, WordLists         # deleted
backend/src/main/resources/
├── application.yaml                              # chat: ${COOKNOTE_ANALYZER:none}
└── submission/fake-analyzer/                     # deleted
backend/src/test/
├── java/.../submission/analysis/
│   ├── SimulatedRecipeAnswers.java               # new: the rules (contracts/simulated-provider.md)
│   ├── SimulatedProviderSettings.java            # new: test-only EnvironmentPostProcessor
│   ├── StubOpenAiServer.java                     # default answer from SimulatedRecipeAnswers
│   └── Fake*Test.java                            # deleted
├── java/.../submission/NotConfiguredIT.java      # new
└── resources/ application-test.yaml, META-INF/spring.factories
frontend/
├── src/features/submissions/ RecipeEntryForm.tsx, InReviewPage.tsx, submissionsApi.ts
├── src/features/admin/AdminDashboardPage.tsx (+ adminApi types)
├── e2e/simulated-provider/server.ts, rules.ts, rules.test.ts   # new, test-only
├── e2e/global-setup.ts                                         # new
├── e2e/*.spec.ts, helpers.ts                                   # #fake: → #sim:
├── playwright.config.ts, package.json (script e2e:provider)
scripts/start-local.ps1, stop-local.ps1          # -Simulated
docs/adr/0019-remove-fake-analyzer.md (new), 0005, 0018 notes, README index
docs/product/requirements.md, .specify/memory/constitution.md, CLAUDE.md, README.md, .env.example
specs/001-project-foundation/contracts/configuration.md
```

**Structure Decision**: the existing web-application layout. The Java simulator stays in backend
test sources beside the other stubs. The Node simulator sits in `frontend/e2e`, because only the
Playwright run uses it, and it is not part of either application.

## Complexity Tracking

No violations.
