# ADR-0018: Recipe analysis with any language model through Spring AI

- **Status:** Accepted
- **Date:** 2026-12-14 (amended the same day after the feature 013 plan: switching in `.env` only, OpenAI-compatible and
  Anthropic included, the owner uses Groq, optional prices, default effort)
- **Deciders:** Project owner
- **Supersedes:** [ADR-0017](0017-live-ai-analyzer-claude-haiku.md) (once accepted)

## Context

ADR-0017 allowed one live analyzer: Anthropic Claude Haiku 5.5, called through Spring AI. Any other
model needs a new ADR, and Constitution V forbids any live AI call that an accepted ADR has not
selected by provider, model and cost limits.

The owner has decided (2026-12-14, feature 013) that the app must work with any language model the
owner configures: a local model (for example through Ollama or LM Studio), Anthropic, OpenAI or another
provider. Changing model or provider must need only configuration, plus at most a dependency in
`pom.xml` for a provider that is not included. Spring AI stays the only way to reach a model.

Spring AI already offers one chat-model abstraction (`ChatModel`/`ChatClient`) with modules for many
providers. Many providers and local servers also accept OpenAI's request format, so one
OpenAI-compatible connection reaches OpenAI, Ollama, LM Studio, OpenRouter, Groq, Google Gemini's
compatible endpoint and others.

## Decision

### Rules instead of a named model

- No paid or live AI call is made except under the rules of this ADR. Any provider and model may be
  switched on by the owner when:
  1. the owner-run accuracy evaluation (FR-AI-25) against that provider and model meets the
     thresholds: 100% valid, zero invented ingredients, quantities or durations, every other check
     at least 90%; the report is kept with the evaluation output;
  2. its input and output prices are set if it is hosted (optional in the configuration; without
     them the app warns at startup that the budget does not limit spending);
  3. the cost limits below apply unchanged;
  4. for a hosted provider, the owner has checked its data retention and training terms and set a
     spending limit in its console where it offers one.
- The fake analyzer stays the default and the only analyzer in automated tests (FR-AI-19).

### How a model is reached

- The live analyzer depends only on Spring AI's provider-neutral chat-model abstraction. CookNote's
  own code names no provider type.
- Each provider comes in as its Spring AI **starter**. Included:
  - **OpenAI-compatible** (`spring-ai-starter-model-openai`, new). It is the owner's provider,
    **Groq**, and also OpenRouter, OpenAI, and Ollama or LM Studio on the owner's machine.
  - **Anthropic** (`spring-ai-anthropic` becomes `spring-ai-starter-model-anthropic`, the same library
    with its auto-configuration).
- Switching between these is done in `.env` only: the provider, the model, the address and the key.
  Any other provider Spring AI supports also needs its starter in `pom.xml`. No Java change.
- CookNote passes these settings to the chosen provider, and adds "no retries" and the timeout, as
  low-precedence defaults that the owner can override.
- Anthropic runs at the model's default effort. The effort `low` of ADR-0017 is dropped, so that no
  provider-specific option is needed; worst case about $0.004 instead of $0.003 per attempt.
- Exactly one live analyzer is active at a time. No fallback between providers.
- The exact settings, how a provider is selected when several modules are present, and how
  provider-specific options (structured output, effort, retries) are passed are decided in the
  feature plan.

### Unchanged from ADR-0017

Carried over as they are: the request shape (versioned prompt, the user's texts as delimited data,
the output schema, `DraftValidator` as the only judge); the failure mapping; no library retries and
one provider call per attempt; the cost limits (12,000 characters, output limit, daily attempts per
user, monthly budget in US$); usage records with no text; privacy rules (only the title, ingredients
and method are sent; the key only in `.env`; no request logging; startup never prints a key).

Changes from ADR-0017:

- A provider that cannot be held to the output schema gets the schema in its instructions only;
  validation alone decides.
- A provider that reports no token counts gets an estimate, recorded as an estimate, so the budget is
  never undercounted.
- Failures of a provider added by the owner are mapped by their general kind (temporary or permanent,
  HTTP status where known); anything unrecognised is "analyser unavailable".
- Usage records also name the provider.
- The notice on the entry form names the configured provider, or says the text is analysed on this
  server for a model the owner marks as local.

## Consequences

- The owner can try cheaper, newer or local models without code changes or a new ADR each time.
  Recipe quality depends on the chosen model; the evaluation is the gate.
- The quality gate moves from an ADR review to an owner-run evaluation. The app cannot enforce it;
  it is the owner's discipline.
- One new dependency, `spring-ai-starter-model-openai`, for the owner's Groq and every
  OpenAI-compatible service. Anthropic's module is replaced by its starter. Other providers only when
  the owner adds them.
- Provider-specific features stay out of CookNote's code; some providers will be held to the schema
  less tightly, and Anthropic loses the `low` effort setting.
- The OpenAI-compatible path gets a simulated server; Anthropic keeps its own. Providers added by the owner are covered by the
  generic mapping tests and by the owner's evaluation.
- Prices are optional, so the budget protects against cost only when the owner sets them for a
  hosted provider. The startup warning makes the gap visible.
- Follow-up changes, made with feature 013 once accepted: Constitution V amendment (2.1.0) and its
  technology table; requirements FR-AI-19, FR-AI-20, FR-AI-25, FR-ADM-03 and NFR-DEV-01 amended, new
  FR-AI-26, §9 tidy, OD-01 note; ADR-0017 marked Superseded; ADR-0005 note; `CLAUDE.md`.

## Alternatives considered

- **Amend ADR-0017 for each new provider or model.** Keeps the strictest gate but works against
  switching with minimal changes. Rejected by the owner.
- **Approve local models freely but hosted ones one ADR at a time.** Rejected as more complicated
  for little gain, since every hosted model is already gated by the evaluation and the budget.
- **A separate CookNote adapter per provider.** Uses each provider's features fully but needs code
  and tests for every provider, and a provider not on the list needs new code. Rejected in favour of
  Spring AI's common abstraction.
- **Provider SDKs or a gateway service (for example LiteLLM).** Extra code or extra infrastructure;
  the owner chose Spring AI only.

## Notes from feature 013

- 2026-12-14, checks before implementation (details in
  `specs/013-provider-agnostic-ai/research.md`, "T001 results"): the OpenAI-compatible address
  includes `/v1` (Groq: `https://api.groq.com/openai/v1`); "no retries" means
  `spring.ai.retry.max-attempts=0`; the starters' non-chat models are switched off in
  `application.yaml`, or the app cannot start without an OpenAI key.

## Note from feature 014

- 2026-12-14: the fake analyzer is removed
  ([ADR-0019](0019-remove-fake-analyzer.md)). There is no fake default and no fake in tests; the
  default is "not configured", in which entries wait. The rest of this decision is unchanged.
