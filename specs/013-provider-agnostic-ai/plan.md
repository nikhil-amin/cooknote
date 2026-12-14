# Implementation Plan: Provider-Agnostic AI Analysis

**Branch**: `013-provider-agnostic-ai` | **Date**: 2026-12-14 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/013-provider-agnostic-ai/spec.md` (approved 2026-12-14;
revised the same day by the owner: switching model is done in `.env` only; the owner uses Groq, so
the OpenAI-compatible starter is included; optional prices; default effort)

## Summary

Replace the Anthropic-specific `ClaudeRecipeAnalyzer` with one provider-neutral
`ChatModelRecipeAnalyzer` that talks only to Spring AI's `ChatModel` abstraction.

- Every provider comes in as a Spring AI **starter**. CookNote includes two:
  - the **OpenAI-compatible** starter (new), which covers Groq (the owner's provider), OpenRouter,
    OpenAI, and Ollama or LM Studio on the PC;
  - **Anthropic**'s, whose current module is swapped for the starter of the same library.
- Switching model is done in `.env` only: `COOKNOTE_ANALYZER` (the provider, fed to Spring AI's
  selector `spring.ai.model.chat`), `COOKNOTE_AI_MODEL`, `COOKNOTE_AI_BASE_URL` and
  `COOKNOTE_AI_API_KEY`. `fake` switches every provider off.
- A small `AnalyzerDefaults` environment post-processor passes these to the chosen provider's
  `spring.ai.<id>.*` properties at the lowest precedence. It also adds no retries, the timeout and
  non-chat models off, and maps `claude` to `anthropic`.
- Whether the model is local, and the name shown in the notice, are worked out from the base URL
  unless set.
- The analyzer adds only the output schema per call. It maps failures by HTTP status, IO kind and
  Spring AI's finish-reason category.
- Usage rows gain `provider` (V14).
- The notice names the provider (default from its ID) or says the text stays local.
- Prices are optional; zero prices for a hosted provider log a warning.
- The owner's evaluation boots the same configuration.

## Technical Context

**Language/Version**: Java 25, TypeScript/React/Vite; unchanged.

**Primary Dependencies**: Spring Boot 4.2.0 and Spring AI 2.1.0, unchanged.
- **New**: `spring-ai-starter-model-openai`, which brings `openai-java-core` 4.101.0: the owner's Groq,
  and every OpenAI-compatible service, through `.env` only.
- `spring-ai-anthropic` → `spring-ai-starter-model-anthropic`, the same library plus its
  auto-configuration.

See research R1 and R12. No frontend changes.

**Storage**: PostgreSQL 18. `V14__provider_agnostic_ai.sql` adds `analysis_usage.provider` with a
backfill ([data-model.md](data-model.md)).

**Testing**: JUnit 5, Mockito, Spring Boot Test and Testcontainers.
- The OpenAI-compatible path (Groq): a new `StubOpenAiServer`.
- Anthropic: the existing `StubAnthropicServer`, through the starter.
- A Mockito `ChatModel` under a made-up provider ID stands in for any provider the owner adds.
- Vitest for the notice, and the Playwright regression with the fake.

**Target Platform**: local Windows 11 (ADR-0004). A hosted provider is reached only when the owner
switches it on.

**Project Type**: web application (`backend/`, `frontend/`).

**Performance Goals**: unchanged; slow local models need a higher `COOKNOTE_ANALYSIS_TIMEOUT`.

**Constraints**:
- no provider types in CookNote code;
- no live calls in tests;
- no key in any message or log;
- one provider call per attempt;
- an `.env` from feature 012 keeps working.

**Scale/Scope**: about 10 backend classes, 1 migration, 1 frontend component, tests and docs.

## Plan-time check (T001, before any other task)

Confirm against the Spring AI 2.1.0 jars or with a throwaway test, and record the results in
research.md:

1. With `spring.ai.model.chat=fake`, the Anthropic starter creates no `ChatModel` and needs no key.
2. A property source added by an `EnvironmentPostProcessor` with lowest precedence is seen by the
   Spring AI auto-configuration, and the owner's yaml overrides it (R2).
3. The IDs and property prefixes of the chat starters in the 2.1.0 BOM, for `AnalyzerDefaults` and
   the name table (R2, R8).
4. How `getFinishReasonCategory()` classifies Anthropic `end_turn`, `max_tokens` and `refusal` (R6).
5. `AnthropicServiceException` exposes a public `int statusCode()` (R6).
6. Without a key, the Anthropic auto-configuration fails at startup, or the first call fails with
   401. Either way CookNote's own key check comes first (R8).
7. The form of `spring.ai.openai.base-url` for an OpenAI-compatible server: with or without `/v1`,
   for example `https://api.groq.com/openai` versus `https://api.groq.com/openai/v1`. Read it from the
   `spring-ai-openai` 2.1.0 client code; no call is made. The quickstart's Groq example is fixed
   accordingly.

## Constitution Check

*GATE: checked before Phase 0 and again after Phase 1, against constitution 2.1.0.*

| Principle | Check | Result |
|---|---|---|
| I. Mandatory stack | Java/Spring Boot, React and PostgreSQL unchanged; Spring AI already in use | Pass |
| II. Scope discipline | Traces to FR-AI-19, -20, -25, -26, FR-ADM-03 and NFR-DEV-01 as approved. No §8 item. The new starter, the starter swap and the column are justified below | Pass |
| III. Tests mandatory | Unit (generic mapping, defaults, settings), integration (selection, Anthropic stub, usage, settings endpoint), component (notice). The live evaluation is extra and owner-run | Pass |
| IV. Security and privacy | Keys only from the environment, never logged; startup errors name the setting, not the value; only the three texts are sent; the provider name is shown as text | Pass |
| V. Trustworthy AI | Business logic still depends only on `RecipeAnalyzer`; every answer goes through `DraftValidator`; live calls only under ADR-0018; the fake is the default and the only analyzer in tests | Pass |
| VI. Data integrity | One migration (V14) with backfill and check constraint | Pass |
| VII. Local-first | Fake by default; a local model stays offline; a hosted one is opt-in | Pass |
| VIII. Decisions and gates | ADR-0018 accepted and amended with the owner's simplification; constitution 2.1.0; requirements changes applied in the first tasks | Pass |

**Post-design re-check (after Phase 1)**: still passes.
- **Cost risk accepted by the owner**: prices are optional, so the budget limits spending only when
  prices are set. This is visible in a startup warning and recorded on ADR-0018.
- **The one place that names provider IDs as strings**: `AnalyzerDefaults` (the alias and the prefix
  table) and the display-name table. These are data, not provider types.

## Project Structure

### Documentation (this feature)

```text
specs/013-provider-agnostic-ai/
├── spec.md
├── plan.md              # this file
├── research.md          # R1–R12
├── data-model.md        # analysis_usage.provider
├── quickstart.md
├── contracts/
│   ├── configuration.md
│   ├── analyzer-contract.md
│   ├── submissions-api.md
│   └── ui-screens.md
├── checklists/requirements.md
└── tasks.md             # /speckit-tasks
```

### Source Code (repository root)

```text
backend/
├── pom.xml                                   # + spring-ai-starter-model-openai; spring-ai-anthropic → its starter
└── src/
    ├── main/java/com/nikhilamin/cooknote/
    │   ├── submission/
    │   │   ├── AnalysisWorker.java           # store AnalyzerInfo.provider
    │   │   ├── SubmissionController.java     # settings: aiProvider (name) + aiLocal
    │   │   ├── dto/SubmissionSettingsResponse.java
    │   │   ├── usage/AnalysisUsageRepository.java   # provider column
    │   │   └── analysis/
    │   │       ├── AiProperties.java         # provider read from spring.ai.model.chat; local, providerName, optional prices, nativeSchema; key check; zero-price warning
    │   │       ├── AnalyzerInfo.java         # + provider
    │   │       ├── AnalyzerDefaults.java     # NEW EnvironmentPostProcessor (R2)
    │   │       ├── ChatModelAnalyzerConfiguration.java   # NEW; replaces ClaudeAnalyzerConfiguration
    │   │       ├── ChatModelRecipeAnalyzer.java          # NEW; replaces ClaudeRecipeAnalyzer
    │   │       ├── ProviderFailures.java     # NEW: generic exception and finish-reason mapping (R6)
    │   │       ├── ClaudeAnalyzerConfiguration.java      # DELETED
    │   │       └── ClaudeRecipeAnalyzer.java             # DELETED
    │   └── admin/AdminQueryRepository.java   # live attempts: provider <> 'fake'
    ├── main/resources/
    │   ├── application.yaml                  # spring.ai.model.chat + Anthropic wiring (contracts/configuration.md)
    │   ├── META-INF/spring.factories         # registers AnalyzerDefaults
    │   └── db/migration/V14__provider_agnostic_ai.sql   # NEW
    └── test/java/com/nikhilamin/cooknote/submission/
        ├── analysis/StubOpenAiServer.java    # NEW
        ├── analysis/ChatModelRecipeAnalyzerTest.java    # replaces ClaudeRecipeAnalyzerTest (OpenAI and Anthropic stubs)
        ├── analysis/ProviderFailuresTest.java           # NEW: mocked ChatModel, generic paths
        ├── analysis/AnalyzerDefaultsTest.java           # NEW
        ├── analysis/AiPropertiesTest.java, AnalyzerSelectionIT.java   # extended
        ├── analysis/eval/LiveAccuracyEvaluation.java    # boots the configured provider (R11)
        ├── LiveAnalysisFlowIT.java, SubmissionSettingsIT.java, usage/AnalysisUsageIT.java   # extended

frontend/src/features/submissions/
├── submissionsApi.ts                         # aiProvider: string | null; aiLocal: boolean
├── RecipeEntryForm.tsx                       # hosted / local notice
└── RecipeEntryForm.test.tsx, InReviewPage.test.tsx

docs/      requirements.md, adr/0005 (note), adr/0018 (T001 results)
root       .env.example, CLAUDE.md, specs/001-project-foundation/contracts/configuration.md
```

**Structure Decision**: the existing web-application layout. Backend changes stay in the
`submission` capability, plus one admin query.

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| `spring-ai-starter-model-openai` | The owner's provider (Groq) and every OpenAI-compatible service, hosted or local, switchable in `.env` only (R1) | Without it, Groq and local models need a `pom.xml` change |
| Anthropic module → its starter | Auto-configuration and `spring.ai.model.chat` (R1) | Keeping the plain module means CookNote code builds the Anthropic client |
| `AnalyzerDefaults` (EnvironmentPostProcessor) | The same four `.env` settings work for any provider; CookNote still guarantees no retries and the timeout, and keeps `claude` working (R2) | Provider-specific `SPRING_AI_<ID>_*` variables would differ per provider and break "minimal changes in `.env`" |
| `ProviderFailures` with a reflective `statusCode()` lookup | The status of any provider's error without naming its type (R6) | Per-provider mappers name provider types (ADR-0018) |
| `analysis_usage.provider` | Usage records must name the provider (FR-012); "live" must not depend on the model name | Guessing the provider from the model name is unreliable |
