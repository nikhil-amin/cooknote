---
description: "Task list for feature 013: provider-agnostic AI analysis"
---

# Tasks: Provider-Agnostic AI Analysis

**Input**: Design documents from `specs/013-provider-agnostic-ai/`: [plan.md](plan.md), [spec.md](spec.md),
[research.md](research.md), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: mandatory (Constitution III). Write each test before or with its implementation. It must
fail without the implementation.

**Rules for every task**:
- No provider types (`com.anthropic.*`, `com.openai.*`, `org.springframework.ai.anthropic.*`,
  `org.springframework.ai.openai.*`) in `src/main`.
- No live provider calls in any test.
- No key in any message or log line.
- Run `.\mvnw spotless:apply` before backend commits, and `npm run format` before frontend commits.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on unfinished tasks)
- **[Story]**: US1–US5 from spec.md

---

## Phase 1: Setup

- [X] T001 **Plan-time check (go/no-go).** Confirm the seven items of plan.md "Plan-time check"
  against the Spring AI 2.1.0 jars (javap, metadata JSON, client source), or with a throwaway test
  that is not committed and calls no live service. Record each result under a new "T001 results"
  heading in `specs/013-provider-agnostic-ai/research.md`, and in the "Notes from feature 013"
  section of `docs/adr/0018-provider-agnostic-ai-analysis.md`. Fix the Groq `base-url` form in
  quickstart.md and contracts/configuration.md. **If item 2 (lowest-precedence defaults reach the
  auto-configuration) or item 1 (`fake` creates no chat model) fails, stop and report to the owner
  before any other task.**
- [X] T002 In `backend/pom.xml`, replace `spring-ai-anthropic` with
  `spring-ai-starter-model-anthropic` and add `spring-ai-starter-model-openai`, both without a
  version (Spring AI BOM 2.1.0). Add a comment pointing to research R1/R12. Run `.\mvnw -q compile`
  from `backend/`.
- [X] T003 [P] Apply the approved requirements changes (spec "Requirements document changes") to
  `docs/product/requirements.md`:
  - amend FR-AI-19, FR-AI-20, FR-AI-25, FR-ADM-03 and NFR-DEV-01;
  - add FR-AI-26;
  - remove the §9 line "Paid or live AI provider integration";
  - add the OD-01 note "widened by ADR-0018";
  - update the document status line (amended 2026-12-14, feature 013).
- [X] T004 [P] Add a note to `docs/adr/0005-recipe-analyzer-abstraction.md` pointing to ADR-0018
  (the live analyzer is provider-neutral).

---

## Phase 2: Foundational (blocks every story)

**Purpose**: provider selection, the defaults from `.env`, the provider-neutral analyzer and the
usage column. After this phase the app starts with `fake` exactly as before.

### Tests for Phase 2

- [X] T005 [P] Write `AnalyzerDefaultsTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/AnalyzerDefaultsTest.java`
  (unit test on a `StandardEnvironment`), covering research R2:
  - `fake` or unset adds nothing;
  - `claude` → `spring.ai.model.chat=anthropic`;
  - `COOKNOTE_AI_MODEL`, `COOKNOTE_AI_BASE_URL` and `COOKNOTE_AI_API_KEY` become
    `spring.ai.<id>.chat.model`, `.base-url` and `.api-key`, using the prefix table for multi-word
    IDs;
  - `spring.ai.<id>.max-retries=0`, `.chat.max-retries=0`, `spring.ai.retry.max-attempts=1`;
  - timeout = `COOKNOTE_ANALYSIS_TIMEOUT` − 2 s, with a minimum of 5 s;
  - non-chat model selectors are `none`;
  - a value the owner set directly (`spring.ai.openai.chat.model` in a higher property source) wins;
  - the OpenAI key placeholder `unused` when no key is set.
- [X] T006 [P] Extend `AiPropertiesTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/AiPropertiesTest.java` for
  research R8:
  - provider read from `spring.ai.model.chat`;
  - model required except for Anthropic;
  - key required when live and not local, where blank, `change-me` and `unused` count as missing;
  - local defaulting from the base URL host (localhost, 127.x, ::1, 10/8, 172.16/12, 192.168/16,
    `*.local`, no DNS lookup);
  - notice-name defaults (host label, ID table, capitalised ID) and their 50-character /
    allowed-characters rule;
  - prices blank → Anthropic 0.10/0.50, else 0;
  - `nativeSchema` default `true`;
  - every error message names the setting and never contains a key value;
  - `toString` has no key.
- [X] T007 [P] Write `ProviderFailuresTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/ProviderFailuresTest.java`
  (Mockito `ChatModel`, research R6, R7). Each row of the R6 exception table and of the
  finish-reason table needs one case:
  - an exception with a public `int statusCode()` of 429, 500 and 401, wrapped twice;
  - `RestClientResponseException`;
  - `TransientAiException` and `NonTransientAiException`;
  - `InterruptedIOException`, `ConnectException` and an unknown `RuntimeException`;
  - finish categories `COMPLETED`, `TRUNCATED`, `FILTERED`, `OTHER` with text, raw `refusal`, no
    generation, blank text;
  - null token counts and `EmptyUsage` → an estimate with `estimated = true`.

  Assert the category, the usage presence and that detail strings hold no text.
- [X] T008 [P] Write the V14 migration test in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/usage/AnalysisUsageIT.java`
  (Testcontainers):
  - rows inserted under V13 with `model = 'fake'` and with another model are backfilled to
    data-model.md `analysis_usage.provider` = `fake` / `anthropic`;
  - the column is `NOT NULL`;
  - the check constraint rejects `Open AI` and an over-long ID.

### Implementation for Phase 2

- [X] T009 Create `AnalyzerDefaults` (an `EnvironmentPostProcessor`) in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/analysis/AnalyzerDefaults.java`, as
  specified in research R2 and contracts/configuration.md.
  - It adds a lowest-precedence `MapPropertySource` named `cooknoteAnalyzerDefaults`.
  - It holds the ID→prefix table from T001 as data.
  - Register it in `backend/src/main/resources/META-INF/spring.factories` beside
    `RequiredSettingsCheck`.
  - Make T005 pass.
- [X] T010 Rewrite `AiProperties` in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/analysis/AiProperties.java` per research
  R8:
  - remove the fixed `fake|claude` list and the `model`, `apiKey` and `baseUrl` components;
  - add `provider`, `local`, `providerName`, nullable prices with defaults, `nativeSchema`;
  - keep `maxOutputTokens`, `monthlyBudgetUsd` and `dailyAttemptsPerUser`;
  - bind the new values in `application.yaml` (T011);
  - `live()` means `provider` is not `fake`.

  Make T006 pass.
- [X] T011 Update `backend/src/main/resources/application.yaml` per contracts/configuration.md:
  - `spring.ai.model.chat: ${COOKNOTE_ANALYZER:fake}`;
  - Anthropic's `api-key`, `base-url`, `chat.model` and `chat.max-tokens` placeholders;
  - `cooknote.ai.*` bindings for `provider-name`, `local`, prices and `native-schema`;
  - remove `cooknote.ai.analyzer`, `api-key`, `model` and `base-url`.

  In `backend/src/test/resources/application-test.yaml`, replace `cooknote.ai.analyzer: fake` with
  `spring.ai.model.chat: fake` and keep the "never live in tests" comment.
- [X] T012 Create `ProviderFailures` in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/analysis/ProviderFailures.java`. It
  maps exceptions and finish reasons per research R6, with the reflective `statusCode()` lookup
  (public method, `int` return, no arguments; any reflection failure counts as "no status"). It also
  computes the R7 estimate. Make T007 pass.
- [X] T013 Create `ChatModelRecipeAnalyzer` in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/analysis/ChatModelRecipeAnalyzer.java`
  per contracts/analyzer-contract.md:
  - the prompt `recipe-analysis-v1` and the delimited texts, moved from `ClaudeRecipeAnalyzer`;
  - `outputSchema` through `StructuredOutputChatOptions` only when `nativeSchema` is set;
  - one `call` per `analyze`;
  - the model from the response metadata, falling back to the default options and then to
    `COOKNOTE_AI_MODEL`;
  - `ProviderFailures` for every failure.
- [X] T014 Add `provider` to `AnalyzerInfo` in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/analysis/AnalyzerInfo.java`. The fake
  reports `fake` (`FakeRecipeAnalyzer.java`); `free()` is unchanged. Change `FakeRecipeAnalyzer`'s
  condition to `@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "fake",
  matchIfMissing = true)`.
- [X] T015 Create `ChatModelAnalyzerConfiguration` in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/analysis/ChatModelAnalyzerConfiguration.java`:
  - active when `spring.ai.model.chat` is not `fake`;
  - takes `ObjectProvider<ChatModel>`;
  - with no bean, fails with the research R3 message naming `spring-ai-starter-model-<id>`;
  - logs `Recipe analyzer: <id> (model …, notice "<name>"|local, budget US$… per month)`;
  - logs the R8 zero-price warning for a hosted provider.

  Delete `ClaudeAnalyzerConfiguration.java` and `ClaudeRecipeAnalyzer.java`. Update the Javadoc in
  `RecipeAnalyzer.java` (ADR-0018).
- [X] T016 Add migration `backend/src/main/resources/db/migration/V14__provider_agnostic_ai.sql`
  for data-model.md `analysis_usage.provider` (add, backfill, `NOT NULL`,
  `analysis_usage_provider_ck`). Store the provider in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/usage/AnalysisUsageRepository.java`
  and `backend/src/main/java/com/nikhilamin/cooknote/submission/AnalysisWorker.java` from
  `AnalyzerInfo.provider`. Make T008 pass.
- [X] T017 Remove the `AiProperties` constructor calls broken by T010 from tests:
  `BudgetIT.java`, `AiLimitsTest.java` and `AnalysisWorkerIT.java` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/`. Then run `.\mvnw verify` from
  `backend/`. Everything except the tests rewritten in later phases must pass.

**Checkpoint**: with `fake` the app and every existing test behave as before.

---

## Phase 3: User Story 1 — The owner switches provider or model by configuration (P1) 🎯 MVP

**Goal**: `.env` alone switches between fake, any OpenAI-compatible service (Groq) and Anthropic. An
unknown provider names the starter to add.

**Independent test**: with `StubOpenAiServer`, settings like the quickstart's Groq example save a
recipe; then switch the same app to the Anthropic stub with settings only.

### Tests for User Story 1

- [X] T018 [P] [US1] Create `StubOpenAiServer` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/StubOpenAiServer.java`. It is a
  JDK `HttpServer` like `StubAnthropicServer`, serving `POST /v1/chat/completions` (and the base path
  form confirmed in T001) with scripted replies:
  - success with valid recipe JSON and `usage`;
  - `finish_reason: length`, `content_filter`;
  - 429, 500 and 400;
  - malformed JSON, empty `choices`, no `usage`, and a delay.

  It records the request count, the `Authorization` header presence (never logged) and whether
  `response_format` carried the schema.
- [X] T019 [US1] Rewrite `AnalyzerSelectionIT` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/AnalyzerSelectionIT.java`:
  - `fake` → `FakeRecipeAnalyzer` and no `ChatModel` bean;
  - `openai` with the stub's URL, a model and a key → one `ChatModelRecipeAnalyzer`;
  - `anthropic` and `claude` → the same;
  - `ollama` (no starter) → startup fails with "add spring-ai-starter-model-ollama to
    backend/pom.xml";
  - `openai` with no model → fails naming `COOKNOTE_AI_MODEL`;
  - hosted `openai` with no key → fails naming `COOKNOTE_AI_API_KEY`, and no key value appears in
    the failure text or log;
  - `openai` with `http://localhost:<port>` and no key → starts (local).
- [X] T020 [US1] Rewrite `ClaudeRecipeAnalyzerTest` as `ChatModelRecipeAnalyzerTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/ChatModelRecipeAnalyzerTest.java`.
  Run it parameterised over both stubs, building the chat model through Spring auto-configuration
  with `.env`-style properties only:
  - request shape: system prompt, delimited texts, schema present unless
    `COOKNOTE_AI_NATIVE_SCHEMA=false`, no sampling parameters;
  - exactly one HTTP call;
  - the model recorded.

  Delete `ClaudeRecipeAnalyzerTest.java`.
- [X] T021 [US1] Extend `LiveAnalysisFlowIT` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/LiveAnalysisFlowIT.java`: run the
  success path for `openai` (stub) and `anthropic` (stub). Each saves a private recipe and writes an
  `analysis_usage` row with the matching `provider`.

### Implementation for User Story 1

- [X] T022 [US1] Make T018–T021 pass. Expected changes are limited to `AnalyzerDefaults`,
  `AiProperties` and `ChatModelAnalyzerConfiguration`. Any provider-specific workaround needs the
  owner's approval first (ADR-0018).

**Checkpoint**: the Groq-style settings work end to end against the stub.

---

## Phase 4: User Story 2 — Users get the same experience with every provider (P1)

**Goal**: every provider failure ends as in 012, the entry is never lost, and a provider the owner
adds is handled generically.

**Independent test**: each failure scenario in spec Story 2 against both stubs and the mocked chat
model.

### Tests for User Story 2

- [X] T023 [P] [US2] Add failure scenarios to `ChatModelRecipeAnalyzerTest`, for both stubs:
  - 429 → `RATE_LIMITED`;
  - 500 → `PROVIDER_ERROR`;
  - 400 → `PROVIDER_ERROR` plus an ERROR log with status only;
  - unreachable port → `PROVIDER_ERROR`, no usage;
  - slow reply past the timeout → `PROVIDER_ERROR` with an estimate;
  - `length`/`max_tokens` → `MALFORMED_OUTPUT`;
  - `content_filter`/`refusal` → `REFUSED`;
  - malformed JSON → validator failure;
  - missing `usage` → estimate.

  In every case: one HTTP call only.
- [X] T024 [P] [US2] Extend `LiveAnalysisFlowIT` (parameterised over the two stubs, like 012's
  `CsvSource`). Assert the user-facing failure kinds `ANALYSER_UNAVAILABLE` / `ANALYSIS_FAILED`, the
  unchanged entry text, and that retry is allowed under the usual rules.
- [X] T025 [P] [US2] Add an integration test for "a provider the owner added" in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/AddedProviderIT.java`:
  - context with `spring.ai.model.chat=test-provider` and a test `@Bean ChatModel` (Mockito) that
    throws an unknown exception, then answers `OTHER` with valid JSON;
  - the first attempt is "analyser unavailable", and the retry saves a recipe;
  - `analysis_usage.provider` is `test-provider`.

### Implementation for User Story 2

- [X] T026 [US2] Make T023–T025 pass in `ProviderFailures.java` and `ChatModelRecipeAnalyzer.java`.
  Confirm that `AnalyzerDefaults` puts no retries on `test-provider` (unknown properties are
  ignored).

**Checkpoint**: Story 2 acceptance scenarios hold for both included kinds and an added provider.

---

## Phase 5: User Story 3 — Users know where their text goes (P1)

**Goal**: the notice names the configured provider, or shows the local text, or is absent with the
fake.

**Independent test**: the settings endpoint and the form for fake, Groq-style hosted and localhost
settings.

### Tests for User Story 3

- [X] T027 [P] [US3] Extend `SubmissionSettingsIT` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/SubmissionSettingsIT.java` per
  contracts/submissions-api.md:
  - fake → `aiProvider: null, aiLocal: false`;
  - `openai` with `COOKNOTE_AI_BASE_URL=https://api.groq.com/openai`, a model, a dummy key and no
    provider name → `"Groq", false`. The test starts no analysis (the poller is off in tests), so
    nothing is sent;
  - `anthropic` → `"Anthropic", false`;
  - `http://localhost:11434` → `null, true`.
- [X] T028 [P] [US3] Update the frontend tests in
  `frontend/src/features/submissions/RecipeEntryForm.test.tsx` and `InReviewPage.test.tsx` for the
  three rows of contracts/ui-screens.md:
  - the hosted notice with "Groq" and with "Anthropic", where the Anthropic text equals 012's;
  - the local notice;
  - no notice;
  - never in read-only mode;
  - the name rendered as text (a name containing `<b>` is shown literally).

### Implementation for User Story 3

- [X] T029 [US3] Change `SubmissionSettingsResponse` in
  `backend/src/main/java/com/nikhilamin/cooknote/submission/dto/SubmissionSettingsResponse.java`
  (`aiProvider` display name, new `aiLocal`) and `SubmissionController.java` (from `AiProperties`).
  Update the OpenAPI description. Make T027 pass.
- [X] T030 [US3] Change `frontend/src/features/submissions/submissionsApi.ts`
  (`aiProvider: string | null; aiLocal: boolean`) and `RecipeEntryForm.tsx` (hosted notice built
  from the name, local notice text from contracts/ui-screens.md). Make T028 pass. Run
  `npm run lint; npm run format:check; npm test; npm run build` from `frontend/`.

**Checkpoint**: Story 3 holds in the API and the UI.

---

## Phase 6: User Story 4 — Limits and costs work for every model (P2)

**Goal**: usage rows name the provider, optional prices work, zero prices warn, and the dashboard
counts every live provider.

**Independent test**: attempts through the OpenAI stub with test prices and with none; then the
dashboard figures.

### Tests for User Story 4

- [X] T031 [P] [US4] Extend `AnalysisUsageIT` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/usage/AnalysisUsageIT.java`:
  - a stub attempt with prices 1.00/2.00 → cost from the tokens, and data-model.md
    `analysis_usage.provider` = `openai`;
  - no prices → cost 0;
  - no `usage` in the reply → `usage_estimated = true` with the R7 estimate.
- [X] T032 [P] [US4] Extend `BudgetIT` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/BudgetIT.java`: the budget is reached
  with non-Anthropic prices; with prices 0 the budget is never reached; `DailyLimitIT` is unchanged
  and still passes for a non-fake provider.
- [X] T033 [P] [US4] Extend the admin dashboard IT (the existing test for
  `AdminDashboardService`/`AdminQueryRepository` in `backend/src/test/java/com/nikhilamin/cooknote/admin/`):
  live attempts this month count rows with `provider <> 'fake'`, across two providers in one month.
- [X] T034 [P] [US4] Assert the zero-price startup warning in `AnalyzerSelectionIT`: hosted `openai`
  without prices logs the warning once, with no key in it; Anthropic and local do not.

### Implementation for User Story 4

- [X] T035 [US4] Change the live-attempt filter in
  `backend/src/main/java/com/nikhilamin/cooknote/admin/AdminQueryRepository.java` to
  `provider <> 'fake'`. Make T031–T034 pass, with any remaining changes in `AnalysisWorker.java` and
  `ChatModelAnalyzerConfiguration.java`.

**Checkpoint**: Story 4 holds.

---

## Phase 7: User Story 5 — The owner checks a model before switching it on (P3)

**Goal**: the accuracy evaluation runs against whatever `.env`-style settings select.

**Independent test**: run the evaluation's report code against `StubOpenAiServer`, without any live
call.

### Tests for User Story 5

- [X] T036 [P] [US5] Add `EvaluationContextTest` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/eval/EvaluationContextTest.java`
  (normal test run):
  - the evaluation's Spring context starts with `openai` pointed at `StubOpenAiServer`, with no
    database;
  - the report header names provider, model, host (not the full URL path or key), prices and the
    schema setting;
  - with `fake` it refuses to start.

### Implementation for User Story 5

- [X] T037 [US5] Rewrite `LiveAccuracyEvaluation` in
  `backend/src/test/java/com/nikhilamin/cooknote/submission/analysis/eval/LiveAccuracyEvaluation.java`
  per research R11. Build the context with `SpringApplicationBuilder`, `WebApplicationType.NONE`,
  data, web and security auto-configuration excluded, and the analyzer configuration only. Move
  context creation and the report header into a helper shared with T036. Keep the `live-ai` tag and
  the `ai-eval` profile. Update the profile comment in `backend/pom.xml` (any provider, settings from
  the environment). Make T036 pass. **Do not run `-Pai-eval`**: only the owner runs it.

**Checkpoint**: the evaluation is provider-neutral and still excluded from `verify`.

---

## Phase 8: Polish & Cross-Cutting Concerns

- [X] T038 [P] Update `.env.example`. Replace the 012 AI block with the contracts/configuration.md
  settings: `COOKNOTE_ANALYZER`, `COOKNOTE_AI_MODEL`, `COOKNOTE_AI_BASE_URL`, `COOKNOTE_AI_API_KEY`
  (placeholder `change-me`) and the optional settings. Add commented examples for Groq, OpenAI,
  Ollama and Anthropic, with placeholders only.
- [X] T039 [P] Update `specs/001-project-foundation/contracts/configuration.md` with the same settings,
  linking to `specs/013-provider-agnostic-ai/contracts/configuration.md`.
- [X] T040 [P] Update `CLAUDE.md`:
  - "Current state": a feature 013 entry, and the feature 012 entry adjusted (`COOKNOTE_ANALYZER`
    values, `ChatModelRecipeAnalyzer`, V14, starters, ADR-0018);
  - the AI rule now names ADR-0018;
  - "Open items": replace the feature 012 line with feature 013's owner-only steps (quickstart §2,
    §3).
- [X] T041 [P] Search `backend/src/main` for provider types and fail on any match:
  `grep -rE "com\.anthropic|com\.openai|ai\.anthropic|ai\.openai" backend/src/main`. Search the code
  and docs for leftover `ClaudeRecipeAnalyzer`/`ClaudeAnalyzerConfiguration` references, outside
  specs/012.
- [X] T042 Run every check and report the results verbatim:
  - `.\mvnw verify` from `backend/` (Docker Desktop running);
  - `npm run lint; npm run format:check; npm test; npm run build` from `frontend/`;
  - with the app started on `fake`, `npm run test:e2e`.

  Record the outcome in `specs/013-provider-agnostic-ai/quickstart.md` §1 only if something
  differs from the expectations.
- [X] T043 Re-validate `specs/013-provider-agnostic-ai/checklists/requirements.md` and mark the spec's
  Status "Implemented" once T042 passes. Owner-only quickstart §2 (Groq by hand) and §3 (evaluation)
  stay open in `CLAUDE.md` for the owner.

---

## Dependencies & Execution Order

- **Setup**: T001 is the go/no-go gate and comes first. T002 follows T001. T003 and T004 can run any
  time.
- **Foundational (T005–T017)** depends on T002.
  - The tests T005–T008 run in parallel.
  - Then T009 → T010 → T011.
  - T012 can run beside T009–T011; T013 needs T012.
  - Then T014, T015, T016, T017.
- **US1 (T018–T022)** depends on Foundational. MVP.
- **US2 (T023–T026)** depends on US1 (stubs and analyzer test class).
- **US3 (T027–T030)** depends on Foundational only. It can run beside US1 and US2. T030 is frontend
  only.
- **US4 (T031–T035)** depends on Foundational and on T018 (OpenAI stub).
- **US5 (T036–T037)** depends on US1.
- **Polish (T038–T043)** comes last. T042 needs everything else.

## Parallel examples

- Foundational tests: T005, T006, T007 and T008 together.
- After Foundational: US1 (T018…) beside US3 backend (T027, T029) and frontend (T028, T030).
- US4 tests T031–T034 together once T018 exists.
- Polish docs T038–T041 together.

## Implementation strategy

1. T001 gate. Stop and ask the owner if it fails.
2. Setup and Foundational: the app is unchanged with `fake`.
3. **MVP = US1**: Groq-style `.env` settings work against the stub. The owner can then try Groq by
   hand (quickstart §2).
4. US2 (failures), US3 (notice), US4 (costs) and US5 (evaluation) as increments.
5. Polish, then the full test run, then owner review, a commit and a pull request on request.
