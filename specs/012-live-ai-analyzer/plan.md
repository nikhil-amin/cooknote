# Implementation Plan: Live Recipe Analysis with Claude Haiku 5.5

**Branch**: `012-live-ai-analyzer` | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/012-live-ai-analyzer/spec.md`

## Summary

Add a second implementation of the existing `RecipeAnalyzer` contract, `ClaudeRecipeAnalyzer`. It
sends the entry's title, ingredients and method to Claude Haiku 5.5 through Spring AI 2.1.0's
Anthropic module, which is built on the official Anthropic Java SDK. It asks for native structured
output, effort `low`, at most 4,096 output tokens, no sampling parameters and no retries, and hands
the raw JSON to the unchanged `DraftValidator`. `COOKNOTE_ANALYZER` chooses the analyzer; the fake
stays the default and the only one used in tests.

Every attempt that reaches an analyzer gets a row in a new `analysis_usage` table: model, prompt
version, tokens, prices and estimated cost. That table survives recipe and account deletion, so
the limits can't be reset by deleting things. The worker's claim transaction becomes the single
gate for the monthly budget and the per-user daily limit; blocked attempts fail at once without a
provider call and give back their retry. Owner and admin retries are refused up front with clear
answers. Entries get a 12,000-character total. The entry form shows a character count and, when
the live analyzer is on, an Anthropic notice. The admin dashboard gains this month's AI spend,
budget, attempts and a "budget reached" state. An owner-run `live-ai` evaluation (Maven profile
`ai-eval`) reports accuracy against the spec's threshold.

## Technical Context

**Language/Version**: Java 25 (backend), TypeScript with React and Vite (frontend), unchanged.

**Primary Dependencies**: Spring Boot 4.2.0 (unchanged). **New**: Spring AI 2.1.0 BOM and
`org.springframework.ai:spring-ai-anthropic`, which brings `com.anthropic:anthropic-java`
(research R1, R17). No new frontend or test dependencies.

**Storage**: PostgreSQL 18 through Flyway. Migration `V13__live_ai_analyzer.sql` adds the
`analysis_usage` table and widens two failure-category checks ([data-model.md](data-model.md)).

**Testing**: JUnit 5, Mockito, Spring Boot Test, Testcontainers. A stub Anthropic HTTP server built
on the JDK's `HttpServer` (research R12). Vitest and Testing Library, Playwright. The evaluation is
tagged `live-ai` and excluded by default (R13).

**Target Platform**: local Windows 11 development (ADR-0004). The Anthropic API is reached only
when `COOKNOTE_ANALYZER=claude` (ADR-0004 note).

**Project Type**: web application (`backend/` and `frontend/`).

**Performance Goals**: SC-001: a typical recipe is saved within 30 s in ≥ 95% of attempts while the
provider is up. The limit checks add two indexed queries per claim.

**Constraints**:
- no live calls from automated tests (FR-019);
- no recipe text in logs or usage rows (FR-016);
- budget overshoot bounded by in-flight attempts, about US$0.03 (SC-004);
- the analysis timeout of 30 s is unchanged.

**Scale/Scope**: one poller, batches of up to 10; a single-owner hobby budget (US$5 a month). About
15 evaluation examples.

## Constitution Check

*GATE: checked before Phase 0 and again after Phase 1.*

| Principle | Check | Result |
|---|---|---|
| I. Mandatory stack | Java/Spring Boot, React, PostgreSQL unchanged. Spring AI is a Spring library added with ADR-0017 | Pass |
| II. Scope discipline | Traces to FR-AI-19 to FR-AI-25, FR-ADM-03 (owner-approved 2026-12-13). §8 "complex analytics dashboards" avoided: three plain figures, current month only | Pass |
| III. Tests mandatory | Unit, integration (Testcontainers), stub-provider, component and e2e regression. The live evaluation is extra, owner-run | Pass |
| IV. Security and privacy | Key only from env/`.env`, never logged; only the three texts sent; usage rows hold no content and lose the owner link on account deletion; users told (FR-008) | Pass |
| V. Trustworthy AI | Text stored before analysis and never changed. Business logic depends only on `RecipeAnalyzer`. Every result goes through `DraftValidator`. Async through PostgreSQL jobs. Live calls only after ADR-0017 was accepted. Never publishes | Pass |
| VI. Data integrity | Flyway V13 only; FKs with `SET NULL`; limits decided inside the claim transaction (row locks, ADR-0007); retry refusals change nothing | Pass |
| VII. Local-first | Runs and tests fully offline with the default fake; the external call is opt-in (ADR-0004 note, NFR-DEV-01 amended) | Pass |
| VIII. Decisions and gates | ADR-0017 accepted; requirements amended with approval; constitution PATCH (below) applied with this plan's approval | Pass |

**Constitution amendment (PATCH 2.0.0 → 2.0.1, research R16)**: technology table row "AI" reads
"`RecipeAnalyzer` contract; deterministic `FakeRecipeAnalyzer` (default, tests) and live
`ClaudeRecipeAnalyzer` (Claude Haiku 5.5, opt-in) | ADR-0005, ADR-0017". No principle changes.

**Post-design re-check (after Phase 1)**: still passes. The design added the `analysis_usage`
table (VI: FKs and indexes), a new signed-in endpoint (IV: role `USER`) and new error codes
(ADR-0014 problem details). No violations. Principle II requires the new dependency, table and
package to be justified; that is done in Complexity Tracking below.

## Project Structure

### Documentation (this feature)

```text
specs/012-live-ai-analyzer/
├── spec.md
├── plan.md              # this file
├── research.md          # R1–R18
├── data-model.md        # analysis_usage, failure categories, AnalyzerResult
├── quickstart.md
├── contracts/
│   ├── analyzer-contract.md
│   ├── submissions-api.md
│   ├── admin-api.md
│   ├── configuration.md
│   └── ui-screens.md
├── checklists/requirements.md
└── tasks.md             # /speckit-tasks
```

### Source Code (repository root)

```text
backend/
├── pom.xml                                   # Spring AI BOM + spring-ai-anthropic; live-ai excluded; ai-eval profile
└── src/
    ├── main/java/com/nikhilamin/cooknote/
    │   ├── submission/
    │   │   ├── AnalysisWorker.java           # claim gate (budget, daily), usage rows, widened categories
    │   │   ├── AnalysisRecovery.java         # estimate usage for crashed attempts
    │   │   ├── SubmissionService.java        # retry refusals, settings, retry state blockedBy
    │   │   ├── SubmissionController.java     # GET /submissions/settings
    │   │   ├── SubmissionErrors.java         # ANALYSIS_PAUSED, DAILY_ANALYSIS_LIMIT_REACHED
    │   │   ├── EntryRules.java               # total character limit
    │   │   ├── RetryPolicy.java              # blockedBy precedence
    │   │   ├── usage/                        # NEW: AnalysisUsageRepository, AiLimits (budget/daily queries), CostCalculator
    │   │   └── analysis/
    │   │       ├── RecipeAnalyzer.java       # + info()
    │   │       ├── AnalyzerResult.java       # + Usage
    │   │       ├── AnalyzerInfo.java, Usage.java          # NEW
    │   │       ├── FailureCategory.java      # + REFUSED, BUDGET_REACHED, DAILY_LIMIT_REACHED
    │   │       ├── FakeRecipeAnalyzer.java   # conditional on analyzer=fake; info(); zero usage
    │   │       ├── AiProperties.java         # NEW: cooknote.ai.* settings and validation
    │   │       ├── ClaudeAnalyzerConfiguration.java       # NEW: builds AnthropicChatModel when analyzer=claude
    │   │       └── ClaudeRecipeAnalyzer.java # NEW
    │   └── admin/
    │       ├── AdminQueryRepository.java     # dashboard ai figures
    │       ├── AdminSubmissionService.java   # admin retry budget refusal
    │       └── dto/AdminDashboard.java       # + ai
    ├── main/resources/
    │   ├── application.yaml                  # cooknote.ai.*, cooknote.entry.max-characters
    │   ├── submission/prompts/recipe-analysis-v1.txt      # NEW
    │   ├── submission/prompts/analyzer-output.schema.json # NEW
    │   └── db/migration/V13__live_ai_analyzer.sql         # NEW
    └── test/
        ├── java/.../submission/analysis/StubAnthropicServer.java      # NEW (JDK HttpServer)
        ├── java/.../submission/analysis/ClaudeRecipeAnalyzerTest.java # NEW
        ├── java/.../submission/*IT.java      # limits, usage, settings, retry refusals
        ├── java/.../admin/*IT.java           # dashboard figures, admin retry refusal
        ├── java/.../submission/analysis/LiveAccuracyEvaluation.java   # NEW, @Tag("live-ai")
        └── resources/ai-eval/*.json          # NEW evaluation examples

frontend/src/
├── features/submissions/
│   ├── submissionsApi.ts                     # settings call, new failure kinds, blockedBy, new errors
│   ├── RecipeEntryForm.tsx                   # character count, AI notice
│   ├── InReviewPage.tsx, RetryCountdown.tsx  # daily-limit and budget messages
│   └── *.test.tsx                            # updated and new tests
└── features/admin/AdminDashboardPage.tsx     # AI usage group (+ test)

.env.example, specs/001-project-foundation/contracts/configuration.md   # new settings
.specify/memory/constitution.md               # PATCH 2.0.1
CLAUDE.md                                     # Current state entry for 012, commands (ai-eval)
docs/adr/0017-…                               # notes: plan-time check result
```

**Structure Decision**: the existing web-app layout. All AI code stays in `submission.analysis`
(ADR-0017: no other package refers to Spring AI or Anthropic types). Usage accounting gets a small
`submission.usage` package because the worker, the retry paths and the admin dashboard share it.

## Implementation order (for /speckit-tasks)

1. **T-spike**, the plan-time check from research R1: add the dependencies, build
   `ClaudeRecipeAnalyzer` against the stub server, and assert:
   - the request JSON contains the output format and effort;
   - it contains no sampling fields;
   - the stop reason and usage are readable.

   If this fails: stop and ask the owner about the Anthropic Java SDK fallback.
2. Migration V13, `FailureCategory`, `AnalyzerResult`/`Usage`/`info()`, and the fake updated (all
   existing tests green).
3. Usage rows and cost in the worker and recovery; the claim gate; retry give-back.
4. Retry refusals, `blockedBy`, the settings endpoint, the total character limit.
5. Admin dashboard figures and the admin retry refusal.
6. Frontend: settings, count, notice, messages, dashboard.
7. Evaluation harness, examples and the `ai-eval` profile.
8. Docs: `.env.example`, configuration contract, constitution PATCH, CLAUDE.md, ADR-0017 note.

## Decisions for owner review

1. **Spring AI 2.1.0, model module only (no starter)**, built by our own configuration. The app
   needs no key with the fake, and there is no auto-configuration to switch off (R1, R2).
2. **Separate `analysis_usage` table**, kept after recipe and account deletion with links cleared
   (R7). Otherwise deleting recipes would reset the daily count and shrink the month's spend.
3. **Limits enforced at claim time**, with up-front refusals for Retry only. Create and edit are
   never refused for limits; that follows your answer to Q1 (R8).
4. **New failure category `REFUSED`** for provider refusals (users still see "analysis failed").
   Truncated output reuses `MALFORMED_OUTPUT` (R4).
5. **Settings endpoint `GET /api/v1/submissions/settings`** for the character limit and the notice,
   rather than the public status endpoint (R11).
6. **Stub provider on the JDK's HttpServer**, so no new test dependency (R12).
7. **Cost estimates on timeout and crash**: input = characters ÷ 3, output = the token limit,
   flagged as estimated (R6).
8. **Budget `0` pauses all analysis**, including the fake. It is the simplest emergency stop, and
   the fake never costs anything, so with any budget above 0 it is never blocked.
9. **Constitution PATCH to 2.0.1** (technology table row only).

## Complexity Tracking

No constitution violations. Additions justified under Principle II:

| Addition | Why it is needed | Simpler option rejected because |
|---|---|---|
| Spring AI 2.1.0 BOM + `spring-ai-anthropic` (brings `com.anthropic:anthropic-java`) | ADR-0017 selects it: native structured output, effort, typed errors, stop reason and usage (R1, R17) | A hand-written HTTP client would re-implement auth, error types and request shapes. The plain SDK stays the ADR's fallback (T020 gate) |
| `analysis_usage` table | Usage must survive recipe and account deletion, so the daily count and month spend can't be reset (R7) | Columns on `analysis_attempt`: deleted with the submission (004, ADR-0011 note) |
| `submission.usage` package (`AnalysisUsageRepository`, `AiLimits`, `CostCalculator`) | Shared by the worker, both retry paths and the admin dashboard (FR-011, FR-013, FR-017) | Keeping it inside `AnalysisWorker` would make `admin` depend on worker internals |
