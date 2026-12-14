# ADR-0019: Remove the fake analyzer; analysis needs a configured model

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Project owner

## Context

ADR-0005 introduced a deterministic `FakeRecipeAnalyzer`. At the time no provider was approved, and
the fake was the default and the only analyzer in tests. ADR-0017 and ADR-0018 then added a live
analyzer over any Spring AI chat model, chosen in `.env`.

The fake now:
- produces recipes that no real model made;
- keeps a second set of extraction rules (word lists) that must be maintained;
- hides the live analyzer's mapping and validation paths from most integration tests.

The owner wants it gone (feature 014): recipes are analysed by a configured model or not at all.

## Decision

- The fake analyzer, its failure simulation, its word lists and their settings are removed from the
  application.
- **Not configured is the default.** With `COOKNOTE_ANALYZER` empty, the app starts, accepts entries
  and keeps them waiting (`PENDING_ANALYSIS`). No attempt is made, no limit is used, and nothing is
  marked failed.
  - Retries are refused with `ANALYSIS_NOT_CONFIGURED`.
  - Users and administrators are told that analysis is not set up.
  - Waiting entries are analysed after the owner configures a provider and restarts.
- The old value `fake` is accepted and means not configured, with a warning.
- **Tests use simulated providers only:**
  - Integration tests: an OpenAI-compatible stub in the test JVM, with rule-based answers and
    `#sim:` failure lines.
  - End-to-end tests: an equivalent local Node server, started by `start-local.ps1 -Simulated`.
  - Both follow one written contract (`specs/014-remove-fake-analyzer/contracts/simulated-provider.md`)
    and are never part of the application.
- The `RecipeAnalyzer` contract (ADR-0005), the validation, and the rules for switching a provider on
  (ADR-0018) are unchanged.

## Consequences

- No recipe in the app is produced without a real model.
- Every integration test now runs through the live analyzer code, its failure mapping and
  `DraftValidator`.
- A fresh clone analyses nothing until a provider is configured. A local model (Ollama, LM Studio)
  keeps the app offline and free.
- Running the end-to-end tests needs the `-Simulated` start, and the run refuses to start without it.
- The `-once` failure lines work by request body rather than attempt number, so tests that use them
  make their texts unique.
- Constitution V (to 3.0.0), FR-AI-19, FR-AI-20, FR-AI-27 (new), FR-ADM-03, NFR-DEV-01 and
  `CLAUDE.md` are amended. ADR-0005 and ADR-0018 get notes.

## Alternatives considered

- **Keep the fake as a test-only `RecipeAnalyzer`**: rejected. It is still the fake, and it would
  keep bypassing the live analyzer in tests.
- **Fail startup when no provider is configured**: rejected. Accounts, recipes, Explore and the rest
  of the app do not need AI, and entries can wait.
- **Fail entries while not configured**: rejected. It would use up retries and show errors for a
  setup gap the cook cannot fix.
