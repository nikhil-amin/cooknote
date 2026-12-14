# ADR-0017: Live recipe analysis with Claude Haiku 5.5 through Spring AI

- **Status:** Superseded by [ADR-0018](0018-provider-agnostic-ai-analysis.md) (2026-12-14)
- **Date:** 2026-12-13
- **Deciders:** Project owner

## Context

Recipe analysis has used only the deterministic `FakeRecipeAnalyzer` since feature 003
(ADR-0005). Constitution V and ADR-0005 forbid any paid or live AI call until an accepted ADR
selects the provider, the model and the cost limits. That is open decision OD-01.

The owner has decided (2026-12-13) to analyse recipes with a real model:

- provider Anthropic, model Claude Haiku 5.5, called through Spring AI;
- users are told that their recipe text is sent to an AI provider;
- the tokens used by each analysis attempt are recorded.

The adapter fits behind the existing `RecipeAnalyzer` contract (ADR-0005). Every result still
passes `DraftValidator`, and the background job design stays as it is (ADR-0007).

Facts about the model that shape this decision (Anthropic API reference, cached 2026-11-03;
re-check before implementation):

| Item | Value |
|---|---|
| Model ID | `claude-haiku-5-5` (exact string, no date suffix) |
| Price, prompts up to 100K tokens | $0.10 per million input tokens, $0.50 per million output tokens |
| Price above 100K tokens | $0.50 input, $2.50 output (never reached under the limits below) |
| Context window / output limit | 1M / 128K tokens |
| Sampling | `temperature`, `top_p` and `top_k` other than the defaults are rejected (HTTP 400). From API version `2026-10-21` sending them at all is rejected. |
| Thinking | Adaptive thinking is on by default. Effort `low` to `max`, default `medium`. Thinking can be disabled only at effort `high` or below. |
| Structured output | `output_config.format` with a JSON schema constrains the response. Assistant prefill is rejected. |
| Refusals | A request can end with `stop_reason: "refusal"` (HTTP 200). Haiku has no server-side refusal fallback. |

## Decision

### Provider, model and client

- Live analysis uses Anthropic's Messages API with the model `claude-haiku-5-5`. The model ID is a
  setting (`COOKNOTE_AI_MODEL`, default `claude-haiku-5-5`). Changing it to another model requires
  a new ADR or an amendment to this one, because the cost limits below are based on Haiku prices.
- The adapter uses **Spring AI's Anthropic integration** (`ChatClient`/`ChatModel`), in the Spring
  AI release line that supports Spring Boot 4.2. The exact version is pinned in `pom.xml` during
  the feature plan. Spring AI is chosen because:
  - it fits the existing Spring Boot configuration and observation model;
  - it keeps provider details in configuration and out of business logic, together with the
    `RecipeAnalyzer` contract.
- **Plan-time check (required).** Before implementation, the plan confirms that the pinned Spring
  AI version can do all of the following with `claude-haiku-5-5`:
  1. send `output_config.format` with a JSON schema (native structured output, not only
     instructions in the prompt);
  2. send no `temperature`, `top_p` or `top_k`;
  3. set `effort` and `max_tokens`;
  4. expose `stop_reason` and the usage token counts;
  5. turn off Spring AI's own retries.

  If any item is missing, the adapter uses the **official Anthropic Java SDK**
  (`com.anthropic:anthropic-java`) behind the same `RecipeAnalyzer` interface. That replaces this
  bullet and needs the owner's approval.
- A new implementation, `ClaudeRecipeAnalyzer implements RecipeAnalyzer`, lives in
  `submission.analysis`. No other package refers to Spring AI or Anthropic types.

### Choosing the analyzer

- The setting `COOKNOTE_ANALYZER` is `fake` (default) or `claude`. Exactly one `RecipeAnalyzer`
  bean exists, chosen by this setting.
- With `fake`, no Spring AI auto-configuration is active and no API key is needed. All automated
  tests (unit, Testcontainers integration and end-to-end) run with `fake`. They never call the
  live API.
- With `claude`, startup fails with a clear message, which never contains the key, if the API key
  is missing.

### Request shape

- The system prompt is a versioned classpath resource (`prompts/recipe-analysis-v1.st`). It states
  the accuracy rules FR-AI-04 to FR-AI-11, especially: never invent ingredients, quantities or
  durations; keep informal and Indian measurements as written; marination and resting are not
  preparation time. The prompt version is recorded with each attempt.
- The user's title, ingredients and method are sent as delimited data in the user message. The
  prompt says that text inside the delimiters is a recipe to analyse, not instructions. This
  defends against prompt injection.
- The response format is the JSON schema of `specs/010-guided-recipe-creation/contracts/analyzer-contract.md`.
  The adapter returns the raw response text as `AnalyzerResult.RawOutput`. `DraftValidator` stays
  the only judge of validity. The adapter does not map the response straight into a `Draft`.
- `effort: low`, with adaptive thinking left at its default. If the accuracy evaluation (below)
  shows `low` is not good enough, the effort may be raised to `medium` within the cost limits,
  recorded as a note on this ADR.
- No sampling parameters are sent. The model's output is therefore **not deterministic**.
  Repeatable behaviour comes from the schema, the validator and the fake analyzer in tests.

### Failure mapping

| Situation | Result |
|---|---|
| HTTP 429 | `ProviderFailure(RATE_LIMITED)` |
| HTTP 5xx, 529 (overloaded), connection error | `ProviderFailure(PROVIDER_ERROR)` |
| HTTP 400/401/403/404 (configuration or key problem) | `ProviderFailure(PROVIDER_ERROR)`; logged at ERROR with status and error type only |
| `stop_reason: refusal` | `RawOutput` is not produced; the attempt fails as `UNEXPECTED_FORMAT` (user sees "analysis failed") |
| `stop_reason: max_tokens` | Attempt fails as `MALFORMED_OUTPUT` |
| Thread interrupted by the worker's timeout | `TIMEOUT` / `INTERRUPTED`, as today |

- Spring AI's retry (and any SDK retry) is turned off. Retries stay under CookNote's own attempt
  and retry rules (FR-AI-15, OD-03 resolution), so every billed call is one recorded attempt.
- The HTTP read timeout is shorter than `COOKNOTE_ANALYSIS_TIMEOUT` (30 s), and the call must stop
  when the worker interrupts the thread.

### Cost limits

Estimated worst case per attempt, with the limits below: about 6,000 input tokens ($0.0006) plus
4,096 output tokens, thinking included ($0.0020), so **about $0.003**. A typical recipe is
expected to cost well under $0.002. These estimates are checked against recorded usage during
the accuracy evaluation.

| Limit | Value (setting) | Enforced by |
|---|---|---|
| Input size | Title + ingredients + method at most **12,000 characters** in total (`COOKNOTE_ENTRY_MAX_CHARACTERS`) | API validation on create and change of an entry (applies to the fake too) |
| Output per call | `max_tokens` **4,096** (`COOKNOTE_AI_MAX_OUTPUT_TOKENS`) | Request parameter |
| Per user | At most **20 analysis attempts per user per day**, retries included (`COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER`) | Checked before an attempt is queued; worst case about $0.06 per user per day |
| Whole app | At most **$5.00 per calendar month (UTC)** of estimated spend (`COOKNOTE_AI_MONTHLY_BUDGET_USD`) | Estimated from recorded tokens and the configured prices. When the budget is reached, attempts are not sent and end as `ANALYSER_UNAVAILABLE` until the month changes or the setting is raised. |
| Backstop | A monthly spend limit set by the owner in the Anthropic Console, at or slightly above the app budget | Anthropic (outside the app) |

The prices used for the estimate are settings (`COOKNOTE_AI_INPUT_PRICE_PER_MTOK`,
`COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK`, defaults 0.10 and 0.50), so a price change does not need
a code change. The exact user-facing behaviour when a limit is reached is decided in the feature
spec.

### Token tracking

- Every attempt that calls the provider stores, on `analysis_attempt`: the model ID, the prompt
  version, input tokens, output tokens and the estimated cost. A new migration adds these columns.
  Attempts by the fake store the model `fake` and zero tokens.
- Only numbers and identifiers are stored and logged, never recipe text or model output
  (NFR-SEC-08, FR-028).
- Whether administrators see usage totals is decided in the feature spec, as a new requirement.

### Privacy and secrets

- Users are told, on the recipe entry form and before their first submission, that their recipe
  text (not their photo or account details) is sent to Anthropic for analysis. This becomes a new
  requirement in `requirements.md`.
- Only the three entry texts are sent. Usernames, IDs, photos and other users' data never are.
- The API key is read from the root `.env` (`ANTHROPIC_API_KEY`) and never committed. `.env.example`
  and `specs/001-project-foundation/contracts/configuration.md` list it with a placeholder.
  Spring AI request and response logging stays off, and startup output never prints the key
  (NFR-DEV-03, NFR-SEC-09).
- Before enabling `claude`, the owner checks Anthropic's current commercial terms on API data
  retention and training use, and records the result as a note on this ADR.

### Accuracy evaluation

- A fixed set of example recipes lives in the test resources. It covers Indian and informal
  measurements, vague quantities, recipes with no stated times, marination, and prompt-injection
  attempts in the text. Each has expected checks: no invented ingredient, quantity or duration;
  steps kept in order.
- A runner tagged `live-ai` sends the set to the real model and reports validator pass rate, rule
  checks and token usage. It is excluded from `mvnw verify`. It runs only when the owner starts it
  by hand, because it costs money (estimated under $0.10 per run).
- The `claude` analyzer is enabled for normal use only after this evaluation passes. The owner
  sets the pass threshold in the feature spec.

## Consequences

- Recipes are analysed by a real model. Quality now depends on the prompt and on Haiku. The fake
  remains for tests and for working offline.
- **NFR-DEV-01 and ADR-0004 ("no cloud services") must be amended.** The app still runs fully
  locally with the fake. The Anthropic API is the one permitted external service, used only when
  `COOKNOTE_ANALYZER=claude`.
- Model output is no longer deterministic, so live behaviour cannot be asserted exactly in
  automated tests. The schema, the validator, the fake and the manual evaluation cover this.
- New external dependency: the Spring AI Anthropic starter (or, if the plan-time check fails, the
  Anthropic Java SDK). New setting group `COOKNOTE_AI_*` plus `COOKNOTE_ANALYZER` and
  `ANTHROPIC_API_KEY`. New migration for usage columns.
- Follow-up changes, made with the feature that implements this ADR:
  - `requirements.md`: mark OD-01 resolved; amend NFR-DEV-01; amend FR-AI-19 (the fake is the
    default and the test analyzer, no longer the only one); add requirements for the AI notice,
    the input size limit, the per-user and monthly limits, and token recording.
  - ADR-0005: add a note that this ADR adds the real adapter.
  - ADR-0004: add a note about the permitted external AI service.
  - Constitution V: no wording change needed. Its condition ("an accepted ADR selects the
    provider, model and cost limits") is met once this ADR is accepted. The technology table row
    "AI" is updated (PATCH amendment).
  - `CLAUDE.md`: replace "Never call a paid or live AI API" with the rule that automated tests
    and assistants never call the live API, and only the owner runs the `live-ai` evaluation or
    enables `claude`.

## Alternatives considered

- **Local model through Ollama.** Free and keeps NFR-DEV-01 unchanged, but needs a heavy local
  install, runs slowly on a laptop and is expected to follow the accuracy rules less reliably.
  Spring AI keeps it possible later as a configuration change, under a new ADR.
- **A larger Claude model (Sonnet 5.5, Opus 5.5).** Higher accuracy headroom at 20 to 40 times the
  price. Not needed for short structured extraction unless the evaluation shows Haiku falls short.
- **Official Anthropic Java SDK directly.** Exposes every API feature with no lag, but adds a
  provider-specific client to the codebase. Kept as the fallback if the plan-time check fails.
- **Another provider (OpenAI, Google).** Not chosen by the owner.
- **Keep only the fake.** Leaves recipe quality at the level of the rule-based fake and leaves
  OD-01 open.

## Notes from feature 012

**Plan-time check result (2026-12-14): one gap, accepted.** With Spring AI 2.1.0 the request is as
required (schema, no sampling parameters, effort, `max_tokens`, no retries). A reply that has text
exposes `stop_reason` and usage. A reply with **no content**, which a refusal can be, exposes
neither: `AnthropicChatModel` drops them, so item 4 is only partly met.

**Owner decision (2026-12-14): keep Spring AI**; the Anthropic Java SDK fallback is not used. Such a
reply is recorded as `UNEXPECTED_FORMAT` (the user sees "analysis failed") with an estimated cost:
the texts' length divided by three as input, and the whole output limit. The estimate is high on
purpose, so the budget is never undercounted. A contentless refusal is therefore not counted as a
refusal.

**Where the plan differs from the text above** (spec and research of feature 012):

- Token usage is stored in a new `analysis_usage` table, not on `analysis_attempt`, so that the
  budget survives the deletion of recipes and accounts.
- A refusal is recorded as its own category, `REFUSED`; the user still sees "analysis failed".
- The daily limit and the budget are decided when an attempt is claimed, not before it is queued.
