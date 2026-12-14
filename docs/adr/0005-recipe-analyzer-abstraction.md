# ADR-0005: Recipe analyzer abstraction with deterministic fake

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

AI analysis is the only way to create a structured recipe, but no provider, model or
budget has been approved, and paid API calls are not permitted.

## Decision

- Business logic depends only on a `RecipeAnalyzer` contract: input is the original
  submission text; output is either a raw structured result or a classified failure
  (invalid output, timeout, rate limited, provider error, empty, partial).
  *Note (2026-12-10):* approved by the project owner in the AI recipe creation feature plan.
  The analyzer request also carries the attempt number, so the deterministic fake can fail on
  a first attempt and succeed on a retry (needed for critical user journey §7.7). Real
  providers ignore it. See `specs/003-ai-recipe-creation/research.md` (R5, R11) and
  `contracts/analyzer-contract.md`. The decision in this ADR is otherwise unchanged.
- The MVP ships a deterministic `FakeRecipeAnalyzer` implementing the same contract:
  - The same input always yields the same output.
  - It can be driven to produce each failure category (for tests and for manual
    exercise of retry flows).
  - It obeys the accuracy rules in the requirements (no invented ingredients,
    quantities or durations).
- All analyzer output, fake or real, passes through the same strict schema and
  business-rule validation before becoming a draft.
- No paid AI calls are made. A real provider adapter is added only after a separate,
  approved ADR selects provider, model and cost limits.
  *Note (2026-12-13):* [ADR-0017](0017-live-ai-analyzer-claude-haiku.md) (accepted) selects
  Anthropic Claude Haiku 5.5 and its cost limits and adds a live adapter behind this contract.
  The fake remains the default and the only analyzer used by automated tests. The decision in
  this ADR is otherwise unchanged.

## Consequences

- The full submission → draft → save flow is buildable and testable locally.
- Draft quality during the MVP reflects the fake, not a real model.
- Swapping in a real provider is an adapter change, not a business-logic change.

## Alternatives considered

- Local model (e.g. Ollama): heavier setup, non-deterministic; can be revisited.
- Call a real provider now: rejected (not approved; cost).

**Note (2026-12-14, feature 013):** the live analyzer behind this contract is now provider-neutral:
any Spring AI chat model, chosen by configuration
([ADR-0018](0018-provider-agnostic-ai-analysis.md)).

**Note (2026-12-14, feature 014):** the `RecipeAnalyzer` contract and the shared validation stay.
The deterministic fake analyzer is removed: recipes are analysed by a configured live analyzer or
not at all, and tests use simulated provider servers
([ADR-0019](0019-remove-fake-analyzer.md)).
