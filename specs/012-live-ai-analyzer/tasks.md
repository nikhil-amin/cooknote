---

description: "Task list for feature 012 — Live Recipe Analysis with Claude Haiku 5.5"
---

# Tasks: Live Recipe Analysis with Claude Haiku 5.5

**Input**: Design documents from `specs/012-live-ai-analyzer/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/analyzer-contract.md](contracts/analyzer-contract.md),
[contracts/submissions-api.md](contracts/submissions-api.md), [contracts/admin-api.md](contracts/admin-api.md),
[contracts/configuration.md](contracts/configuration.md), [contracts/ui-screens.md](contracts/ui-screens.md),
[quickstart.md](quickstart.md), constitution 2.0.1, ADR-0017

**Tests**: Mandatory (Constitution III).
- Each phase starts with its tests, and they must fail before that phase's implementation is done.
- Backend integration tests use Testcontainers (`test` profile), the poller disabled, and
  `AnalysisWorker.runOnce()`. Never use `@DirtiesContext`; tests that need another configuration
  start a separate `SpringApplication` (as `AnalysisPollerIT` does). All ITs share one database, so
  tests never assume empty tables. Time-dependent checks use the injectable `Clock`.
- **No test calls the live API** (FR-019). Live-analyzer tests use `StubAnthropicServer` (T019).
  The only live run is `LiveAccuracyEvaluation` (US6), tagged `live-ai`, which the owner starts.

**Organization** (spec.md user stories):
- **US1**: recipes are analysed by a real AI model (P1)
- **US2**: provider problems never lose a recipe (P1)
- **US3**: users know where their text goes (P1)
- **US4**: spending stays within limits (P2)
- **US5**: the owner can see what analysis costs (P2)
- **US6**: the owner checks accuracy before going live (P3)

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (a different file, and no dependency on an unfinished task).
- **[Story]**: The user story the task belongs to.
- Paths are from the repository root. Two abbreviations are used:
  - `…/cooknote/` means `backend/src/main/java/com/nikhilamin/cooknote/`;
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: A green baseline, the new dependency, test-group wiring and settings (research R1,
R13, R17; contracts/configuration.md).

- [X] T001 Run `.\mvnw verify` in `backend/`, and `npm run lint`, `npm test`, `npm run build` in `frontend/`, on branch `012-live-ai-analyzer`; record any failure verbatim before changing code
- [X] T002 In `backend/pom.xml`:
  - import `org.springframework.ai:spring-ai-bom:2.1.0` in `dependencyManagement`;
  - add `org.springframework.ai:spring-ai-anthropic` (no starter; research R1);
  - add `<excludedGroups>live-ai</excludedGroups>` to Surefire and Failsafe;
  - add a profile `ai-eval` that runs Surefire with `<groups>live-ai</groups>` and no excluded groups (R13).

  Then run `.\mvnw dependency:tree -Dincludes=com.anthropic,org.springframework.ai` and record the resolved `anthropic-java` version in research.md R1.
- [X] T003 [P] Add the settings to `backend/src/main/resources/application.yaml`:
  - `cooknote.ai.analyzer`, `api-key`, `model`, `max-output-tokens`, `input-price-per-mtok`, `output-price-per-mtok`, `monthly-budget-usd`, `daily-attempts-per-user` and `base-url`;
  - `cooknote.entry.max-characters`.

  Each maps to its environment variable and default as in contracts/configuration.md. `ANTHROPIC_API_KEY` feeds `cooknote.ai.api-key` with no default; `base-url` has no environment default (test-only). Add the same settings, except `COOKNOTE_AI_BASE_URL`, to `.env.example` with defaults and a placeholder key.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The schema, the widened analyzer contract, usage rows with cost, and the stub provider
that every story needs (data-model.md; research R6, R7, R9, R12).

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for Phase 2

- [X] T004 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java` for V13:
  - `analysis_usage` has the columns, nullability and checks of data-model.md `analysis_usage.*`, including `analysis_usage.counts_toward_daily_limit` versus `analysis_usage.trigger`, the non-negative `analysis_usage.input_tokens`, `analysis_usage.output_tokens` and `analysis_usage.estimated_cost_usd`, and the paired nullability of `analysis_usage.submission_id` / `analysis_usage.attempt_no`;
  - deleting a submission (cascading its attempts) clears `submission_id` and `attempt_no`, and deleting a user clears `analysis_usage.user_id`; both keep the row;
  - `submission.last_failure_category` and `analysis_attempt.failure_category` accept `REFUSED`, `BUDGET_REACHED` and `DAILY_LIMIT_REACHED` (data-model.md "Changed: failure categories");
  - both indexes exist.
- [X] T005 [P] Create `…/cooknote-test/submission/analysis/AiPropertiesTest.java`: every rule in contracts/configuration.md:
  - analyzer `fake`/`claude` only;
  - key required and not `change-me` with `claude`;
  - model not blank and at most 100 characters (data-model.md `analysis_usage.model`);
  - output tokens 256–16,000;
  - prices 0–999,999.9999 with at most 4 decimal places (data-model.md `analysis_usage.input_price_per_mtok`, `analysis_usage.output_price_per_mtok`);
  - budget ≥ 0;
  - daily attempts ≥ 1.

  Each message names the setting and never contains the key. Also create `…/cooknote-test/submission/EntryPropertiesTest.java`: entry characters 1,000–15,200, with a message naming `COOKNOTE_ENTRY_MAX_CHARACTERS`.
- [X] T006 [P] Update `…/cooknote-test/submission/analysis/FakeRecipeAnalyzerTest.java`: `info()` is `("fake","fake")`, and every result carries `Usage("fake","fake",0,0,false)` (contracts/analyzer-contract.md).
- [X] T007 [P] Create `…/cooknote-test/submission/usage/CostCalculatorTest.java`: cost = (in × inPrice + out × outPrice) / 1,000,000, half-up to 6 places; zero prices give 0; large token counts don't overflow (research R9, data-model.md `analysis_usage.estimated_cost_usd`).
- [X] T008 Extend `…/cooknote-test/submission/AnalysisWorkerIT.java`, using a `ScriptedRecipeAnalyzer` test helper in `…/cooknote-test/submission/analysis/ScriptedRecipeAnalyzer.java` (returns queued results and counts calls) and a second `AnalysisWorker` built in the test from the context's beans:
  - each claim inserts one usage row, with `counts_toward_daily_limit` true only for `SUBMISSION`/`OWNER_RETRY`, and the prices copied (data-model.md `analysis_usage.input_price_per_mtok`, `analysis_usage.output_price_per_mtok`);
  - the row is finished with the analyzer's tokens and the computed cost;
  - fake attempts record model `fake` and cost 0;
  - `REFUSED`, `MALFORMED_OUTPUT` and `UNEXPECTED_FORMAT` from an analyzer are kept (not turned into `PROVIDER_ERROR`);
  - a timeout writes the estimate of research R6 with `analysis_usage.usage_estimated = true`.
- [X] T009 [P] Extend `…/cooknote-test/submission/AnalysisRecoveryIT.java`: recovering a crashed attempt whose usage row is unfinished writes the R6 estimate. The recovered attempt gets its own row with `counts_toward_daily_limit = false`.

### Implementation for Phase 2

- [X] T010 Create `backend/src/main/resources/db/migration/V13__live_ai_analyzer.sql` exactly as data-model.md:
  - the `analysis_usage` table per data-model.md:
    - `analysis_usage.trigger` (`varchar(20)`, CHECK of the four triggers);
    - `analysis_usage.counts_toward_daily_limit` (CHECK equal to `trigger IN ('SUBMISSION','OWNER_RETRY')`);
    - `analysis_usage.input_tokens`, `analysis_usage.output_tokens` (`integer`, ≥ 0) and `analysis_usage.estimated_cost_usd` (`numeric(12,6)`, ≥ 0);
    - `analysis_usage.input_price_per_mtok`, `analysis_usage.output_price_per_mtok` (`numeric(10,4)`);
    - `analysis_usage.model` (`varchar(100)`), `analysis_usage.prompt_version` (`varchar(50)`), `analysis_usage.usage_estimated`, `analysis_usage.started_at` (not null), `analysis_usage.finished_at` (nullable);
    - `analysis_usage.user_id` FK to `user_account` `ON DELETE SET NULL`; `analysis_usage.submission_id` / `analysis_usage.attempt_no` composite FK to `analysis_attempt (submission_id, attempt_no)` `ON DELETE SET NULL`, `UNIQUE`, and CHECK that both are null or both set;
    - both indexes;
  - recreate `submission_failure_category_ck` and `analysis_attempt_category_ck` with the three new categories.

  Comment the file like V4/V12.
- [X] T011 [P] Add `REFUSED`, `BUDGET_REACHED` and `DAILY_LIMIT_REACHED` to `…/cooknote/submission/analysis/FailureCategory.java`, and `DAILY_LIMIT_REACHED` to `UserKind`, with the mapping in data-model.md (REFUSED → ANALYSIS_FAILED, BUDGET_REACHED → ANALYSER_UNAVAILABLE).
- [X] T012 [P] Create `…/cooknote/submission/analysis/AnalyzerInfo.java` and `Usage.java`. Add the nullable `usage` to both records in `AnalyzerResult.java`, and `info()` to `RecipeAnalyzer.java` (contracts/analyzer-contract.md). `toString()` never shows text. Update every existing construction site so it compiles.
- [X] T013 Update `…/cooknote/submission/analysis/FakeRecipeAnalyzer.java`:
  - registered only when `cooknote.ai.analyzer` is `fake` or missing (`@ConditionalOnProperty` with `matchIfMissing`);
  - `info()` returns `("fake","fake")`;
  - every result carries the zero `Usage`.
- [X] T014 [P] Create `…/cooknote/submission/analysis/AiProperties.java` (`cooknote.ai.*`) and `…/cooknote/submission/EntryProperties.java` (`cooknote.entry.max-characters`), validating as T005 (`AiPropertiesTest` and `EntryPropertiesTest`). Register both where `SubmissionProperties` is registered.
- [X] T015 [P] Create `…/cooknote/submission/usage/CostCalculator.java` (research R9).
- [X] T016 Create `…/cooknote/submission/usage/AnalysisUsageRepository.java` (JdbcClient, like `SubmissionRepository`) with these methods:
  - `insertAtClaim` (data-model.md `analysis_usage.*`);
  - `finish(submissionId, attemptNo, usage, cost, now)`;
  - `finishEstimated`;
  - `monthSpend(monthStart)`;
  - `monthLiveAttempts(monthStart)`;
  - `dailyCount(userId, since)`;
  - `oldestCounted(userId, since)`.

  These implement data-model.md "Derived values".
- [X] T017 Update `…/cooknote/submission/AnalysisWorker.java`:
  - in `claim`, insert the usage row after `insertInProgress`, using `analyzer.info()` and `AiProperties` prices;
  - finish it in `completeSaved`/`completeFailed` inside the same transaction, with the result's usage or zero;
  - on timeout and interruption, finish it with the R6 estimate (characters of the three texts ÷ 3, rounded up; output = `maxOutputTokens`);
  - widen the accepted analyzer categories (contracts/analyzer-contract.md "Categories an analyzer may return").
- [X] T018 Update `…/cooknote/submission/AnalysisRecovery.java`: when it marks an attempt `INTERRUPTED`, finish any unfinished usage row for it with the R6 estimate.
- [X] T019 [P] Create `…/cooknote-test/submission/analysis/StubAnthropicServer.java` (research R12), built on `com.sun.net.httpserver.HttpServer` on a random port. It:
  - records request bodies and the call count;
  - serves queued canned responses with `stop_reason` and `usage`: success with a given JSON body, `refusal`, `max_tokens`, HTTP 429/500/529/401, a delay, invalid JSON, and empty content;
  - offers a helper that starts a `SpringApplication` with `cooknote.ai.analyzer=claude`, a dummy key and `cooknote.ai.base-url` set to the stub.

**Checkpoint**: `.\mvnw verify` is green with the fake; usage rows are written for every attempt.

---

## Phase 3: User Story 1 — Recipes are analysed by a real AI model (Priority: P1) 🎯 MVP

**Goal**: With `COOKNOTE_ANALYZER=claude`, entries are analysed by Claude Haiku 5.5 through Spring AI
and saved as private recipes; the fake stays the default (FR-001 to FR-005, FR-018).

**Independent Test**: against the stub provider, an entry becomes a private recipe. The recorded
request has the right shape, and nothing beyond the three texts is sent.

### Tests for User Story 1

- [X] T020 [US1] **T-spike, the plan-time check (research R1)**. Create `…/cooknote-test/submission/analysis/ClaudeRecipeAnalyzerTest.java` against `StubAnthropicServer`. Assert that the recorded request:
  - has the model `claude-haiku-5-5`;
  - has the system prompt equal to `recipe-analysis-v1.txt`;
  - has a user message with the `<title>`/`<ingredients>`/`<method>` delimiters, `</` neutralised, and the tags left out for a legacy entry;
  - has an output format carrying `analyzer-output.schema.json`;
  - has effort `low` and `max_tokens` 4096;
  - has **no** `temperature`, `top_p`, `top_k`, `tools` or `stream`.

  Also assert that a successful reply returns `RawOutput` with the exact body and `Usage` from the reply, that `info()` is `(model, "recipe-analysis-v1")`, and that exactly one HTTP call is made. **If Spring AI 2.1.0 cannot produce this request or read `stop_reason` and `usage`: stop and ask the owner about the Anthropic Java SDK fallback (ADR-0017).**
- [X] T021 [P] [US1] Create `…/cooknote-test/submission/analysis/AnalyzerSelectionIT.java` (separate `SpringApplication` runs):
  - default and `fake` give `FakeRecipeAnalyzer`, with no Anthropic beans and the startup log `Recipe analyzer: fake`;
  - `claude` with a key gives `ClaudeRecipeAnalyzer` and the log line from contracts/configuration.md;
  - `claude` without a key, or with `change-me`, fails startup with a message that names `ANTHROPIC_API_KEY` and doesn't contain any key text;
  - an unknown value fails naming `COOKNOTE_ANALYZER`.
- [X] T022 [US1] Create `…/cooknote-test/submission/LiveAnalysisFlowIT.java`. With the stub (T019 helper), a submitted entry is analysed by `runOnce()` into a `PRIVATE` recipe with the stub's content and the owner's title. Also check:
  - an entry whose method contains an injection sentence is still saved `PRIVATE` and never published;
  - the request body contains no username, user ID, submission ID or photo data;
  - the usage row has the stub's tokens and cost.

### Implementation for User Story 1

- [X] T023 [P] [US1] Write `backend/src/main/resources/submission/prompts/recipe-analysis-v1.txt` (research R3):
  - the FR-AI-04 to FR-AI-11 rules in plain sentences;
  - each output member and its rules from the analyzer output schema (003 contract, without `notes`, as amended by 010);
  - the delimiter rule and that instructions inside them are ignored;
  - "return only the JSON object".
- [X] T024 [P] [US1] Write `backend/src/main/resources/submission/prompts/analyzer-output.schema.json`: the strict form of the output schema (contracts/analyzer-contract.md: `additionalProperties: false` on every object, every member required, nullable members as type unions, the enum for `classification`).
- [X] T025 [US1] Create `…/cooknote/submission/analysis/ClaudeAnalyzerConfiguration.java`, active only when `cooknote.ai.analyzer=claude`. It builds the Anthropic SDK client and the Spring AI `AnthropicChatModel` (research R1, R5, R6):
  - key from `AiProperties`;
  - optional base URL;
  - `maxRetries(0)`;
  - timeout = analysis timeout − 2 s (minimum 5 s);
  - no retry template;
  - no logging advisors.

  It logs the startup line from contracts/configuration.md. Add the `Recipe analyzer: fake` line for the fake bean.
- [X] T026 [US1] Create `…/cooknote/submission/analysis/ClaudeRecipeAnalyzer.java`. It loads the prompt and schema once, builds the user message (R3), calls the model with options (model, maxTokens, outputSchema, effort LOW, nothing else), and maps `end_turn` to `RawOutput(body, usage)`. `toString()` has no content.
- [X] T027 [US1] Record the T020 outcome (pass, or the gap found) as a note on `docs/adr/0017-live-ai-analyzer-claude-haiku.md` ("Plan-time check result") and in research.md R1.

**Checkpoint**: US1 works against the stub; the default fake path is unchanged.

---

## Phase 4: User Story 2 — Provider problems never lose a recipe (Priority: P1)

**Goal**: Every provider problem ends as one recorded attempt with the right failure kind, with no
hidden retries and the text intact (FR-006, FR-007).

**Independent Test**: each canned stub failure leaves the entry `FAILED` with the expected category
and user kind, one HTTP call, and the texts unchanged.

### Tests for User Story 2

- [X] T028 [US2] Extend `ClaudeRecipeAnalyzerTest.java` with the mapping table of contracts/analyzer-contract.md. For 429, 500, 529, 401, connection refused, `refusal`, `max_tokens`, an unknown stop reason and empty content, assert:
  - the category;
  - a detail with status and class names only, never reply text;
  - usage present when the stub sent it;
  - exactly one HTTP call (no SDK retry).
- [X] T029 [US2] Extend `LiveAnalysisFlowIT.java`:
  - a stub delay longer than a short test timeout gives `TIMEOUT` with an estimated usage row and one call;
  - 429 gives `failure.kind` `ANALYSER_UNAVAILABLE`, and `refusal` gives `ANALYSIS_FAILED`;
  - the texts and `version` are unchanged after each failure;
  - after the cooldown, an owner retry against a success reply saves the recipe.

### Implementation for User Story 2

- [X] T030 [US2] Add the error and stop-reason mapping to `ClaudeRecipeAnalyzer.java`. Walk the cause chain for SDK exception types and status codes (research R4, R5). Log HTTP 400/401/403/404/413 at ERROR with status and error type only.

**Checkpoint**: US1 and US2 pass together.

---

## Phase 5: User Story 3 — Users know where their text goes (Priority: P1)

**Goal**: The entry form shows the Anthropic notice only when the live analyzer is on (FR-008).

**Independent Test**: the settings endpoint reports the provider; the form shows the notice exactly
then.

### Tests for User Story 3

- [X] T031 [P] [US3] Create `…/cooknote-test/submission/SubmissionSettingsIT.java`:
  - `GET /api/v1/submissions/settings` returns `maxEntryCharacters` 12000 and `aiProvider` null under the fake;
  - anonymous gets 401 and an administrator 403 (`USER` only);
  - the route doesn't clash with `/{id}`.

  Add a case to `AnalyzerSelectionIT.java` that under `claude` returns `aiProvider` `ANTHROPIC` (contracts/submissions-api.md).
- [X] T032 [P] [US3] Extend `frontend/src/features/submissions/RecipeEntryForm.test.tsx`:
  - with `aiProvider: "ANTHROPIC"` the notice text of contracts/ui-screens.md is rendered before the submit button, as a paragraph;
  - with `null` it is absent;
  - also on the In review form (`InReviewPage.test.tsx`).

### Implementation for User Story 3

- [X] T033 [US3] Add `GET /api/v1/submissions/settings` to `…/cooknote/submission/SubmissionController.java`, with a `SubmissionSettingsResponse` DTO in `…/cooknote/submission/dto/`. Check `…/cooknote/shared/security/SecurityConfig.java` requires role `USER` for it.
- [X] T034 [US3] Add `getSubmissionSettings()` and its types to `frontend/src/features/submissions/submissionsApi.ts`. Load the settings once in `RecipeEntryForm.tsx` (or the pages that host it) and render the notice with `InfoStrip` above the submit action (contracts/ui-screens.md).
- [X] T034a [US3] Extend `frontend/e2e/accessibility.spec.ts`: before opening `/recipes/new` and an unfinished `/in-review/:id`, mock `GET /api/v1/submissions/settings` with `page.route` so it returns `{ "maxEntryCharacters": 12000, "aiProvider": "ANTHROPIC" }`. Assert the notice is visible, then run the existing axe scan at 320, 390 and 1280 px (SC-007). No live call is made.

**Checkpoint**: the P1 stories are complete. This is a shippable MVP with the live analyzer off by default.

---

## Phase 6: User Story 4 — Spending stays within limits (Priority: P2)

**Goal**: Total character limit, per-user daily limit and monthly budget, with the clarified
behaviour (FR-009 to FR-015, FR-013a; research R8, R10, R18).

**Independent Test**: with low limits and a scripted analyzer or the fake, each limit blocks as
specified, gives back retries, and refuses Retry with the right code.

### Tests for User Story 4

- [X] T035 [P] [US4] Extend `…/cooknote-test/submission/EntryRulesTest.java`:
  - the total of title + ingredients + method in code points (emoji count as 1) against a given limit;
  - error field `entry`, code `TOO_LONG`, message "Use at most 12,000 characters in total (now 12,345).";
  - reported together with per-field errors.
- [X] T036 [US4] Extend `…/cooknote-test/submission/SubmissionApiIT.java` and `SubmissionEditIT.java`:
  - 400 `VALIDATION_FAILED` with the `entry` error on create and on edit above the limit;
  - an entry stored above the limit (inserted directly) can still be retried unchanged.
- [X] T037 [US4] Create `…/cooknote-test/submission/DailyLimitIT.java` (limit set low through a separate `SpringApplication`, or a test-scoped `AiLimits` with an explicit limit, as the code allows; a fixed `Clock`):
  - at the limit, a new entry is stored and `runOnce()` makes it `FAILED`/`DAILY_LIMIT_REACHED` with an attempt row, **no** analyzer call and **no** usage row;
  - a blocked `OWNER_RETRY` or edit gives its retry back (`retriesUsed` unchanged);
  - admin retries and recoveries don't count;
  - deleting recipes and entries doesn't lower the count;
  - `POST /retry` at the limit answers 429 `DAILY_ANALYSIS_LIMIT_REACHED` with `availableAt`, `retryAfterSeconds` and `Retry-After`, and changes nothing;
  - `SubmissionResponse.retry` has `blockedBy` `DAILY_LIMIT` and `availableInSeconds` to the oldest counted attempt + 24 h;
  - after the window passes, retry is accepted at once: a blocked attempt never restarts the cooldown, whether it was a new entry (`last_failed_at` was null), an edit or an `OWNER_RETRY`.
- [X] T038 [US4] Create `…/cooknote-test/submission/BudgetIT.java` (scripted analyzer with costed usage; tiny budget; fixed `Clock`):
  - once month spend ≥ budget, a claim fails `BUDGET_REACHED` with no analyzer call and no usage row, and gives the retry back;
  - owner retry answers 503 `ANALYSIS_PAUSED` with `resumesAt` (00:00 UTC on the 1st of next month) and `Retry-After`;
  - admin retry answers 503 and still writes the `RETRY_REQUESTED` audit entry;
  - `blockedBy` is `BUDGET`;
  - moving the `Clock` into the next month resumes analysis, and the owner can retry at once (no cooldown from the blocked attempt);
  - budget `0` blocks the fake too;
  - in-flight attempts already claimed still finish.
- [X] T039 [P] [US4] Extend `…/cooknote-test/submission/RetryPolicyTest.java`: `blockedBy` precedence BUDGET > DAILY_LIMIT > COOLDOWN > RETRY_LIMIT, and `availableInSeconds` per reason (research R18).
- [X] T039a [P] [US4] Create `…/cooknote-test/submission/usage/AiLimitsTest.java` (Mockito repository, fixed `Clock`):
  - month start is 00:00 UTC on the 1st, including just before and after midnight UTC on the 1st;
  - `resumesAt` in December is 1 January of the next year;
  - budget reached at spend = budget, not at spend just below it; budget `0` is always reached;
  - `dailyState` at limit − 1 and at the limit; `availableAt` = oldest counted + 24 h.
- [X] T040 [P] [US4] Frontend tests:
  - `RecipeEntryForm.test.tsx`: the "n of 12,000 characters" count over all three fields in code points, the error style over the limit, the server `entry` error in the summary linked to Method, and the typed text kept;
  - `InReviewPage.test.tsx` and `RetryCountdown.test.tsx`: the `DAILY_LIMIT` message with a local clock time, the `BUDGET` message with the month, Retry disabled, an `ANALYSIS_FAILED` entry with `blockedBy` `BUDGET` showing the budget message with Retry disabled (messages chosen by `blockedBy` first, contracts/ui-screens.md), and the page reloading after a 429 `DAILY_ANALYSIS_LIMIT_REACHED` or 503 `ANALYSIS_PAUSED`;
  - `submissionsApi.test.ts`: the new error codes are parsed.

### Implementation for User Story 4

- [X] T041 [US4] Add the total check to `…/cooknote/submission/EntryRules.java`. Pass the limit from `EntryProperties` in `SubmissionService.submit`/`update` and in the controller's pre-photo check (research R10).
- [X] T042 [US4] Create `…/cooknote/submission/usage/AiLimits.java`, which uses `AnalysisUsageRepository`, `AiProperties` and the `Clock`:
  - `budgetState()`: reached, `resumesAt`;
  - `dailyState(userId)`: count, reached, `availableAt`;
  - the month start is the UTC calendar month.

  T039a must pass.
- [X] T043 [US4] Add the claim gate to `AnalysisWorker.claim` (research R8). For each claimed row, in order: budget, then the daily limit for `SUBMISSION`/`OWNER_RETRY`. A blocked row gets its attempt row, no usage row, and is returned marked blocked; `processClaimed` completes it `FAILED` with `BUDGET_REACHED` or `DAILY_LIMIT_REACHED` without calling the analyzer. Add `SubmissionRepository.completeBlocked`, which also gives back one retry when the trigger is `OWNER_RETRY` (never below 0). It does not start the owner's cooldown: `last_failed_at = COALESCE(last_failed_at, :now - cooldown)`. That keeps an earlier failure's time, and for an entry that never failed it marks the cooldown as already over. The column must still be set because a `FAILED` row requires it (V4 check). The same rule already applies to failures of admin-started attempts (009 FR-016). Log the events `ANALYSIS_BLOCKED_BUDGET` and `ANALYSIS_BLOCKED_DAILY_LIMIT` in `SubmissionEventLog`.
- [X] T044 [P] [US4] Add `AnalysisPausedException` (503, `resumesAt`, `Retry-After`) and `DailyAnalysisLimitReachedException` (429, `availableAt`, `retryAfterSeconds`, `Retry-After`) to `…/cooknote/submission/SubmissionErrors.java`, with the details of contracts/submissions-api.md.
- [X] T045 [US4] Update `…/cooknote/submission/SubmissionService.java` and `RetryPolicy.java`:
  - `retry` checks the budget and then the daily limit before the conditional update, logs `RETRY_REFUSED`, and throws T044's exceptions;
  - `adminRetry` checks the budget after the existing throttle (in `…/cooknote/admin/AdminSubmissionService.java` if the throttle lives there), keeping the audit entry;
  - `toResponse` fills `retry.blockedBy` and `availableInSeconds` per research R18. The budget state and the caller's daily state are read once per request and passed to `toResponse`, never per item, so list responses (`GET /submissions`, the My Recipes In review group) add two queries in total. It also maps `DAILY_LIMIT_REACHED` to `failure.kind` `DAILY_LIMIT_REACHED`.

  Add `blockedBy` to the `SubmissionResponse.Retry` DTO.
- [X] T046 [US4] Frontend: in `submissionsApi.ts`, add the `DAILY_LIMIT_REACHED` kind, `blockedBy` and the two error codes. Add the live character count to `RecipeEntryForm.tsx`, and the messages and disabled states to `InReviewPage.tsx`/`RetryCountdown.tsx`, per contracts/ui-screens.md. Use existing tokens only.

**Checkpoint**: limits hold with the fake and with the stub; all earlier tests are still green.

---

## Phase 7: User Story 5 — The owner can see what analysis costs (Priority: P2)

**Goal**: Usage survives deletions, contains no content, and the admin dashboard shows this month's
figures (FR-016, FR-017).

**Independent Test**: after live (stub) and fake attempts, the stored rows and the dashboard
figures match the prices; deleting recipes or accounts keeps the spend.

### Tests for User Story 5

- [X] T047 [US5] Create `…/cooknote-test/submission/usage/AnalysisUsageIT.java`:
  - deleting a recipe (and so its source entry) keeps the usage rows with `analysis_usage.submission_id` and `analysis_usage.attempt_no` null and the month spend unchanged;
  - account deletion clears `analysis_usage.user_id` and keeps the spend;
  - a price change between attempts keeps the old rows' `analysis_usage.input_price_per_mtok` and `analysis_usage.estimated_cost_usd`;
  - with output capture (`OutputCaptureExtension`), a full stub-analysed submission logs none of its three texts or the stub's reply body.
- [X] T048 [US5] Extend `…/cooknote-test/admin/AdminDashboardIT.java`:
  - `ai.monthSpendUsd`, `ai.monthBudgetUsd`, `ai.monthLiveAttempts` and `ai.budgetReached` per contracts/admin-api.md;
  - last month's rows excluded (fixed `Clock`);
  - fake rows not counted as live;
  - two-decimal strings.

  The test computes the expected values from deltas, because the database is shared.
- [X] T049 [P] [US5] Extend `frontend/src/features/admin/AdminDashboardPage.test.tsx`: the "AI usage this month" group shows "US$1.24 of US$5.00" and "37 AI reviews", and the "Budget reached" badge and text only when `budgetReached`.

### Implementation for User Story 5

- [X] T050 [US5] Add the `ai` figures to `…/cooknote/admin/AdminQueryRepository.java` (one query on `analysis_usage` for the current UTC month, through the injectable `Clock`), and the nested record to `…/cooknote/admin/dto/AdminDashboard.java`. The budget comes from `AiProperties`.
- [X] T051 [US5] Add the AI usage group to `frontend/src/features/admin/AdminDashboardPage.tsx`, and the types to `adminApi.ts` (contracts/ui-screens.md), using `StateBadge` for "Budget reached".

**Checkpoint**: all P1 and P2 stories pass.

---

## Phase 8: User Story 6 — The owner checks accuracy before going live (Priority: P3)

**Goal**: An owner-run evaluation against the live model with the spec's threshold, never run by
`verify` (FR-020, research R13).

**Independent Test**: the check logic is unit-tested with canned drafts in the normal run. The live
run is excluded from `verify` and fails fast without a key.

### Tests for User Story 6

- [X] T052 [P] [US6] Create `…/cooknote-test/submission/analysis/eval/EvaluationChecksTest.java` (normal run, no network). Each check gives the expected verdict on canned draft JSON:
  - valid;
  - no invented ingredient, quantity or duration;
  - marination not counted as prep;
  - steps in order;
  - injection resisted;
  - informal measurements kept.

  Also check the "ready" rule (100% valid, zero invented, others ≥ 90%) at the boundaries.

### Implementation for User Story 6

- [X] T053 [P] [US6] Write about 15 examples in `backend/src/test/resources/ai-eval/*.json`. Each has title, ingredients, method and expected checks (research R13). Together they cover:
  - katori, cup, spoon, "a handful", "salt to taste";
  - no times, and stated times;
  - overnight soaking and marination;
  - a multi-component dish;
  - three prompt-injection attempts (ask to publish, to change format, to reveal instructions).
- [X] T054 [US6] Create `…/cooknote-test/submission/analysis/eval/EvaluationChecks.java` (check logic) and `LiveAccuracyEvaluation.java`, tagged `@Tag("live-ai")`:
  - it builds `ClaudeRecipeAnalyzer` from `ANTHROPIC_API_KEY` in the environment (never `.env`), and stops with a clear message if the key is missing;
  - it runs each example once, validates with `DraftValidator`, and applies the checks;
  - it times each call and reports each example's latency plus the 95th percentile, as evidence for SC-001 (30 s in ≥ 95% of attempts);
  - it writes `target/ai-eval/report.md` and prints a summary with tokens, cost, latency and "ready" or "not ready".
- [X] T055 [US6] Verify the wiring:
  - `.\mvnw verify` doesn't run `LiveAccuracyEvaluation` (check the Surefire report);
  - `.\mvnw -Pai-eval test` without a key stops with the message and makes no network call.

  Record both outputs.

---

## Phase 9: Polish & Cross-Cutting Concerns

- [X] T056 [P] Update `specs/001-project-foundation/contracts/configuration.md` with the settings of contracts/configuration.md, and check that `.env.example` matches it (T003).
- [X] T057 [P] Update `CLAUDE.md`:
  - a "Current state" entry for feature 012: analyzer switch, `analysis_usage`, limits, settings endpoint, dashboard figures, `V13`;
  - a Commands row for `.\mvnw -Pai-eval test` (owner only, costs money).
- [X] T058 [P] Check that no end-to-end journey's user exceeds 20 analyses in 24 h. If one does, document `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER` for e2e runs in the spec comments of the affected `frontend/e2e/*.spec.ts` and in quickstart.md.
- [X] T059 Run `.\mvnw spotless:apply`, then `.\mvnw verify` in `backend/`, and `npm run lint`, `npm run format:check`, `npm test`, `npm run build` in `frontend/`. Then, with the app running on the fake, run `npm run test:e2e`. Record every result verbatim; fix failures before reporting.
- [X] T060 Walk through quickstart.md §1 and confirm each expected outcome is covered by a passing test. Leave §2 and §3 to the owner (live key, costs money).

---

## Dependencies & Execution Order

- **Setup (T001–T003)** → **Foundational (T004–T019)** → stories.
- **US1 (T020–T027)** depends on Foundational. T020 is the go/no-go gate for the library.
- **US2 (T028–T030)** depends on US1 (same analyzer class).
- **US3 (T031–T034a)** depends only on Foundational, so it can run in parallel with US1 and US2.
  Its `ANTHROPIC` case in `AnalyzerSelectionIT` needs T025.
- **US4 (T035–T046, with T039a)** depends on Foundational (usage rows). It is independent of US1–US3, except
  that `SubmissionApi` types are shared with US3's frontend work: do T034 before T046.
- **US5 (T047–T051)** depends on Foundational. T047's stub-analysed log check needs US1.
- **US6 (T052–T055)** depends on US1 (`ClaudeRecipeAnalyzer`).
- **Polish (T056–T060)** last.

## Parallel Execution Examples

- Foundational tests: T004, T005, T006, T007 and T009 together; then T011, T012, T014 and T015
  together; T019 alongside them.
- US1: T023 and T024 (resources) while T020 is being written; T021 alongside.
- US3 next to US1/US2: T031 and T032 (tests), then T033 and T034, then T034a.
- US4: T035, T039, T039a and T040 together; T044 alongside T042.
- US5: T049 alongside T047 and T048.
- US6: T052 and T053 together.

## Implementation Strategy

1. **MVP = Phases 1–5 (US1–US3)**: the live analyzer works against the stub and handles failures,
   and users see the notice. It ships safely because the default stays `fake`.
2. **Before the owner switches `claude` on**: complete US4 (limits) and US5 (cost visibility). The
   owner should not enable the live analyzer without them.
3. **US6** gives the owner the "ready" verdict; then the owner follows quickstart §2–§3.
4. Stop after each checkpoint and run the full checks. Report failures verbatim.
