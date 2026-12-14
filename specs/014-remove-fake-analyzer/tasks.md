---
description: "Task list for feature 014: remove the fake analyzer"
---

# Tasks: Remove the Fake Analyzer

**Input**: Design documents from `specs/014-remove-fake-analyzer/`: [plan.md](plan.md), [spec.md](spec.md),
[research.md](research.md), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: mandatory (Constitution III). Write each test before or with its implementation. It must
fail without the implementation.

**Rules for every task**:
- No live provider calls in any test. The `test` profile always points at the simulated provider or
  at none.
- No key in any message or log line.
- Never edit an applied migration.
- Do not edit old feature specs (003, 010, 012, 013).
- Run `.\mvnw spotless:apply` before backend commits, and `npm run format` before frontend commits.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on unfinished tasks)
- **[Story]**: US1–US4 from spec.md

---

## Phase 1: Setup

- [X] T001 **Plan-time check (go/no-go).** Confirm the three items of plan.md "Plan-time check"
  with a throwaway test or script, and record the results under a "T001 results" heading in
  `specs/014-remove-fake-analyzer/research.md`. The test must not be committed and must call no live
  service. The items:
  1. With `spring.ai.model.chat=none`, there is no `ChatModel` bean and no key is required.
  2. A test-only `EnvironmentPostProcessor` in `backend/src/test/resources/META-INF/spring.factories`
     is applied, and its values win over `application-test.yaml`.
  3. `node e2e/simulated-provider/server.ts` runs under Node 26 with no flags.

  Also list which fake failure modes give a different `FailureCategory` through the live mapping
  (research R7). **If item 1 or 2 fails, stop and report to the owner before any other task.**
- [X] T002 [P] Amend `.specify/memory/constitution.md` to 3.0.0, as listed in spec "Requirements
  document changes":
  - Principle V, last bullet;
  - the technology table row "AI";
  - a Sync Impact Report;
  - the version line, Last Amended 2026-12-14.
- [X] T003 [P] Apply the approved requirements changes to `docs/product/requirements.md`:
  - amend FR-AI-19, FR-AI-20, FR-ADM-03 and NFR-DEV-01;
  - add FR-AI-27 after FR-AI-26;
  - update the document status line (amended 2026-12-14, feature 014).
- [X] T004 [P] Add a feature-014 note to `docs/adr/0005-recipe-analyzer-abstraction.md` (the
  contract stays, the fake is removed, see ADR-0019). Add one to
  `docs/adr/0018-provider-agnostic-ai-analysis.md` (no fake default; not configured is the
  default). Add one to `docs/adr/0004-local-development-environment.md` where it mentions the fake.

---

## Phase 2: Foundational (blocks every story)

**Purpose**: the "not configured" setting and the JVM-wide simulated provider. Every integration
test moves from the fake to the simulator. After this phase the fake still exists but no test uses
it.

### Tests for Phase 2

- [X] T005 [P] Write `SimulatedRecipeAnswersTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/SimulatedRecipeAnswersTest.java`.
  - Cover the four shared examples and every directive mode of
    [contracts/simulated-provider.md](contracts/simulated-provider.md).
  - Check that each valid answer passes `DraftValidator.validate`.
- [X] T006 [P] Update `AnalyzerDefaultsTest` and `AiPropertiesTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/`:
  - An empty, unset, `none`, `fake` or `FAKE` value maps the selector to `none` and adds no
    provider defaults.
  - `AiProperties` with `none` is valid with no model or key, and `configured()` is false.
  - Replace `theFakeAddsNothing` and `theFakeNeedsNothing` (research R1, R11).

### Implementation for Phase 2

- [X] T007 Implement `SimulatedRecipeAnswers` (the rules of contracts/simulated-provider.md: parse
  the tagged texts, the directives, the once-memory by request body, and the valid recipe) in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/SimulatedRecipeAnswers.java`.
  Make `StubOpenAiServer` answer through it when its queue is empty, and keep the queue behaviour
  and `reset()` (which also clears the once-memory) in `StubOpenAiServer.java`.
- [X] T008 In `AnalyzerDefaults.java`, map empty, unset, `none` and `fake` (any case) to
  `spring.ai.model.chat=none`. Leave the provider defaults out for `none`.
  - Record whether `fake` was given in a system-neutral way, for example the property
    `cooknote.ai.removed-fake=true`, so that diagnostics can warn (research R1, R6).
  - In `AiProperties.java`, replace `live()` with `configured()`, treat `none` as not configured,
    and change the `COOKNOTE_ANALYZER` error text to "must be empty or a provider ID such as openai
    or anthropic".
  - In `ChatModelAnalyzerConfiguration.LiveProvider`, match only when configured.
  - Change `application.yaml` to `chat: ${COOKNOTE_ANALYZER:}`, with the comment updated
    (contracts/configuration.md).
  - Do not remove the fake yet: until T030 it stays registered for the value `fake-legacy-unused`
    only, so it is never chosen. Change its `@ConditionalOnProperty` to that value.
- [X] T009 Make `AnalysisWorker.java` take `ObjectProvider<RecipeAnalyzer>`.
  - `claim(n)` returns an empty list without opening a transaction when no analyzer is available
    (research R2).
  - Remove `AnalyzerInfo.free()` and its use; the cost always uses the configured prices.
  - Update the callers that build the worker by hand in `BudgetIT`.
- [X] T010 Create the test-only `SimulatedProviderSettings` `EnvironmentPostProcessor` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/SimulatedProviderSettings.java`,
  ordered before `AnalyzerDefaults`. When `cooknote.test.simulated-provider` is `true`, it:
  - starts one JVM-wide `StubOpenAiServer` lazily, closed by a shutdown hook;
  - adds first in precedence: `spring.ai.model.chat=openai`, `COOKNOTE_AI_BASE_URL` (the stub),
    `COOKNOTE_AI_MODEL=simulated`, `COOKNOTE_AI_API_KEY=StubOpenAiServer.KEY`,
    `COOKNOTE_AI_LOCAL=true`.

  Register it in `backend/src/test/resources/META-INF/spring.factories` (research R7). In
  `backend/src/test/resources/application-test.yaml`:
  - set `cooknote.test.simulated-provider: true`;
  - remove `spring.ai.model.chat: fake` and `fake-failure-simulation`;
  - keep the comment about never using a live analyzer.
- [X] T011 Set `cooknote.test.simulated-provider=false` beside their own selector in the tests that
  bring their own stub: `AnalyzerSelectionIT`, `LiveAnalysisFlowIT`, `AnalysisUsageIT`,
  `AddedProviderIT`, `EvaluationContextTest`. Run them.
- [X] T012 Add `SubmissionTestSupport.unique(String text)` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/SubmissionTestSupport.java`. It appends a
  line with a random marker so that `-once` directives fail once per test (research R7). Update the
  `RECIPE` javadoc (no longer "the fake analyzer").
- [X] T013 Replace `#fake:` with `#sim:` and wrap every `-once` text in `unique(…)`. Update the
  expected failure categories that T001 recorded. Files under
  `backend/src/test/java/com/nikhilamin/cooknote/`:
  - `account/AccountDeletionIT.java`
  - `admin/AdminSubmissionApiIT.java`, `admin/AdminTestSupport.java`
  - `shared/security/SensitiveLoggingIT.java`
  - `submission/AnalysisWorkerIT.java`, `submission/DailyLimitIT.java`, `submission/RetryIT.java`,
    `submission/SubmissionDeleteIT.java`, `submission/SubmissionEditIT.java`,
    `submission/SubmissionOwnershipIT.java`

  In `AnalysisWorkerIT`:
  - replace the `FakeRecipeAnalyzer` field with the provider-backed analyzer;
  - turn `aFakeAttemptRecordsAFreeUsageRow` into a check that an attempt records provider `openai`,
    model `simulated` and the configured prices.

  In `BudgetIT`, turn `aBudgetOfZeroStopsTheFakeToo` into "a budget of zero stops analysis".
- [X] T014 Run `.\mvnw verify` from `backend/`. Every test passes with the fake unused. Fix what
  fails before going on.

**Checkpoint**: tests run against the simulated provider; the app starts with no AI settings.

---

## Phase 3: User Story 1 - Entries wait while AI is not set up (Priority: P1) 🎯 MVP

**Goal**: with no analyzer configured, entries wait; nothing is claimed, failed or counted; retries
are refused; configuring a provider and restarting analyses them.

**Independent Test**: `NotConfiguredIT` plus quickstart §2 steps 1–4 and 7.

### Tests for User Story 1

- [X] T015 [P] [US1] Write `NotConfiguredIT` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/NotConfiguredIT.java`, with
  `cooknote.test.simulated-provider=false` and `spring.ai.model.chat=none`. Check:
  - the context starts with no `RecipeAnalyzer` and no `ChatModel`;
  - a new entry stays `PENDING_ANALYSIS` after `worker.runOnce()`, with zero attempt and usage rows,
    and does not count toward the daily limit;
  - edit and delete of a waiting entry work;
  - an owner retry of a `FAILED` row (inserted directly) answers 503 `ANALYSIS_NOT_CONFIGURED` with
    no `Retry-After`, and the row and `retry_count` are unchanged;
  - an admin retry answers the same 503, with the `RETRY_REQUESTED` audit entry written;
  - the `FAILED` response has `retry.allowed=false` and `blockedBy=NOT_CONFIGURED`;
  - an expired `PROCESSING` row whose recovery count is already at `maxRecoveries` returns to
    `PENDING_ANALYSIS`, never `FAILED`.

  Data model: [data-model.md](data-model.md) "Submission states", the not-configured table.
- [X] T016 [P] [US1] Add `NOT_CONFIGURED` precedence cases to the `RetryPolicy` unit test
  (`backend/src/test/java/com/nikhilamin/cooknote/submission/RetryPolicyTest.java`, or create it).
- [X] T017 [P] [US1] Add a test to `AnalysisRecoveryIT` that an analyzer configured after a restart
  analyses the waiting entries: start a context with `none`, submit, close it, then start one with
  the simulator, run the worker, and expect `SAVED`.

### Implementation for User Story 1

- [X] T018 [US1] In `RetryPolicy.java`, add `BlockedBy.NOT_CONFIGURED`, checked first, with
  `availableInSeconds` null (contracts/submissions-api.md).
  - In `SubmissionErrors.java`, add `AnalysisNotConfiguredException`: 503,
    `ANALYSIS_NOT_CONFIGURED`, the contract's detail, no `Retry-After`.
  - In `SubmissionService.java`, add `requireConfigured(actorId, id)`, which records
    `RETRY_REFUSED`. Call it before `requireBudget` in the owner retry and in `adminRetry` (after
    the throttle and the audit entry, as for `ANALYSIS_PAUSED`).
  - Pass "not configured" into `RetryPolicy.state` in `toResponse`.
- [X] T019 [US1] In `AnalysisRecovery.java`, use an unlimited recovery count when not configured
  (research R3). Keep closing the in-flight attempt and its usage row as today.
- [X] T020 [US1] In `StartupDiagnostics.java`, write the research R6 lines:
  - not set up, or the configured provider;
  - a warning for `COOKNOTE_ANALYZER=fake`;
  - a warning for `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION` if present in the environment.

  Update `StartupDiagnosticsTest` to match. No secrets in any line.
- [X] T021 [US1] Make `EvaluationContext` refuse when not configured, with "nothing to evaluate"
  (research R10). Update `EvaluationContextTest` (`refusesTheFake` becomes `refusesNotConfigured`).
- [X] T022 [US1] Replace `AnalyzerSelectionIT.theFakeIsUsedByDefaultAndNoProviderClientExists` with
  `nothingIsConfiguredByDefault`: no selector given, so there is no `RecipeAnalyzer` or
  `ChatModel`, and the log shows "Analysis: not set up". Add `fakeIsTreatedAsNotConfigured`: with
  `fake` the app starts and the log warns. Run `.\mvnw verify`.

**Checkpoint**: US1 complete; the backend behaves as the spec says with no AI configured.

---

## Phase 4: User Story 2 - People are told analysis is not set up (Priority: P1)

**Goal**: notices on Add Recipe and unfinished entries, the `NOT_CONFIGURED` retry message, and the
dashboard line.

**Independent Test**: Vitest for the components plus quickstart §2 steps 3–5.

### Tests for User Story 2

- [X] T023 [P] [US2] Extend `SubmissionSettingsIT` to check `aiConfigured` (false with `none`, true
  with the simulator). Extend `AdminDashboardIT` to check `ai.configured`.
- [X] T024 [P] [US2] Frontend tests:
  - `frontend/src/features/submissions/RecipeEntryForm.test.tsx`: the not-set-up notice when
    `aiConfigured` is false; only one notice; the hosted and local notices are unchanged.
  - `InReviewPage.test.tsx`: the `NOT_CONFIGURED` message, the Retry button hidden, and an
    `ANALYSIS_NOT_CONFIGURED` answer to Retry shows the message and reloads.
  - `submissionsApi.test.ts`
  - `frontend/src/features/admin/AdminDashboardPage.test.tsx`: the not-set-up line.

  Update `testData.ts` with `aiConfigured: true` defaults.

### Implementation for User Story 2

- [X] T025 [US2] Add `aiConfigured` to `SubmissionSettingsResponse.java` and
  `SubmissionController.settings()`, and update the OpenAPI description. Add `configured` to
  `AdminDashboard.Ai`, filled by `AdminDashboardService`/`AdminQueryRepository` from
  `AiProperties.configured()` (contracts/admin-api.md).
- [X] T026 [US2] In `frontend/src/features/submissions/submissionsApi.ts`, add `aiConfigured`,
  `blockedBy: 'NOT_CONFIGURED'` and the `ANALYSIS_NOT_CONFIGURED` problem code. In
  `RecipeEntryForm.tsx`, add `NOT_SET_UP_NOTICE` and show exactly one notice
  (contracts/ui-screens.md). In `InReviewPage.tsx`, add the `NOT_CONFIGURED` message and hide
  Retry, as for `BUDGET`.
- [X] T027 [US2] In `frontend/src/features/admin/adminApi.ts`, add `ai.configured`. In
  `AdminDashboardPage.tsx`, add the not-set-up line. On the admin submission details page, show the
  `ANALYSIS_NOT_CONFIGURED` detail in the existing error area. Use tokens only (ADR-0016).
- [X] T028 [US2] Run `npm run lint`, `npm run format:check`, `npm test` and `npm run build` from
  `frontend/`, and `.\mvnw verify` from `backend/`.

**Checkpoint**: US2 complete.

---

## Phase 5: User Story 3 - The fake analyzer is gone (Priority: P1)

**Goal**: no fake code, resources or settings in the application (FR-001, SC-003).

**Independent Test**: the quickstart §1 leftover check, plus `.\mvnw verify`.

- [X] T029 [US3] Delete these from `backend/src/main/`:
  - `java/com/nikhilamin/cooknote/submission/analysis/FakeRecipeAnalyzer.java`,
    `FakeFailureSimulation.java`, `WordLists.java`;
  - `resources/submission/fake-analyzer/`.

  Delete `FakeRecipeAnalyzerTest.java` and `FakeFailureSimulationTest.java`.
- [X] T030 [US3] Remove `fakeFailureSimulation` from `SubmissionProperties.java` and
  `SubmissionPropertiesTest`, and the `fake-failure-simulation` line from `application.yaml`.
  - Remove every remaining `FakeRecipeAnalyzer.ID` use, including `AiProperties` and
    `AnalyzerInfo`.
  - Fix the javadoc of `RecipeAnalyzer.java`, `AnalyzerInfo.java` and `AiProperties.java`.
  - Keep `AdminQueryRepository`'s `provider <> 'fake'`, with a comment explaining that it is for
    old rows (research R11).
  - Check that `AiLimitsTest` and `AdminDashboardIT` still use `fake` only as old usage data.
- [X] T031 [US3] Run `git grep -n -i "fake" -- backend/src/main frontend/src`. Only the allowed
  matches of research R11 may remain. Run `.\mvnw verify`.

**Checkpoint**: US3 complete; the fake is gone.

---

## Phase 6: User Story 4 - End-to-end tests run against a simulated provider (Priority: P1)

**Goal**: the Node simulator, the `-Simulated` start, the guard, and every e2e spec passing.

**Independent Test**: quickstart §3.

- [X] T032 [P] [US4] Write `frontend/e2e/simulated-provider/rules.ts`, the same rules as
  contracts/simulated-provider.md. Write `rules.test.ts` with the four shared examples and every
  mode, run by Vitest: add `e2e/simulated-provider/**/*.test.ts` to the Vitest include if needed.
- [X] T033 [US4] Write `frontend/e2e/simulated-provider/server.ts`:
  - a `node:http` server on `127.0.0.1:${COOKNOTE_E2E_PROVIDER_PORT ?? 8091}`;
  - `POST /v1/chat/completions` answered by `rules.ts`, and 404 for anything else;
  - the `timeout` mode delayed by `COOKNOTE_E2E_PROVIDER_TIMEOUT_MS` (default 60000);
  - one log line per request, with mode and status only, never the text.

  Add the script `"e2e:provider": "node e2e/simulated-provider/server.ts"` to
  `frontend/package.json`. Make sure ESLint and tsconfig cover the folder.
- [X] T034 [US4] Add the `-Simulated` switch to `scripts/start-local.ps1`:
  - a third window running `npm run e2e:provider`;
  - its PID added to `data\local-run.pids`;
  - the backend window started with the contracts/configuration.md variables set in that window
    only.

  Update the help text. Make `scripts/stop-local.ps1` stop every PID listed, including the third.
- [X] T035 [US4] Write `frontend/e2e/global-setup.ts` (research R9): fetch the CSRF cookie, register
  a throwaway account through the API, and read `/api/v1/submissions/settings`. Unless `aiProvider`
  is `CookNote simulator`, throw "The running app is not using the simulated provider. Start it
  with scripts\start-local.ps1 -Simulated". Register it as `globalSetup` in
  `frontend/playwright.config.ts`, and update the config comment.
- [X] T036 [US4] In `frontend/e2e/helpers.ts`, add `uniqueOnce(mode)`, which returns
  `#sim:<mode>-once` plus a random marker line. Replace `#fake:` in:
  - `frontend/e2e/accessibility.spec.ts`
  - `account-deletion-journey.spec.ts`
  - `admin-retry.spec.ts`
  - `ai-failure-retry.spec.ts`
  - `keyboard.spec.ts`

  Update their comments (no `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION`). Adjust the
  `ai-recipe-journey.spec.ts` assertions only if T001 or a run shows a difference from research R8.
- [X] T037 [US4] Start the app with `scripts\start-local.ps1 -Simulated` and run
  `npm run test:e2e`; every spec must pass. Then start without `-Simulated` and check that the run
  stops with the guard message (quickstart §3). Report the results verbatim.

**Checkpoint**: US4 complete.

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T038 [P] Update `.env.example`:
  - `COOKNOTE_ANALYZER=` (empty) with the comment from contracts/configuration.md;
  - remove `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION`;
  - change the section heading's "All optional with the fake analyzer." to "Leave empty until you
    choose a provider.".

  Update `specs/001-project-foundation/contracts/configuration.md` to match.
- [X] T039 [P] Update `README.md`: no fake; how to configure a provider; the not-set-up behaviour;
  the e2e run with `-Simulated`.
- [X] T040 [P] Update `CLAUDE.md`:
  - the feature 003 note (no `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION`);
  - the feature 013 note (default not configured, not `fake`);
  - the Rules line "use the `FakeRecipeAnalyzer`" becomes "use a simulated provider";
  - a feature 014 note;
  - the commands table row for e2e (`start-local.ps1 -Simulated`);
  - Open items: ADR-0019 Proposed.
- [X] T041 Run the whole quickstart (§1–§3; §2 step 7 and §4 are for the owner only, never by an
  assistant). Run `.\mvnw verify`, then `npm run lint`, `npm run format:check`, `npm test`,
  `npm run build` and `npm run test:e2e`. Report the results verbatim and mark the spec status
  "Implemented".

---

## Dependencies & Execution Order

- **Setup (T001–T004)**: T001 first (go/no-go). T002–T004 can run in parallel at any time before
  the PR.
- **Foundational (T005–T014)**: blocks everything. T005 and T006 come before T007 and T008. T007
  comes before T010. T008 and T009 come before T010–T013. T014 is last.
- **US1 (T015–T022)**: after Phase 2.
- **US2 (T023–T028)**: after T018, because it shares `submissionsApi` types for `NOT_CONFIGURED`.
  The backend part (T025) is otherwise independent of US1.
- **US3 (T029–T031)**: after Phase 2. It can run in parallel with US1 and US2, but is easiest after
  them, because T030 touches `AiProperties` again.
- **US4 (T032–T037)**: T032 and T033 can start after Phase 1. T035 needs T025 (`aiProvider` is
  reported), and T037 needs US1–US3 done.
- **Polish (T038–T041)**: last; T038–T040 can run in parallel.

### Parallel opportunities

- T002, T003 and T004 (different documents).
- T005 and T006 (different test classes).
- T015, T016 and T017 (different test classes).
- T023 and T024 (backend and frontend tests).
- T032 alongside any backend phase.
- T038, T039 and T040.

## Implementation Strategy

1. **MVP = Phases 1–3**: tests on the simulated provider, and the app waits with no AI configured.
   This already meets the owner's main request, except removing the code.
2. Phase 4 adds the notices, Phase 5 deletes the fake, and Phase 6 restores the e2e run.
3. Stop after each checkpoint, run the suites and report. Commit only when the owner asks.
