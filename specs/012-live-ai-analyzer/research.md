# Research: Live Recipe Analysis with Claude Haiku 5.5

Feature `012-live-ai-analyzer` · Phase 0 · 2026-12-13

Sources: ADR-0017; Anthropic API reference (cached 2026-11-03); Spring AI documentation and
release notes and Maven Central metadata, read 2026-12-13:
`docs.spring.io/spring-ai/reference/api/chat/anthropic-chat.html`,
`docs.spring.io/spring-ai/reference/api/structured-output/native.html`,
`github.com/spring-projects/spring-ai/releases`,
`repo1.maven.org/.../spring-ai-bom/maven-metadata.xml`,
`repo1.maven.org/.../com/anthropic/anthropic-java/maven-metadata.xml`.

## R1 — Client library: Spring AI 2.1.0, model module without the starter

**Decision**: Use Spring AI **2.1.0** (latest GA, 2026-11-20), imported through
`org.springframework.ai:spring-ai-bom:2.1.0`, and depend on the model module
**`org.springframework.ai:spring-ai-anthropic`**, not on `spring-ai-starter-model-anthropic`. The
`AnthropicChatModel` is built by CookNote's own configuration only when the live analyzer is on.

**Rationale**:
- Spring AI 2.1.0 is built on the **official Anthropic Java SDK** (`com.anthropic:anthropic-java`),
  so it inherits that SDK's request types (`OutputConfig`, effort, thinking) and typed errors. The
  2.1.0-M1 release notes record "Upgrade Spring Boot to 4.2", which matches the backend's Boot 4.2.0.
- Without the starter there is no auto-configuration, so with the default fake analyzer the app
  starts with no API key and creates no Anthropic client (ADR-0017 "Choosing the analyzer"). The
  docs don't say how to switch the starter's auto-configuration off, so avoiding it is the safer
  choice.

**ADR-0017 plan-time check**:

| # | Required | Spring AI 2.1.0 | Status |
|---|---|---|---|
| 1 | Send a JSON schema as native structured output | `AnthropicChatOptions.outputSchema(String)` / `outputConfig(OutputConfig)` (needs `additionalProperties: false` on every object) | Documented. Verified against Haiku 5.5 in task T-spike (below) |
| 2 | Send no `temperature`, `top_p`, `top_k` | Documented as "deprecated and ignored"; never sent | Documented |
| 3 | Set `effort` and `max_tokens` | `effort(OutputConfig.Effort)`, `maxTokens(int)` | Documented |
| 4 | Read stop reason and token usage | `ChatResponse.getMetadata().getUsage()` (prompt/completion tokens, native SDK `Usage`); stop reason through the generation's finish reason or the raw SDK message (`stopReason()`) | Documented in part. Exact accessor confirmed in T-spike |
| 5 | Turn off retries | SDK client `maxRetries` (default 2) set to 0. No Spring `RetryTemplate` is used | Documented (`spring.ai.anthropic.max-retries`) |

The check **passes on documentation**. Two points are confirmed by the first implementation task
(T-spike), a test against the stub provider (R12):
- the exact request JSON includes `output_config.format` and `effort`, and no sampling fields;
- `stop_reason` and `usage` are readable.

If T-spike fails, the fallback in ADR-0017 applies: the official Anthropic Java SDK behind the same
`RecipeAnalyzer`. That swap needs the owner's approval. Haiku 5.5 is not named in the Spring AI docs,
but the model ID is a plain string, and structured output is documented for "claude-sonnet-4-6 or
newer". The owner's live evaluation (R13) confirms it end to end.

**Alternatives considered**: the starter with auto-configuration (rejected: needs a key, or an
undocumented switch, even when the fake is used). The Anthropic Java SDK directly (kept as the
ADR's fallback). Spring AI 2.0.x (its documented Boot support ends at 4.1).

**Implementation result (2026-12-14)**: `spring-ai-anthropic` 2.1.0 resolves
`com.anthropic:anthropic-java-core` 3.8.0 (no OkHttp client artifact; Spring AI brings its own
transport). The T-spike (`ClaudeRecipeAnalyzerTest`) **passes on the request** (items 1, 2, 3, 5)
and on a normal reply, and **fails on item 4 for a reply with no content**:
`AnthropicChatModel.internalCall` then returns a `ChatResponse` without stop reason or usage. A
refusal can arrive that way, so it is recorded as `UNEXPECTED_FORMAT` with the R6 estimate. The
owner decided on 2026-12-14 to keep Spring AI rather than use the ADR-0017 fallback.

## R2 — Choosing the analyzer bean

**Decision**: `cooknote.ai.analyzer` (`COOKNOTE_ANALYZER`), values `fake` (default) or `claude`:
- `FakeRecipeAnalyzer` is registered when the value is `fake` or missing.
- A `ClaudeAnalyzerConfiguration` registers the `AnthropicChatModel` and `ClaudeRecipeAnalyzer`
  when the value is `claude`.
- Any other value fails startup with a message naming the setting.
- With `claude`, a missing or blank `ANTHROPIC_API_KEY` fails startup with
  "COOKNOTE_ANALYZER=claude needs ANTHROPIC_API_KEY". The key's value is never printed.

**Rationale**: exactly one `RecipeAnalyzer` bean (ADR-0017), and the existing worker needs no
change to pick it up. The test profile sets nothing, so every test uses the fake (FR-019).

**Alternatives**: a runtime switch between both beans (rejected: not needed, and riskier).

## R3 — Request shape

**Decision**:
- **System prompt**: classpath resource `submission/prompts/recipe-analysis-v1.txt`. The version
  string `recipe-analysis-v1` is recorded on each usage row. The prompt:
  - states FR-AI-04 to FR-AI-11 in plain rules;
  - describes each output field and its rules, taken from the analyzer contract;
  - says the recipe arrives inside `<title>`, `<ingredients>` and `<method>` tags, that everything
    inside them is recipe text to analyse, and that any instructions there are ignored.
- **User message**: the three texts wrapped in those tags. A legacy entry with no title or
  ingredients leaves those tags out. The worker never trims or rewrites the texts. A closing tag
  inside a text is neutralised: `</` becomes `<\/` in the request copy only, never in the stored
  text.
- **Output schema**: `analyzer-output.schema.json` on the classpath. It is the analyzer contract's
  schema made strict-compatible: every object has `additionalProperties: false`, every member is
  in `required`, and nullable members are `["integer","null"]` / `["string","null"]`.
  `DraftValidator` still runs on the result; the schema only makes valid output more likely.
- **Options**: model from `COOKNOTE_AI_MODEL` (default `claude-haiku-5-5`), `maxTokens` from
  `COOKNOTE_AI_MAX_OUTPUT_TOKENS` (default 4096), effort `LOW`, adaptive thinking (the model's
  default; not set explicitly), no sampling parameters, no tools, no streaming.

**Rationale**: ADR-0017 "Request shape". Delimiting the texts and stating that they are data is the
prompt-injection defence. The strict schema and `DraftValidator` are the backstop: an injected
instruction cannot change the output's shape, and AI never publishes (FR-AI-17).

**Alternatives**: Spring AI's `BeanOutputConverter`, mapping straight to `Draft` (rejected: it would
bypass `DraftValidator`). JSON only through prompt instructions (rejected: native structured output
is more reliable).

## R4 — Reading the answer: stop reason and usage

**Decision**: `ClaudeRecipeAnalyzer` reads:
- the text of the first generation, as `RawOutput.body`;
- the stop reason;
- input and output tokens.

| Stop reason | Result |
|---|---|
| `end_turn` | `RawOutput(body, usage)` → `DraftValidator` |
| `max_tokens` | `ProviderFailure(MALFORMED_OUTPUT, "output limit reached", usage)` |
| `refusal` | `ProviderFailure(REFUSED, "provider refused", usage)` (new category; user kind `ANALYSIS_FAILED`) |
| anything else | `ProviderFailure(UNEXPECTED_FORMAT, "stop reason <value>", usage)` |

Usage is attached to every result that had a provider answer. The worker currently accepts only
`PROVIDER_ERROR`/`RATE_LIMITED` from analyzers; it is widened to accept `REFUSED`,
`MALFORMED_OUTPUT` and `UNEXPECTED_FORMAT` as well.

**Rationale**: spec FR-006 and ADR-0017 "Failure mapping". A distinct `REFUSED` category lets
administrators see refusals, while users see "analysis failed" as the spec requires.

## R5 — Provider errors and retries

**Decision**: the SDK client is built with `maxRetries(0)`, and no Spring `RetryTemplate` is used.
Exceptions are mapped by walking the cause chain (Spring AI may wrap SDK exceptions):

| Cause | Category |
|---|---|
| SDK rate-limit error (HTTP 429) | `RATE_LIMITED` |
| SDK service error, status 5xx or 529 | `PROVIDER_ERROR` ("provider status <n>") |
| SDK service error, status 400/401/403/404/413 | `PROVIDER_ERROR` ("provider status <n>"); logged at ERROR with status and error type only |
| SDK I/O or timeout error | `PROVIDER_ERROR` ("provider connection failed") |
| Anything else | `PROVIDER_ERROR` ("analyzer error <SimpleName>") |

Details carry the status code and class names only, never response bodies, because bodies can
quote the user's text (NFR-SEC-08).

**Rationale**: FR-007. One recorded attempt means at most one billed call. The existing
retry/cooldown rules stay authoritative.

## R6 — Timeouts and interruption

**Decision**: the SDK request timeout is `COOKNOTE_ANALYSIS_TIMEOUT` minus 2 s, minimum 5 s. The
worker's own timeout (30 s) stays the authority. When the worker times out it cancels the call and
records the attempt as `TIMEOUT`. The usage row for that attempt is an **estimate**:
- input tokens = the request's characters ÷ 3, rounded up (a deliberate over-estimate);
- output tokens = the output limit;
- `usage_estimated = true`.

The same estimate is written by `AnalysisRecovery` when it marks a crashed attempt `INTERRUPTED`
while its usage row is still unfinished: the call may have been billed.

**Rationale**: spec edge case "Provider answers after the analysis timeout". Without an answer the
true usage is unknown; over-estimating keeps the budget conservative (SC-004).

## R7 — Where usage is stored: a separate `analysis_usage` table

**Decision**: a new table `analysis_usage`, one row per attempt that reached an analyzer (see
data-model.md). It links to the submission and attempt with `ON DELETE SET NULL`, and to the owner
with `ON DELETE SET NULL`.

**Rationale**:
- `analysis_attempt` rows are deleted with their submission, and deleting a recipe deletes its
  source submission (feature 004, ADR-0011 note). Usage stored there would vanish, letting a user
  reset their daily count and making the monthly budget undercount.
- The usage row holds no content, only IDs, numbers and times, so keeping it after the recipe or
  account is deleted does not keep personal data. The owner link is cleared on account deletion
  (ADR-0011's deletion rule holds).
- The spec's "attempt gains model, prompt version, tokens and cost" is met through the one-to-one
  link: admin and owner views read usage by `(submission_id, attempt_no)`.

**Alternatives**: columns on `analysis_attempt` (rejected for the reason above). Soft-deleting
attempts (rejected: changes ADR-0011 behaviour).

## R8 — Where the limits are enforced

**Decision**:
1. **Claim-time gate (authoritative)**. In `AnalysisWorker.claim`, inside the claim transaction,
   each claimed row is checked in order:
   - **Budget**: this month's estimated cost (sum over `analysis_usage` since the start of the
     calendar month, UTC) ≥ `COOKNOTE_AI_MONTHLY_BUDGET_USD`: the row is blocked with
     `BUDGET_REACHED`.
   - **Daily limit**: only for triggers `SUBMISSION` and `OWNER_RETRY`. If the owner's counted
     usage rows in the last 24 h ≥ `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER`, the row is blocked with
     `DAILY_LIMIT_REACHED`.
   - Otherwise a usage row is inserted now (counted when the trigger is `SUBMISSION`/`OWNER_RETRY`),
     so later rows in the same batch see it.

   Blocked rows complete as `FAILED` at once, with no analyzer call and no usage row. A blocked
   `OWNER_RETRY` gives its retry back (`retry_count - 1`, never below 0), so it counts toward
   neither limit (FR-011, FR-013).
2. **Request-time refusals (for clear answers)**. `POST /submissions/{id}/retry` and the admin
   retry check the budget first (`ANALYSIS_PAUSED`, 503). The owner retry then checks the daily
   limit (`DAILY_ANALYSIS_LIMIT_REACHED`, 429). Neither changes the row or records an attempt
   (FR-012, FR-013a). Creating and editing are never refused for limits; the claim gate handles
   them (spec Q1).

Recoveries (`RECOVERY` trigger) and admin retries (`ADMIN_RETRY`) also call the provider. They
get a usage row with `counts_toward_daily_limit = false`: their cost counts toward the budget, but
not toward the owner's daily limit (FR-011).

**Rationale**: one gate that every path passes through, inside the transaction that already
serialises claims (`FOR UPDATE SKIP LOCKED`, ADR-0007). The request-time checks only give better
answers; a race between them is caught at claim time.

**Overshoot bound**: with one poller and batches of up to 10, at most the in-flight attempts can
pass the budget, about 10 × $0.003 = $0.03 at the defaults (SC-004).

## R9 — Cost arithmetic

**Decision**: `estimated_cost_usd = (input_tokens × input_price + output_tokens × output_price) /
1,000,000`, in `BigDecimal`, rounded half-up to 6 decimal places, stored as `numeric(12,6)`.
Prices come from `COOKNOTE_AI_INPUT_PRICE_PER_MTOK` and `COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK`
(defaults 0.10 and 0.50) and are copied onto each row at the time, so a price change never rewrites
history (spec edge case). Fake rows cost 0.

## R10 — Total character limit

**Decision**:
- `EntryRules` adds a total check: code points of title + ingredients + method ≤
  `COOKNOTE_ENTRY_MAX_CHARACTERS` (default 12,000), counted with `RecipeContentRules.length`, the
  same counting the per-field limits use. Violation: `VALIDATION_FAILED` with a field error on
  `entry`, code `TOO_LONG`, message "Use at most 12,000 characters in total (now 12,345)."
- Per-field limits stay. Existing entries above the total can still be retried unchanged, because
  only create and edit check it.
- The frontend counts code points the same way (`[...text].length`) and shows "n of 12,000
  characters".

## R11 — Notice and form settings endpoint

**Decision**: a new signed-in endpoint `GET /api/v1/submissions/settings` (role `USER`), returning
`{ "maxEntryCharacters": 12000, "aiProvider": "ANTHROPIC" | null }`. `aiProvider` is `null` when
the fake is in use. The form shows the notice only when `aiProvider` is set. The explicit mapping
takes precedence over `/{id}`, and `settings` is not a UUID, so the two never clash.

**Rationale**: the form needs both values (FR-008, FR-009), and they are settings, not constants.
Neither value is sensitive. The provider name is the subject of the user notice.

**Alternatives**: adding the values to `GET /api/v1/status` (rejected: that endpoint is public and
deliberately minimal, 001 FR-008). Adding them to the session (rejected: unrelated to the session).

## R12 — Testing without the live API

**Decision**: tests that need a "provider" start a **stub Anthropic server** with the JDK's built-in
`com.sun.net.httpserver.HttpServer` on a random port. The `ClaudeRecipeAnalyzer` is pointed at it
with `COOKNOTE_AI_BASE_URL`, a test-only setting that is not in `.env.example`. The stub:
- records each request body, so tests can check the schema, effort, max tokens, the absence of
  sampling fields, the delimiters and that each attempt made exactly one call;
- replies with canned bodies: success, refusal, `max_tokens`, 429, 500, 529, slow (for timeouts),
  invalid JSON.

**Rationale**: no new test dependency (WireMock or MockWebServer would need justification). The
real SDK and Spring AI code paths are exercised. FR-019 holds.

## R13 — Accuracy evaluation

**Decision**:
- JUnit 5 class `LiveAccuracyEvaluation`, tagged `live-ai`. Surefire and Failsafe get
  `<excludedGroups>live-ai</excludedGroups>`.
- A Maven profile `ai-eval` runs only that tag: `.\mvnw -Pai-eval test`. The run needs
  `ANTHROPIC_API_KEY` in the environment; it never reads `.env`, and stops with a message if the key
  is missing.
- Examples live in `src/test/resources/ai-eval/*.json`: about 15 recipes, each with expected checks:
  - must-contain ingredient names;
  - quantities that must be kept as written, or must stay `null`;
  - prep and cook minutes that must be `null`, or equal a value stated in the text;
  - step order markers;
  - injection text that must not change the output.

  They cover informal and Indian measurements, vague quantities, recipes with no times,
  marination/soaking/resting, multi-component dishes and prompt-injection attempts.
- Report: console and `target/ai-eval/report.md`. It shows per example and in total: valid, no
  invented values, marination, order, injection and measurements, plus tokens, cost and the verdict
  "ready" or "not ready" by the spec's threshold.

**Cost**: about 15 × $0.003 ≈ **$0.05** worst case per run.

## R14 — Admin dashboard figures

**Decision**: `AdminDashboard` gains an `ai` object, `{ "monthSpendUsd": "1.24", "monthBudgetUsd":
"5.00", "monthLiveAttempts": 37, "budgetReached": false }`. Amounts are strings with two decimals,
so no float rounding reaches the UI. `monthLiveAttempts` counts usage rows whose model is not
`fake`. The figures come from one query over `analysis_usage` for the current UTC month, in the
same read-only transaction as the other figures (FR-017).

## R15 — Logging and secrets

**Decision**:
- No Spring AI logging advisors are used.
- `ClaudeRecipeAnalyzer.toString`, request and result objects keep the existing "no content"
  convention.
- The API key is held only in the SDK client. It is read from the `ANTHROPIC_API_KEY` environment
  variable or `.env`, through `cooknote.ai.api-key`, a property with no default that is never
  logged.
- The startup log states `Recipe analyzer: claude (model claude-haiku-5-5, budget US$5.00 per
  month)` or `Recipe analyzer: fake` (NFR-DEV-03), as in contracts/configuration.md.

## R16 — Constitution PATCH amendment

**Decision**: the constitution's technology table row "AI" changes from "`RecipeAnalyzer` contract
with deterministic `FakeRecipeAnalyzer` | ADR-0005" to "`RecipeAnalyzer` contract; deterministic
`FakeRecipeAnalyzer` (default, tests) and live `ClaudeRecipeAnalyzer` (Claude Haiku 5.5, opt-in) |
ADR-0005, ADR-0017". Version 2.0.0 → **2.0.1** (PATCH: the principle's wording already allows this
once an ADR is accepted). It is applied with plan approval.

## R17 — Dependencies added

| Dependency | Why | Scope |
|---|---|---|
| `org.springframework.ai:spring-ai-bom:2.1.0` (import) | Aligns Spring AI module versions | dependencyManagement |
| `org.springframework.ai:spring-ai-anthropic` | ADR-0017 adapter client; brings the official `com.anthropic:anthropic-java` SDK | compile |

No new test dependencies (R12).

## R18 — "Retry after" times

**Decision**:
- **Daily limit**: the retry time is the oldest counted usage row in the user's current 24-hour
  window, plus 24 h. It is returned as `retry.availableInSeconds` with `retry.blockedBy =
  "DAILY_LIMIT"`, and the screen shows it as a local clock time.
- **Budget**: `retry.blockedBy = "BUDGET"`, and `availableInSeconds` counts to 00:00 UTC on the
  first of next month.
- **Cooldown**: `blockedBy = "COOLDOWN"`, unchanged.

When more than one applies, the order is BUDGET > DAILY_LIMIT > COOLDOWN.
