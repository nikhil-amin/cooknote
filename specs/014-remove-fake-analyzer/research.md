# Research: Remove the Fake Analyzer

## R1. What "not configured" means to Spring AI

**Decision**: the default of `COOKNOTE_ANALYZER` becomes empty.
- `AnalyzerDefaults` maps an empty value, `none` and the old `fake` to `spring.ai.model.chat=none`.
- For `fake` it also remembers to log a warning that the setting is ignored (FR-002).
- `AiProperties.configured()` replaces `live()` and is false for `none`.
- `ChatModelAnalyzerConfiguration` builds the analyzer only when it is configured. With `none` no
  `RecipeAnalyzer` bean exists.

**Rationale**:
- The starters' chat auto-configuration matches its own ID and also matches when the selector is
  *missing*, so leaving it unset would start the OpenAI and Anthropic clients and ask for keys.
  `none` is the value Spring AI documents for "no model"; the embedding, image, moderation and
  decision selectors already use it in `application.yaml`.
- Treating `fake` as not configured keeps an old `.env` starting (spec, owner default 2).

**Alternatives considered**:
- Failing startup on `fake`: rejected by the owner at spec review.
- Excluding the starters' auto-configuration classes: depends on class names that change between
  Spring AI versions.

**To confirm in T001**: neither starter creates a client or needs a key with `none`.

## R2. Worker without an analyzer

**Decision**:
- `AnalysisWorker` takes `ObjectProvider<RecipeAnalyzer>`.
- When none is available, `claim(n)` returns an empty list before opening a transaction, so no row
  is claimed, no attempt or usage row is written, and no limit is consumed.
- The poller is unchanged; it simply gets nothing.
- `AnalyzerInfo.free()` goes, because only the fake was free: the cost always uses the configured
  prices, which are 0 for a local model.

**Rationale**: "waiting" is the existing `PENDING_ANALYSIS` state. Not claiming is the only way to
keep it with no extra state, column or job (FR-003, SC-001).

**Alternatives considered**:
- A "no analyzer" `RecipeAnalyzer` that returns a failure: it would mark entries failed, which the
  spec forbids.
- Pausing the scheduler: it would also stop recovery, which must still run (R3).

## R3. Recovery while not configured

**Decision**: while not configured, `AnalysisRecovery` passes "unlimited" as `maxRecoveries`, so an
expired lease always returns the entry to `PENDING_ANALYSIS` and never to `FAILED`/`INTERRUPTED`.
- The attempt that was in flight is still closed as interrupted and its usage row is finished with
  an estimate, as today: that call really happened under the previous configuration.

**Rationale**: FR-006. These entries were claimed before the restart, so their attempt exists;
nothing new is invented.

## R4. Refusing retries

**Decision**:
- A new `AnalysisNotConfiguredException` answers **503** with the problem type
  `ANALYSIS_NOT_CONFIGURED` and the detail "AI analysis is not set up yet. Your recipe will be
  analysed once it is." There is no `Retry-After`, because nobody knows when that will be.
- `SubmissionService.requireConfigured` runs before `requireBudget` in the owner retry
  (`requireWithinLimits`) and in `adminRetry`, and records `RETRY_REFUSED` as the other refusals do.
- In responses, a failed entry's `retry` gets `allowed: false` and `blockedBy: "NOT_CONFIGURED"`
  (a new `RetryPolicy.BlockedBy` value, checked first).

**Rationale**:
- It matches the `ANALYSIS_PAUSED` (budget) precedent, which is also 503.
- The retry count stays for real attempts (owner default 1).
- The frontend already hides the retry button for `BUDGET`, so the same branch covers
  `NOT_CONFIGURED`.

**Alternatives considered**:
- 409: the entry is not in a wrong state; the service is unavailable.
- Accepting and waiting: rejected by the owner at spec review.

## R5. Telling people

**Decision**:
- `GET /api/v1/submissions/settings` gains `aiConfigured: boolean`. `aiProvider` and `aiLocal` keep
  their meaning and are null/false when not configured.
- `GET /api/v1/admin/dashboard` gains `ai.configured: boolean`.
- The texts are in [contracts/ui-screens.md](contracts/ui-screens.md).

**Rationale**:
- An explicit flag beats inferring "not configured" from `aiProvider == null && !aiLocal`, which
  used to mean "fake".
- The dashboard already has the `ai` object.

## R6. Startup log

**Decision**: `StartupDiagnostics` writes one of two lines:
- `Analysis: not set up; entries wait until COOKNOTE_ANALYZER is set, timeout …, retry cooldown …,
  max retries …`
- `Analysis: <provider>, timeout …` (the provider details stay in the existing
  `Recipe analyzer: …` line).

It warns once for each removed setting present in the environment:
- `COOKNOTE_ANALYZER=fake`: "the fake analyzer was removed; AI analysis is not set up"
- `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION`: "ignored: the fake analyzer was removed"

**Rationale**: FR-002 and FR-008. No secrets: only setting names.

## R7. Backend tests: one simulated provider for the whole suite

**Decision**:
- `StubOpenAiServer` keeps its queue for tests that script exact answers.
- When its queue is empty, it now answers through **`SimulatedRecipeAnswers`**, the rules in
  [contracts/simulated-provider.md](contracts/simulated-provider.md): a valid recipe built from the
  tagged title, ingredients and method, or the failure a `#sim:` line asks for.
- A test-only **`SimulatedProviderSettings`** `EnvironmentPostProcessor`:
  - It is registered in `src/test/resources/META-INF/spring.factories`, and runs before
    `AnalyzerDefaults`.
  - It acts only when `cooknote.test.simulated-provider=true`, which `application-test.yaml` sets.
  - It starts one `StubOpenAiServer` per JVM (lazily, closed by a shutdown hook) and adds, first in
    precedence: `spring.ai.model.chat=openai`, the stub's base URL, model `simulated`, and the
    stub's test key.
- The test profile's `spring.ai.model.chat: fake` line goes.
- Tests that start their own stub, and the new `NotConfiguredIT`, set
  `cooknote.test.simulated-provider=false` together with their own selector:
  `AnalyzerSelectionIT`, `LiveAnalysisFlowIT`, `AnalysisUsageIT`, `AddedProviderIT`.

**Rationale**:
- Every cached test context sees the same values, so Spring's context cache keeps working and the
  ~15 test classes need only their `#fake:` lines changed.
- The real `ChatModelRecipeAnalyzer`, its failure mapping and `DraftValidator` are now exercised by
  every integration test, which is a gain over the fake.
- No live call is possible: the selector is forced to a local stub whatever the developer's
  environment says (keeps 012 FR-019).

**Alternatives considered**:
- A test-only `RecipeAnalyzer` bean: that is the fake under another name, which the owner asked to
  remove.
- `@DynamicPropertySource` in each class: about 18 edits, and it breaks context sharing between
  classes.

**"Once" without an attempt number**: the fake failed only attempt 1. A provider sees only the
request, so the simulator fails the **first request whose body it has not seen before** and answers
normally afterwards. Because one simulator serves the whole JVM, tests that use `-once` make their
text unique; `SubmissionTestSupport` adds a helper that appends a random marker line.

**Failure modes** (the same names as the fake, so the tests read the same):

| Line | Simulator answers | Ends as |
|---|---|---|
| `#sim:empty` | 200, empty content | `UNEXPECTED_FORMAT` |
| `#sim:malformed` | 200, cut-off JSON | `MALFORMED_OUTPUT` |
| `#sim:wrong-format` | 200, a JSON array | `MALFORMED_OUTPUT` |
| `#sim:missing-fields` | 200, object without `steps` | `MALFORMED_OUTPUT` |
| `#sim:partial` | finish reason `length` | as mapped by 013 R6 |
| `#sim:rule-violation` | 200, valid shape, negative `prepMinutes` | rule failure |
| `#sim:provider-error` | HTTP 500 | `PROVIDER_ERROR` |
| `#sim:rate-limited` | HTTP 429 | `RATE_LIMITED` |
| `#sim:timeout` | answer delayed past the analysis timeout | `TIMEOUT` |

The categories are those the live analyzer produces today (013 contracts/analyzer-contract.md).
Where a fake category has no provider equivalent, the test's expectation follows the live mapping;
T001 records any test whose expected category changes.

## R8. The simulated answer

**Decision** (in full in [contracts/simulated-provider.md](contracts/simulated-provider.md)):
- name = the title;
- ingredients = each non-blank line of the ingredients text, name = the trimmed line, quantity and
  unit `null`;
- steps = the method split into sentences, with directive lines removed;
- classification `NON_VEG` if an ingredient line contains one of a short fixed word list (chicken,
  mutton, lamb, beef, pork, fish, prawn, shrimp, egg, crab), otherwise `VEG`;
- prep and cook minutes and servings `null`.

**Rationale**:
- It is deterministic and needs no word lists.
- It passes `DraftValidator`.
- It is enough for the journeys, which check that the recipe was saved and that its ingredients are
  those the cook typed. The 010 journey already types its ingredients one per line, and its
  assertions (`two onions`, `three tomatoes`, … `paneer`) match these rules unchanged.

The rules are written once in the contract. The Java class and the TypeScript module each have unit
tests over the same table of examples, which is copied into both tests.

## R9. End-to-end simulated provider

**Decision**:
- `frontend/e2e/simulated-provider/server.ts` is a plain `node:http` server. It answers
  `POST /v1/chat/completions` by the R8 rules and lines (`rules.ts`), on `127.0.0.1`, port
  `COOKNOTE_E2E_PROVIDER_PORT` (default 8091).
- `npm run e2e:provider` runs it with Node 26's built-in type stripping, with no build step.
- `scripts\start-local.ps1 -Simulated` opens a third window with the simulator, records its PID for
  `stop-local.ps1`, and starts the backend window with these environment variables, which beat
  `.env`:
  - `COOKNOTE_ANALYZER=openai`
  - `COOKNOTE_AI_BASE_URL=http://127.0.0.1:8091/v1`
  - `COOKNOTE_AI_MODEL=simulated`
  - `COOKNOTE_AI_API_KEY=simulated`
  - `COOKNOTE_AI_LOCAL=false`
  - `COOKNOTE_AI_PROVIDER_NAME=CookNote simulator`
- `playwright.config.ts` gets a `globalSetup` (`e2e/global-setup.ts`). It registers a throwaway
  account through the API and reads `/api/v1/submissions/settings`. Unless `aiProvider` is
  `CookNote simulator`, it stops the run with: "The running app is not using the simulated provider.
  Start it with scripts\start-local.ps1 -Simulated" (FR-013). It submits nothing.

**Rationale**:
- Environment variables leave the owner's Groq `.env` untouched.
- The check uses an endpoint that already exists and calls no model.
- The name is unique, so a real provider can never be mistaken for the simulator.
- `local=false` is only so that the name is reported.

**Alternatives considered**:
- Comparing `.env` from Playwright: it proves nothing about the running backend.
- A probe submission: it would reach a live provider if misconfigured, which the rules forbid.
- Starting the simulator from Playwright's `webServer`: the backend must already point at it when
  it starts, so it belongs with the app's start.

The e2e specs replace `#fake:` with `#sim:`. Every `-once` text gets a unique marker from a helper,
because the simulator may outlive one run.

## R10. Accuracy evaluation

**Decision**: `EvaluationContext` refuses to run when the analyzer is not configured, with the same
message it gave for the fake ("nothing to evaluate"). Otherwise it is unchanged (FR-014).

## R11. What is deleted

- `backend/src/main`:
  - `FakeRecipeAnalyzer`, `FakeFailureSimulation`, `WordLists`, `submission/fake-analyzer/*.txt`;
  - `SubmissionProperties.fakeFailureSimulation`;
  - the `fake-failure-simulation` yaml line;
  - every `FakeRecipeAnalyzer.ID` reference.
- Tests: `FakeRecipeAnalyzerTest` and `FakeFailureSimulationTest`. Tests that asserted the fake's
  behaviour (`AnalysisWorkerIT.aFakeAttemptRecordsAFreeUsageRow`,
  `BudgetIT.aBudgetOfZeroStopsTheFakeToo`, `AnalyzerSelectionIT.theFakeIsUsedByDefault…`,
  `AnalyzerDefaultsTest.theFakeAddsNothing`, `AiPropertiesTest.theFakeNeedsNothing`) become their
  not-configured equivalents.
- Kept on purpose:
  - migrations and `FlywayMigrationIT` rows that mention `fake`, because applied migrations are
    never edited and old data stays valid;
  - the admin query's `provider <> 'fake'`, which still excludes old free rows from live attempts.
- Old specs (003, 010, 012, 013) are history and are not edited.

SC-003 ("zero references") is checked over `backend/src/main` and `frontend/src`. The allowed
matches are the two kept items above and the startup handling of the removed values that FR-002
requires (`AnalyzerDefaults`, `StartupDiagnostics`). Matches in frontend tests (Vitest fake timers,
fake browser observers) are unrelated.

## T001 results (2026-12-14): go

Checked with a throwaway test and script, since removed. No live service was called.

1. **Passed.** With `spring.ai.model.chat=none`, the OpenAI and Anthropic chat auto-configurations
   create no bean at all, and need no key.
2. **Passed.** A `EnvironmentPostProcessor` listed in `src/test/resources/META-INF/spring.factories`
   is applied beside the main ones, and a property source it adds first beats
   `application-test.yaml`.
3. **Passed.** Node 26.13 runs a `.ts` file with no flags. Relative imports need the `.ts`
   extension.

Failure categories that change when a test moves from `#fake:` to `#sim:`:

| Mode | Fake | Live mapping |
|---|---|---|
| `empty` | `EMPTY_RESPONSE` | `UNEXPECTED_FORMAT` (no content) |
| `partial` | `SCHEMA_VIOLATION` | `MALFORMED_OUTPUT` (output limit reached) |

`wrong-format` stays `UNEXPECTED_FORMAT` and `missing-fields` stays `SCHEMA_VIOLATION`, because the
validator is the same for both; this corrects the "Ends as" column of R7 for those two. The user-facing
kind is the same for every mode.

`timeout`: the provider's own timeout is the analysis timeout less 2 s, but at least 5 s. With a short
analysis timeout the worker fires first (`TIMEOUT`); with the default 30 s the provider gives up first
and the attempt ends as `PROVIDER_ERROR`. Both are "analyser unavailable" to the user.
