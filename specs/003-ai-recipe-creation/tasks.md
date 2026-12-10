---

description: "Task list for feature 003-ai-recipe-creation"
---

# Tasks: AI Recipe Creation

**Input**: Design documents from `specs/003-ai-recipe-creation/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III). Within each story, test tasks come first and must
fail before the implementation tasks that make them pass. Integration tests (`*IT.java`) run
against Testcontainers PostgreSQL through `PostgresTestcontainer` with the `test` profile
(poller disabled, failure simulation on) and `MutableTestClock`. They never use an in-memory
database. Tests drive the background work through `AnalysisWorker.runOnce()` and
`AnalysisRecovery.runOnce()` unless they say otherwise.

**Organization**: Tasks are grouped by user story (spec US1–US4), so each story can be
implemented and tested on its own once the foundation is in place.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: User story the task belongs to (US1–US4)
- Paths are relative to the repository root. Backend Java root:
  `backend/src/main/java/com/nikhilamin/cooknote/` (written `…/` below). Backend test root:
  `backend/src/test/java/com/nikhilamin/cooknote/` (written `test…/`). Frontend feature folder:
  `frontend/src/features/submissions/` (written `fs/`).
- Constrained fields cite [data-model.md](data-model.md) as `Entity.field` (for example
  data-model.md `submission.original_text`); the constraint itself is defined there.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Configuration and resources that every later task needs. No new dependencies
(research R16).

- [X] T001 [P] Add the six settings from [contracts/configuration.md](contracts/configuration.md)
  to `.env.example` under a new comment block "AI recipe creation (feature 003)", each with a
  description and the `.env.example` value from the contract (note
  `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`). Add the same six rows to the table in
  `specs/001-project-foundation/contracts/configuration.md`.
- [X] T002 [P] In `backend/src/main/resources/application.yaml` add `cooknote.analysis`:
  `retry-cooldown: ${COOKNOTE_SUBMISSION_RETRY_COOLDOWN:60s}`,
  `max-retries: ${COOKNOTE_SUBMISSION_MAX_RETRIES:5}`,
  `timeout: ${COOKNOTE_ANALYSIS_TIMEOUT:30s}`, `lease: ${COOKNOTE_ANALYSIS_LEASE:2m}`,
  `max-recoveries: ${COOKNOTE_ANALYSIS_MAX_RECOVERIES:3}`,
  `fake-failure-simulation: ${COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION:false}`,
  `poller-enabled: true` (comment: test-only switch, research R3). In
  `backend/src/test/resources/application-test.yaml` set `cooknote.analysis.poller-enabled: false`
  and `cooknote.analysis.fake-failure-simulation: true`.
- [X] T003 [P] Create the fake-analyzer word lists in
  `backend/src/main/resources/submission/fake-analyzer/`: `ingredients.txt` (at least 250
  common Indian and everyday ingredients, singular form, one per line), `non-veg.txt`,
  `main-ingredients.txt`, `units.txt` (at least the FR-AI-04 units and their plurals and
  abbreviations), `vague-quantities.txt` (FR-AI-04 informal measures plus "some", "to taste").
  Each file starts with `#` comment lines stating its purpose and that it is CookNote's own
  list (research R10).

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Schema, configuration properties, shared rules, analyzer contract, validation,
errors, logging, scheduling and frontend plumbing that every story uses.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation (write first; they must fail)

- [X] T004 [P] Update `test…/shared/config/FlywayMigrationIT.java`: schema version `5`; tables
  `submission`, `analysis_attempt`, `recipe`, `recipe_ingredient`, `recipe_step` exist; the
  `CHECK` constraints reject an unknown `submission.status`, an `original_text` of 0 or 10,001
  characters, `PROCESSING` without a lease, `ANALYSIS_READY` without a draft, and a
  `recipe.classification` other than `VEG`/`NON_VEG`; an `UPDATE` of `submission.original_text`
  or `submission.owner_id` fails because of the trigger (data-model.md `submission.*`,
  `analysis_attempt.*`, `recipe.*`).
- [X] T005 [P] Create `test…/submission/SubmissionPropertiesTest.java`: binding of all
  `cooknote.analysis.*` values and defaults; startup validation fails for a non-positive
  duration, a negative count, and a lease not longer than the timeout
  ([contracts/configuration.md](contracts/configuration.md#rules)).
- [X] T006 [P] Create `test…/submission/SubmissionStatusTest.java`: `canTransitionTo` allows
  exactly the transitions in data-model.md "State transitions" and nothing else; `SAVED` has no
  outgoing transition (FR-005).
- [X] T007 [P] Create `test…/recipe/RecipeContentRulesTest.java`: in `SAVE` mode one failing case
  per rule in [contracts/submissions-api.md](contracts/submissions-api.md) "Save field errors"
  with the exact field path and code (for example `ingredients[2].name` `REQUIRED`); lengths
  count code points (an emoji counts 1); in `ANALYZER_OUTPUT` mode zero ingredients is valid and
  notes are checked (0–20, each not blank, ≤ 500). Boundary values pass (200, 100, 2,000,
  10,080, 0).
- [X] T008 [P] Create `test…/submission/analysis/DraftValidatorTest.java`: one case per stage in
  [contracts/analyzer-contract.md](contracts/analyzer-contract.md#validation-outcome) giving
  `EMPTY_RESPONSE`, `MALFORMED_OUTPUT` (incl. truncated JSON), `UNEXPECTED_FORMAT` (array,
  string, number), `SCHEMA_VIOLATION` (each missing member, an unknown top-level and an unknown
  ingredient member, each wrong type, `10.0` for minutes), and `RULE_VIOLATION` (each business
  rule); a valid object yields a `Draft` equal to the input; every failure detail contains the
  field path but none of the input's string values (SC-007, research R7).
- [X] T009 [P] Create `test…/shared/config/StartupDiagnosticsTest.java` case for the new line
  `Analysis: fake analyzer, failure simulation on|off, timeout 30s, retry cooldown 60s, max retries 5`.

### Implementation for the foundation

- [X] T010 Create `backend/src/main/resources/db/migration/V4__submission.sql` with a header
  comment citing feature 003: tables `submission` and `analysis_attempt` with every column,
  type, nullability, default, `CHECK`, foreign key (`ON DELETE CASCADE`), index and the
  `submission_immutable_columns` trigger exactly as in data-model.md `submission.id`,
  `submission.owner_id`, `submission.original_text`, `submission.status`,
  `submission.created_at`, `submission.status_changed_at`, `submission.attempt_count`,
  `submission.retry_count`, `submission.recovery_count`, `submission.next_attempt_trigger`,
  `submission.next_attempt_triggered_by`, `submission.lease_expires_at`,
  `submission.last_failed_at`, `submission.last_failure_category`, `submission.draft`, and
  `analysis_attempt.submission_id`, `analysis_attempt.attempt_no`, `analysis_attempt.trigger`,
  `analysis_attempt.triggered_by`, `analysis_attempt.started_at`, `analysis_attempt.finished_at`,
  `analysis_attempt.outcome`, `analysis_attempt.failure_category`,
  `analysis_attempt.failure_detail`.
- [X] T011 Create `backend/src/main/resources/db/migration/V5__recipe.sql`: tables `recipe`,
  `recipe_ingredient`, `recipe_step` with the constraints and index in data-model.md
  `recipe.id`, `recipe.owner_id`, `recipe.source_submission_id` (unique, no-action FK),
  `recipe.name`, `recipe.classification`, `recipe.prep_minutes`, `recipe.cook_minutes`,
  `recipe.servings`, `recipe.created_at`, `recipe.updated_at`, `recipe.version`,
  `recipe_ingredient.recipe_id`, `recipe_ingredient.position`, `recipe_ingredient.name`,
  `recipe_ingredient.quantity`, `recipe_ingredient.unit`, `recipe_step.recipe_id`,
  `recipe_step.position`, `recipe_step.text`. No visibility or published-at column.
- [X] T012 [P] Create `…/submission/SubmissionProperties.java` (`@ConfigurationProperties("cooknote.analysis")`,
  record with `retryCooldown`, `maxRetries`, `timeout`, `lease`, `maxRecoveries`,
  `fakeFailureSimulation`, `pollerEnabled`) with the validation from T005; register it with
  `@ConfigurationPropertiesScan` or `@EnableConfigurationProperties` as 002 does for
  `SessionProperties`.
- [X] T013 [P] Create enums `…/submission/SubmissionStatus.java` (with `canTransitionTo`),
  `…/submission/AttemptTrigger.java` (`SUBMISSION`, `OWNER_RETRY`, `RECOVERY`),
  `…/submission/AttemptOutcome.java` and `…/submission/analysis/FailureCategory.java` (values in
  data-model.md `analysis_attempt.failure_category`; method `userKind()` returning
  `ANALYSIS_FAILED` or `ANALYSER_UNAVAILABLE` per
  [contracts/submissions-api.md](contracts/submissions-api.md#shared-response-submissionresponse)).
- [X] T014 [P] Create `…/recipe/RecipeContent.java` (record: name, classification,
  ingredients, steps, prepMinutes, cookMinutes, servings; nested `Ingredient` record) and
  `…/recipe/RecipeContentRules.java` with modes `ANALYZER_OUTPUT` and `SAVE`, returning
  `List<FieldError>` with path fields, enforcing data-model.md `recipe.name`,
  `recipe.classification`, `recipe.prep_minutes`, `recipe.cook_minutes`, `recipe.servings`,
  `recipe_ingredient.name`, `recipe_ingredient.quantity`, `recipe_ingredient.unit`,
  `recipe_step.text`, plus the application-only counts (1–100 ingredients in `SAVE`, 0–100 in
  `ANALYZER_OUTPUT`; 1–100 steps) and notes limits. Code points, not `String.length()`
  (research R12). Makes T007 pass.
- [X] T015 [P] Create the analyzer contract in `…/submission/analysis/`: `RecipeAnalyzer.java`,
  `AnalysisRequest.java`, `AnalyzerResult.java` (sealed: `RawOutput`, `ProviderFailure`) as in
  [contracts/analyzer-contract.md](contracts/analyzer-contract.md#interface), and `Draft.java`
  (record matching the output schema, with `toRecipeContent()` dropping notes).
- [X] T016 Create `…/submission/analysis/DraftValidator.java`: Jackson 3 tree parsing and the
  five stages of research R7, using `RecipeContentRules` in `ANALYZER_OUTPUT` mode; returns a
  sealed result `Valid(Draft)` or `Invalid(FailureCategory, String detail)`; plus
  `toJson(Draft)` producing canonical JSON for `submission.draft`. Makes T008 pass.
- [X] T017 [P] Create `…/submission/SubmissionErrors.java` with the five problem exceptions and
  their status, code, detail and extra members from
  [contracts/submissions-api.md](contracts/submissions-api.md#error-codes-added-by-this-feature)
  (`RETRY_NOT_YET_AVAILABLE` adds `retryAfterSeconds` and `Retry-After`; conflict codes add
  `status` or `recipeId`), following `AccountErrors`. Reuse 002's `ValidationFailedException`
  pattern for `VALIDATION_FAILED` (move it to `shared/web` if needed, without changing its
  output).
- [X] T018 [P] Create `…/submission/SubmissionEventLog.java` (logger `cooknote.submission`) with
  the events of research R17; method signature takes only event, submission ID, user ID,
  attempt number and failure category.
- [X] T019 [P] Create `…/shared/config/SchedulingConfig.java`: `@EnableScheduling` and a
  `ThreadPoolTaskExecutor` bean `analysisExecutor` (core and max 2, queue capacity 0, thread
  name prefix `analysis-`, graceful shutdown) with a comment citing research R3.
- [X] T020 Update `…/shared/config/StartupDiagnostics.java` to log the analysis line from
  [contracts/configuration.md](contracts/configuration.md#rules) using `SubmissionProperties`.
  Makes T009 pass.
- [X] T021 Create `…/submission/SubmissionRepository.java` (`JdbcClient`) with the base
  operations every story needs: `insert(...)` (status `PENDING_ANALYSIS`, trigger `SUBMISSION`),
  `findOwned(id, ownerId)` returning a `SubmissionRow` record, all timestamps passed in from
  `Clock`; and `…/submission/AnalysisAttemptRepository.java` with `insertInProgress`,
  `finish(outcome, category, detail)`, `findAll(submissionId)`.
- [X] T022 [P] Create `frontend/src/components/forms/TextAreaField.tsx` and
  `TextAreaField.test.tsx`: visible label, hint, error linked by `aria-describedby` with
  `aria-invalid`, optional code-point counter `N / max` announced politely only within 10% of
  the limit ([contracts/ui-screens.md](contracts/ui-screens.md#new-shared-components)).
- [X] T023 [P] Create `fs/usePolling.ts` and `fs/usePolling.test.ts` (fake timers): intervals
  1 s × 1.5 up to 10 s; stop on a predicate; pause while `document.hidden`; no calls after
  unmount (research R13).
- [X] T024 [P] Create `fs/submissionsApi.ts` with the TypeScript types of
  [contracts/submissions-api.md](contracts/submissions-api.md) (`Submission`, `Draft`,
  `RecipeContent`, `SubmissionPage`) and an error mapper extending 002's `toFailure` with the new
  codes; map `VALIDATION_FAILED` paths such as `ingredients[2].name` to field keys. Add
  `fs/submissionsApi.test.ts` for the mapping.
- [X] T025 [P] Update `frontend/src/auth/returnTo.ts` and `returnTo.test.ts`: allow
  `/recipes/new`, `/submissions`, `/submissions/<uuid>` and `/submissions/<uuid>/review`
  (UUID shape only); everything else still becomes `/`.

**Checkpoint**: `.\mvnw verify` (foundation tests green) and `npm test` pass.

---

## Phase 3: User Story 1 - Describe a recipe and save it (Priority: P1) 🎯 MVP

**Goal**: A signed-in user submits a description, sees progress, reviews and edits the draft
and saves a private recipe (journey §7.1).

**Independent Test**: Signed in, submit the FR-AI-01 example, wait for the draft, change the
name, save; the confirmation shows, the submission is `SAVED`, and a recipe exists with the
edited name and original ingredients (spec US1).

### Tests for User Story 1 (write first; they must fail)

- [X] T026 [P] [US1] Create at least 10 reference cases in
  `backend/src/test/resources/submission/fake-analyzer/reference/` (`NN-name.txt` +
  `NN-name.expected.json` in analyzer output format) covering the list in research R10
  "Reference set", including the FR-AI-01 example with the expectations of spec US1 scenario 3.
- [X] T027 [P] [US1] Create `test…/submission/analysis/FakeRecipeAnalyzerTest.java`:
  parameterised over the reference set, the output passes `DraftValidator` and equals the
  expected JSON; same input twice gives identical output (FR-009); property checks over every
  case: each ingredient name occurs in the text, each non-null quantity and unit occurs verbatim
  in the text, minutes are non-null only if the text contains an explicit amount (SC-006);
  plus focused cases for spec US1 scenarios 4–6.
- [X] T028 [P] [US1] Create `test…/submission/SubmissionApiIT.java` (submit and get): 201 with
  `Location` and `PENDING_ANALYSIS`; text stored byte-identical including surrounding
  whitespace and line breaks; 400 `REQUIRED` for missing, empty and whitespace-only text,
  `TEXT_TOO_LONG` at 10,001 code points (10,000 emoji accepted), `TEXT_INVALID` for U+0000; no
  row created on 400; GET returns the `SubmissionResponse` shape; 401 when signed out (FR-001–FR-004).
- [X] T029 [P] [US1] Create `test…/submission/AnalysisWorkerIT.java` (success path):
  `runOnce()` moves a pending submission to `ANALYSIS_READY` with the draft and an attempt row
  (`SUBMISSION`, owner ID, `SUCCEEDED`, finished); two workers calling `claim` concurrently on
  10 pending rows claim each exactly once; a complete call with a stale attempt number updates
  nothing and logs `STALE_RESULT_DISCARDED` (FR-006, spec US4 scenario 3); output failing
  validation makes the submission `FAILED` with `RULE_VIOLATION` and the text intact.
- [X] T030 [P] [US1] Create `test…/submission/AnalysisPollerIT.java` with
  `cooknote.analysis.poller-enabled=true`: a submitted text reaches `ANALYSIS_READY` within
  5 s without calling `runOnce()` (FR-006, SC-002).
- [X] T031 [P] [US1] Create `test…/submission/SaveRecipeIT.java`: saving edited values creates
  one recipe with ingredients and steps in the sent order, trimmed strings, empty optional
  strings as null, no notes stored, `source_submission_id` set, submission `SAVED` with
  `recipeId`; optional fields empty still saves (US1 scenario 8); each invalid field from the
  contract table → 400 with the path and nothing saved (US1 scenario 9); save on `PENDING`,
  `PROCESSING`, `FAILED` → 409 `SUBMISSION_STATUS_CONFLICT`; second save → 409
  `SUBMISSION_ALREADY_SAVED` with `recipeId`; two parallel saves → exactly one recipe (SC-004);
  no recipe exists before save (US1 scenario 10).
- [X] T032 [P] [US1] Create `fs/AddRecipePage.test.tsx`: label and hint; blank and over-limit
  text show field errors without a request; the button is disabled with "Sending…" while busy
  and a double click sends one request (FR-032); on 201 navigates to `/submissions/:id`; on
  network failure the text is kept and a message shown.
- [X] T033 [P] [US1] Create `fs/SubmissionPage.test.tsx` (non-failed states): pending and
  processing texts in a polite live region; polls and stops at `ANALYSIS_READY`; ready state
  announces and shows **Review draft**; saved state shows "Recipe saved. Only you can see it."
  and both links; 404 shows the not-found message.
- [X] T034 [P] [US1] Create `fs/ReviewPage.test.tsx`, `fs/IngredientListEditor.test.tsx` and
  `fs/StepListEditor.test.tsx`: draft values prefilled; edit every field; add, remove, move up
  and move down with accessible names, focus placement and live-region messages per
  [contracts/ui-screens.md](contracts/ui-screens.md#screens); empty minutes sent as `null`;
  notes editable with the "not saved" hint and not sent; 400 path errors land on the right
  row's field and in the summary; 409 already saved navigates to the confirmation; opening
  review for a non-ready submission redirects to `/submissions/:id`.
- [X] T035 [P] [US1] Update `frontend/src/features/account/LandingPage.test.tsx`: an **Add Recipe**
  primary button to `/recipes/new` and a **Pending AI submissions** link (FR-030).

### Implementation for User Story 1

- [X] T036 [US1] Create `…/submission/analysis/WordLists.java` (loads the T003 resources once,
  ignoring `#` lines, lower-cased, with simple plural handling) and
  `…/submission/analysis/FakeRecipeAnalyzer.java` (`@Component` implementing `RecipeAnalyzer`)
  following research R10 steps 1–8, emitting JSON in the analyzer output schema. Leave a single
  hook for failure simulation (implemented in US2). Makes T026–T027 pass.
- [X] T037 [US1] Add to `SubmissionRepository`: `claim(limit, now, lease)` and
  `completeReady(id, attemptNo, draftJson, now)` / `completeFailed(id, attemptNo, category, now)`
  returning the updated row count, with the SQL of research R4 (claim uses
  `FOR UPDATE SKIP LOCKED` and `RETURNING`, data-model.md `submission.attempt_count`,
  `submission.lease_expires_at`, `submission.draft`, `submission.last_failed_at`,
  `submission.last_failure_category`).
- [X] T038 [US1] Create `…/submission/AnalysisWorker.java`: `runOnce()` claims up to the free
  executor slots, inserts the attempt rows (trigger and triggered-by copied from
  `submission.next_attempt_trigger` / `submission.next_attempt_triggered_by`), and for each
  claimed row calls the analyzer, validates with `DraftValidator`, and completes with fencing;
  `ProviderFailure` and validation failures complete as `FAILED` with their category; logs via
  `SubmissionEventLog`. Analyzer call outside any transaction; claim and complete in short
  transactions. Expose a synchronous `processClaimed(...)` used by `runOnce()` in tests.
- [X] T039 [US1] Create `…/submission/AnalysisPoller.java`: `@Scheduled(fixedDelay = 1 s)`,
  no-op when `pollerEnabled` is false, submits claimed work to `analysisExecutor` without
  exceeding its free threads. Makes T029–T030 pass.
- [X] T040 [US1] Create `…/recipe/RecipeIngredient.java` (`@Embeddable`), `…/recipe/Recipe.java`
  (JPA entity mapping data-model.md `recipe.*`, `@ElementCollection` with `@OrderColumn(name =
  "position")` for `recipe_ingredient` and `recipe_step`, `@Version`; `toString` without user
  content), `…/recipe/RecipeRepository.java`, and `…/recipe/RecipeService.java` with
  `createFromReview(ownerId, submissionId, RecipeContent, Instant now)` that validates with
  `RecipeContentRules` in `SAVE` mode (normalising: trim, empty optional → null) and persists.
- [X] T041 [US1] Create `…/submission/SubmissionService.java` with `submit(ownerId, text)`
  (FR-002 checks with code points and NUL, research R12; logs `SUBMITTED`), `get(ownerId, id)`
  (404 for unknown or foreign) and `save(ownerId, id, RecipeContent)`: one `@Transactional`
  method that runs the conditional `ANALYSIS_READY → SAVED` update (add `markSaved` to
  `SubmissionRepository`) and only then calls `RecipeService.createFromReview`; on zero rows
  reports `SUBMISSION_ALREADY_SAVED` (with the existing recipe ID) or
  `SUBMISSION_STATUS_CONFLICT`; validation failure rolls everything back; logs `RECIPE_SAVED`.
- [X] T042 [US1] Create the DTOs in `…/submission/dto/` (`SubmitRequest`, `SubmissionResponse`
  with nested `Failure` and `Retry`, `SaveRecipeRequest`, `SaveRecipeResponse`) per
  [contracts/submissions-api.md](contracts/submissions-api.md) (`retry` computed by a helper that
  US2 completes; for now `null` outside `FAILED`), and `…/submission/SubmissionController.java`
  with `POST /api/v1/submissions`, `GET /api/v1/submissions/{id}` and
  `POST /api/v1/submissions/{id}/recipe`, all `Cache-Control: no-store`, OpenAPI annotations, a
  non-UUID ID answered as 404. Makes T028 and T031 pass.
- [X] T043 [US1] Add `submit`, `getSubmission` and `saveRecipe` to `fs/submissionsApi.ts`.
- [X] T044 [US1] Create `fs/AddRecipePage.tsx` using `TextAreaField` (code-point count, 10,000
  limit) per [contracts/ui-screens.md](contracts/ui-screens.md#screens). Makes T032 pass.
- [X] T045 [US1] Create `fs/SubmissionPage.tsx` with the pending, processing, ready and saved
  views and `usePolling` on `getSubmission`; leave a placeholder branch for `FAILED` that US2
  fills. Makes T033 pass.
- [X] T046 [US1] Create `fs/IngredientListEditor.tsx`, `fs/StepListEditor.tsx`,
  `fs/NotesEditor.tsx` and `fs/ReviewPage.tsx` (classification radio group, minutes inputs with
  "Empty means Not specified", servings, collapsible original text, Save Recipe busy state,
  Cancel) plus `fs/submissions.css` using the Warm Cookbook tokens and 44 px targets. Makes T034
  pass.
- [X] T047 [US1] Add routes `/recipes/new`, `/submissions/:id` and `/submissions/:id/review`
  (all wrapped in `RequireAuth`) to `frontend/src/App.tsx`, and the Add Recipe button and
  Pending AI submissions link to `frontend/src/features/account/LandingPage.tsx`. Makes T035
  pass.
- [X] T048 [US1] Add `addRecipeViaUi(page, text)` and `waitForStatusText(page, text)` to
  `frontend/e2e/helpers.ts` and create `frontend/e2e/ai-recipe-journey.spec.ts` per
  [quickstart.md](quickstart.md) section 3 "Journey §7.1", asserting that the **Review draft**
  button appears within 10 s of clicking Analyse Recipe (SC-002) and that the whole journey
  takes under 2 minutes (SC-001).

**Checkpoint**: US1 works on its own: submit → ready → review → save, verified by tests and the
§7.1 end-to-end test.

---

## Phase 4: User Story 2 - Recover from failed analysis (Priority: P1)

**Goal**: Every failure leaves the text intact and a clear failed state; the owner retries
after the cooldown, up to the limit; retries are idempotent and every attempt is tracked
(journey §7.7).

**Independent Test**: With failure simulation on, submit text with
`#fake:provider-error-once`; see the failed view, original text and countdown; retry after the
cooldown; the draft appears and can be saved; both attempts are recorded (spec US2).

### Tests for User Story 2 (write first; they must fail)

- [X] T049 [P] [US2] Create `test…/submission/analysis/FakeFailureSimulationTest.java`: every
  mode in research R11 produces its result; `-once` only on attempt 1; the directive line never
  appears in steps; with simulation off the directive is ordinary text.
- [X] T050 [P] [US2] Create `test…/submission/RetryPolicyTest.java` with a fixed `Clock`:
  `availableInSeconds` from `last_failed_at` and the cooldown (rounded up, 0 when due), limit
  reached at `retry_count == maxRetries` (then `availableInSeconds` is null), `allowed` only when
  both permit (FR-016, FR-017, research R9).
- [X] T051 [P] [US2] Extend `test…/submission/AnalysisWorkerIT.java` with failure outcomes: each
  simulation mode leads to `FAILED` with the category of research R11 and a finished attempt
  with that category; `#fake:timeout` with `cooknote.analysis.timeout=1s` fails as `TIMEOUT`
  within 3 s and the analyzer thread is interrupted; an exception thrown by the analyzer is
  `PROVIDER_ERROR`; the API shows `failure.kind` per the contract and no category or detail
  (FR-013, FR-014, US2 scenarios 1–2).
- [X] T052 [P] [US2] Create `test…/submission/RetryIT.java` using `MutableTestClock`: retry
  before the cooldown → 429 `RETRY_NOT_YET_AVAILABLE` with `Retry-After` and nothing changed;
  after moving the clock → 202, `PENDING_ANALYSIS`, `retry_count` 1, next attempt recorded as
  `OWNER_RETRY` by the owner; two parallel retries → exactly one new attempt and both responses
  report the current state (SC-004, FR-015); after 5 retries that fail again → 409
  `RETRY_LIMIT_REACHED` and `retry.allowed` false; retry on `ANALYSIS_READY` / `SAVED` → 409
  `SUBMISSION_STATUS_CONFLICT`; a successful retry's draft is visible to the owner only and no
  recipe is created (US2 scenarios 3–8).
- [X] T053 [P] [US2] Create `test…/submission/OriginalTextImmutabilityIT.java`: for a text with
  leading spaces, CRLF line breaks, emoji and a unique marker, run every failure mode
  (`#fake:timeout` with `cooknote.analysis.timeout=1s`), a retry and a save; after each step
  `original_text` is byte-identical to what was sent (SC-003). The recovery case is covered in
  T065 (US4).
- [X] T054 [P] [US2] Extend `fs/SubmissionPage.test.tsx` and create `fs/RetryCountdown.test.tsx`
  (fake timers): failed view texts for both `failure.kind`s, full original text with **Copy
  text**, Retry disabled with "You can retry in N s" counting down and enabled at zero after a
  re-read, "Retries used: N of M", limit message without a button and a link to Add Recipe;
  Retry sends one request, then polling resumes; 429 restarts the countdown; 409 limit re-reads.

### Implementation for User Story 2

- [X] T055 [US2] Create `…/submission/analysis/FakeFailureSimulation.java` (directive parsing,
  `-once` by `attemptNumber`, simulated outputs per research R11; `timeout` blocks until
  interrupted) and wire it into `FakeRecipeAnalyzer` behind `fakeFailureSimulation`. Makes T049
  pass.
- [X] T056 [US2] Update `AnalysisWorker` to run the analyzer call on a virtual thread with
  `Future.get(timeout)`, cancel with interruption on expiry and record `TIMEOUT`; record analyzer
  exceptions as `PROVIDER_ERROR` and our own unexpected exceptions as `UNEXPECTED_ERROR`, so no
  path leaves a submission `PROCESSING` (research R5). Makes T051 pass.
- [X] T057 [US2] Create `…/submission/RetryPolicy.java` and add `retry(id, ownerId, userId, now,
  cooldown, maxRetries)` to `SubmissionRepository` with the conditional update of research R4
  (data-model.md `submission.retry_count`, `submission.last_failed_at`,
  `submission.next_attempt_trigger`, `submission.next_attempt_triggered_by`). Makes T050 pass.
- [X] T058 [US2] Add `retry(ownerId, id)` to `SubmissionService` (zero rows → re-read and answer
  current state for `PENDING_ANALYSIS`/`PROCESSING`, else the matching error; logs
  `RETRY_REQUESTED` / `RETRY_REFUSED`), complete the `retry` and `failure` members of
  `SubmissionResponse`, and add `POST /api/v1/submissions/{id}/retry` (202 or 200) to
  `SubmissionController`. Makes T052 and T053 pass.
- [X] T059 [US2] Add `retrySubmission` to `fs/submissionsApi.ts`, create `fs/RetryCountdown.tsx`,
  and implement the `FAILED` view in `fs/SubmissionPage.tsx` per
  [contracts/ui-screens.md](contracts/ui-screens.md#screens). Makes T054 pass.
- [X] T060 [US2] Create `frontend/e2e/ai-failure-retry.spec.ts` per [quickstart.md](quickstart.md)
  section 3 "Journey §7.7" with `test.setTimeout(180_000)` (research R19): failed view, original
  text, countdown, retry after the cooldown, review, save (SC-005).

**Checkpoint**: US1 and US2 both work; journeys §7.1 and §7.7 pass end to end.

---

## Phase 5: User Story 3 - See my submissions in progress (Priority: P2)

**Goal**: The owner sees their pending, processing, failed and ready submissions, newest first,
paged, updating live.

**Independent Test**: With submissions of one user in all five statuses and one of another
user, the list shows exactly the first user's four unsaved ones with correct statuses, each
opening the right view (spec US3).

### Tests for User Story 3 (write first; they must fail)

- [X] T061 [P] [US3] Extend `test…/submission/SubmissionApiIT.java` with the list: only the
  four open statuses, newest first, `textPreview` cut at 120 code points with `…`, paging with
  `hasMore`, `size` > 50 or `page` < 0 → 400, another user's rows never included (FR-020).
- [X] T062 [P] [US3] Create `fs/SubmissionsPage.test.tsx`: cards with status text and icon,
  `<time>` element, link targets (ready → "Review draft"), empty state with Add Recipe link,
  **Load more** appends the next page and is hidden when `hasMore` is false, polling only while
  an item is pending or processing (US3 scenarios 1–5).

### Implementation for User Story 3

- [X] T063 [US3] Add `pageOpen(ownerId, page, size)` to `SubmissionRepository` (uses the
  `submission_owner_open_idx` index from data-model.md `submission.owner_id` /
  `submission.created_at`; fetches `size + 1` rows to compute `hasMore`; preview computed in
  SQL), `list(...)` to `SubmissionService`, `SubmissionPage` DTO, and
  `GET /api/v1/submissions` with validated `page`/`size` to `SubmissionController`. Makes T061
  pass.
- [X] T064 [US3] Add `listSubmissions` to `fs/submissionsApi.ts`, create `fs/SubmissionsPage.tsx`,
  and add the `/submissions` route to `frontend/src/App.tsx`. Makes T062 pass.

**Checkpoint**: US1–US3 work independently.

---

## Phase 6: User Story 4 - Analysis survives interruptions (Priority: P2)

**Goal**: Interrupted analyses are recovered automatically, within a limit, and stale results
never overwrite newer attempts.

**Independent Test**: A `PROCESSING` submission with an expired lease is recovered (attempt
`INTERRUPTED`, back to pending, then analysed); past the limit it becomes `FAILED` with the text
intact (spec US4).

### Tests for User Story 4 (write first; they must fail)

- [X] T065 [P] [US4] Create `test…/submission/AnalysisRecoveryIT.java` using `MutableTestClock`.
  Put submissions into `PROCESSING` by calling `SubmissionRepository.claim(...)` directly (plus
  `AnalysisAttemptRepository.insertInProgress`), without running the analyzer, so no test
  thread blocks. Then move the clock past the lease and call `AnalysisRecovery.runOnce()`:
  - the attempt becomes `INTERRUPTED` with a finish time, the submission `PENDING_ANALYSIS` with
    `lease_expires_at` null and `recovery_count` incremented, and the next claim records trigger
    `RECOVERY` with no triggered-by;
  - after `maxRecoveries` recoveries the next expiry gives `FAILED` with `INTERRUPTED`,
    `last_failed_at` set, lease null, and owner retry possible after the cooldown;
  - a lease not yet expired is untouched;
  - the recovery also runs on `ApplicationReadyEvent`;
  - a late completion (`completeReady` with the old attempt number) after recovery and a new
    claim updates nothing (US4 scenario 3);
  - `original_text` is byte-identical after recovery (SC-003).

  (FR-019, US4 scenarios 1–3.)

### Implementation for User Story 4

- [X] T066 [US4] Add `recoverExpired(now, maxRecoveries)` to `SubmissionRepository` and
  `interrupt(...)` to `AnalysisAttemptRepository` (data-model.md `submission.recovery_count`,
  `submission.lease_expires_at`, `analysis_attempt.outcome`); both recovery branches set
  `lease_expires_at = NULL`, and the `FAILED` branch also sets `last_failed_at` and
  `last_failure_category = 'INTERRUPTED'`. Create
  `…/submission/AnalysisRecovery.java` (`@Scheduled(fixedDelay = 30 s)` unless the poller is
  disabled, `@EventListener(ApplicationReadyEvent.class)`, public `runOnce()`; logs
  `ANALYSIS_INTERRUPTED`) per research R8. Makes T065 pass.

**Checkpoint**: All four stories work independently.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Ownership, deletion, logging, CSRF, docs, accessibility and the full validation run.

- [X] T067 [P] Create `test…/submission/SubmissionOwnershipIT.java`: for every endpoint (get,
  retry, save, and the list) another user's submission ID gives 404 `SUBMISSION_NOT_FOUND` with
  the same body as an unknown ID, and nothing changes (SC-008, FR-026).
- [X] T068 [P] Extend `test…/account/AccountDeletionIT.java`: an account with submissions in
  every status, attempts and a saved recipe with ingredients and steps is deleted; no row
  remains in any of the five tables for that user, other users' rows are untouched, and an
  analysis completing afterwards is discarded without error (SC-009, FR-029).
- [X] T069 [P] Extend `test…/shared/security/SensitiveLoggingIT.java`: submit, analyse (success
  and each failure mode), retry and save a text containing a unique marker; the marker never
  appears in captured logs (SC-010, FR-028).
- [X] T070 [P] Extend `test…/shared/security/CsrfIT.java` (the three new `POST` endpoints
  refuse a missing or wrong token with no change) and `test…/shared/web/ApiDocsIT.java` (the five
  operations are documented).
- [X] T071 [P] Extend `frontend/e2e/keyboard.spec.ts`: Add Recipe, open the draft, edit,
  reorder an ingredient with Move up, remove a step and save using only the keyboard, with
  visible focus at each step (SC-011).
- [X] T072 [P] Extend `frontend/e2e/accessibility.spec.ts`: axe scans (same tags as 002) of
  Add Recipe (with an error), Pending AI submissions (empty and filled), each submission view
  (processing, failed with countdown, ready, saved) and Review (with an error), at 390×844 and
  1280×800, with the 44×44 px target check and no horizontal scrolling (SC-011, FR-031).
- [X] T073 [P] Update `README.md` (adding a recipe, the analysis settings, failure simulation
  directives) and the `CLAUDE.md` "Current state" section (feature 003: `submission` and
  `recipe` packages, `/api/v1/submissions*`, migrations V4–V5, new routes, fake analyzer and
  simulation setting).
- [X] T074 Run `.\mvnw spotless:apply` then `.\mvnw verify` in `backend/`, and `npm run format`,
  `npm run lint`, `npm test` and `npm run build` in `frontend/`. Fix failures and report the
  results verbatim.
- [X] T075 Run [quickstart.md](quickstart.md) sections 2–4 against the running app, including
  `npm run test:e2e`, and fill in its "Validation record".

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: no dependencies; T001–T003 in parallel.
- **Foundational (Phase 2)**: depends on Setup and blocks every story.
  - T010 and T011 before T004 can pass; T012 before T005 and T020; T014 before T016; T015 before
    T016; T013 before T016 and T021.
- **US1 (Phase 3)**: depends on the foundation only.
- **US2 (Phase 4)**: depends on US1's worker, service, controller and `SubmissionPage`
  (T038, T041, T042, T045), which it extends. Its tests can be written in parallel with US1.
- **US3 (Phase 5)**: depends on the foundation and US1's `submit` (T041, T042) to create data;
  independent of US2 and US4.
- **US4 (Phase 6)**: depends on US1's claim and complete statements (T037) and the attempt
  repository (T021); independent of US2 and US3 (T065 claims rows directly instead of running
  the analyzer).
- **Polish (Phase 7)**: after all stories.

### Within Each User Story

Tests (must fail) → repository → worker or service → controller and DTOs → frontend API →
screens → end-to-end test → checkpoint.

### Shared files to coordinate

`SubmissionRepository.java`, `SubmissionService.java`, `SubmissionController.java`,
`fs/submissionsApi.ts`, `fs/SubmissionPage.tsx` and `frontend/src/App.tsx` are edited by
several stories; work on them sequentially.

### Parallel Opportunities

- Setup: T001, T002, T003.
- Foundation tests T004–T009; implementation T012–T015, T017–T019, T022–T025.
- US1 tests T026–T035.
- US2 tests T049–T054; US3 tests T061–T062.
- US3 (T061–T064) can proceed in parallel with US2 once US1 is done.
- Polish T067–T073.

---

## Parallel Example: User Story 1

```text
Task: "T027 FakeRecipeAnalyzerTest in backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/"
Task: "T028 SubmissionApiIT in backend/src/test/java/com/nikhilamin/cooknote/submission/"
Task: "T029 AnalysisWorkerIT"   Task: "T031 SaveRecipeIT"
Task: "T032 AddRecipePage.test.tsx"   Task: "T034 ReviewPage.test.tsx and editors"
```

## Parallel Example: User Story 2

```text
Task: "T049 FakeFailureSimulationTest"   Task: "T050 RetryPolicyTest"
Task: "T052 RetryIT"                     Task: "T053 OriginalTextImmutabilityIT"
Task: "T054 SubmissionPage failed view + RetryCountdown tests"
```

---

## Implementation Strategy

### MVP First (US1)

1. Phase 1 Setup, then Phase 2 Foundation. Checkpoint: `mvnw verify` and `npm test` green.
2. Phase 3 (US1). **STOP and validate**: the §7.1 journey works end to end. That is the MVP:
   a user can create and save a recipe through analysis.

### Incremental Delivery

3. US2 (failure and retry) → journey §7.7 green. Both P1 stories done.
4. US3 (list) and US4 (recovery), in either order or in parallel.
5. Phase 7: ownership, deletion cascade, logging, CSRF, accessibility, docs, full validation.

---

## Notes

- Traceability: each test cites spec scenarios, FR and SC IDs; constrained fields cite
  data-model.md `Entity.field`.
- No task adds visibility, publishing, photo, recipe-management, admin or follow-up
  clarification code or columns (Constitution II, spec Scope).
- No task calls a paid or live AI service; `FakeRecipeAnalyzer` is the only analyzer.
- Never log submission text, drafts or recipe contents; T069 enforces this.
- Commit only when the owner asks (CLAUDE.md).
