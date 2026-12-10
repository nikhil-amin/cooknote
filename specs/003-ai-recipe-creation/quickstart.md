# Quickstart Validation: AI Recipe Creation

A guide to prove the feature works end to end. Run from the repository root in PowerShell.
Setup from the [001](../001-project-foundation/quickstart.md) and
[002](../002-accounts-auth/quickstart.md) quickstarts still applies; only differences are
listed.

## Prerequisites

- As before: JDK 25, Node.js 26, Docker Desktop running, root `.env` from `.env.example`.
- Add the new settings from [contracts/configuration.md](contracts/configuration.md) to your
  `.env` (copy them from `.env.example`). All have defaults; the one that matters locally is
  `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`, which the §7.7 end-to-end test needs.

## 1. Automated tests

```powershell
cd backend; .\mvnw verify; cd ..
cd frontend; npm run lint; npm run format:check; npm test; npm run build; cd ..
```

Expected: all pass. Backend integration tests use Testcontainers, the `test` profile (poller
off, failure simulation on) and `MutableTestClock`.

| Area | Proves | Spec |
|---|---|---|
| Fake analyzer reference tests (≥ 10 descriptions with expected drafts) | No invented ingredients, quantities or durations; measures kept as written; marination ignored; vague cooking → "Not specified"; Veg/Non-veg | SC-006, FR-010 |
| `DraftValidator` unit tests, one invalid case per stage and rule | Every schema and rule violation rejected with the right category; details never contain input values | SC-007, FR-012 |
| `RecipeContentRules`, `SubmissionStatus`, retry-policy unit tests | Limits and paths; only the allowed transitions; cooldown and limit arithmetic | FR-005, FR-016, FR-017, FR-022 |
| Submission API integration tests | Submit (incl. blank, too long, NUL), get, list paging and order, saved excluded | FR-001–FR-004, FR-020 |
| Worker integration tests | Claim with `SKIP LOCKED` by two workers claims each row once; success → `ANALYSIS_READY`; each simulated failure mode → `FAILED` with its category; timeout interrupts the call; stale result discarded by fencing | FR-006, FR-013, US4-3 |
| Recovery integration tests | Expired lease → attempt `INTERRUPTED`, back to pending; beyond the limit → `FAILED`; startup run | FR-019 |
| Retry integration tests | Cooldown refusal with `Retry-After`; accepted after moving the clock; limit; two parallel retries → one new attempt | SC-004, FR-015–FR-017 |
| Save integration tests | Edited values stored in order; notes not stored; validation; two parallel saves → one recipe; wrong status; already saved | SC-004, FR-022–FR-024 |
| Text immutability integration test | After every failure mode, retry, recovery and save the text is byte-identical; a direct SQL update of `original_text` is refused by the trigger | SC-003 |
| Ownership integration test | Every endpoint with another user's ID → 404 | SC-008 |
| Account deletion integration test (extended) | No submission, attempt, recipe, ingredient or step remains | SC-009 |
| Sensitive logging integration test (extended) | A unique marker in submitted text never appears in captured logs | SC-010 |
| CSRF and API docs integration tests (extended) | New `POST` endpoints refuse missing tokens; OpenAPI lists the endpoints | FR-027 |
| Flyway integration test | Schema at version 5; `ddl-auto=validate` passes | — |
| Component tests | Add Recipe validation and double-submit; status texts; countdown and limit; review editing, reorder, add/remove, error mapping by path; list, empty state, Load more; polling backoff | FR-007, FR-014, FR-020–FR-022, FR-031, FR-032 |

## 2. Run the application

```powershell
docker compose up -d --wait
cd backend; .\mvnw spring-boot:run          # terminal 1
cd frontend; npm run dev                    # terminal 2
```

Expected backend log: `Schema version: 5` and
`Analysis: fake analyzer, failure simulation on, timeout 30s, retry cooldown 60s, max retries 5`.

## 3. End-to-end tests (app running)

```powershell
cd frontend; npm run test:e2e
```

Expected: the 002 tests still pass, plus:

- **Journey §7.1** (`ai-recipe-journey.spec.ts`): register → Add Recipe with the FR-AI-01
  example → statuses shown → Review draft (onions "two", tomatoes "three", paneer, Veg, cooking
  "Not specified") → change the name → Save Recipe → "Recipe saved" → the submission is no
  longer in Pending AI submissions (SC-001).
- **Journey §7.7** (`ai-failure-retry.spec.ts`): text with `#fake:provider-error-once` → failed
  view with original text and countdown → after the cooldown, Retry Analysis → draft → save
  (SC-005). Takes a little over a minute because of the real 60 s cooldown.
- Keyboard-only Add Recipe and review flow, including reordering.
- axe WCAG 2.2 AA scan of Add Recipe, Pending AI submissions (empty and filled), each
  submission state and Review, at 390×844 and 1280×800, zero violations (SC-011).

## 4. Manual checks (optional)

1. Submit the FR-AI-01 example and time it: the draft appears within a few seconds (SC-002).
2. Submit `#fake:timeout` plus any text: after 30 s it fails as unavailable; the text is intact.
3. Stop the backend while a `#fake:timeout` submission is `PROCESSING`, start it again: after
   the 2-minute lease the submission is analysed again automatically.
4. Retry a failed submission from two tabs at once: one new analysis (check the attempts with
   `docker compose exec postgres psql -U cooknote -c "select attempt_no, trigger, outcome from analysis_attempt"`).
5. Search the backend console for a phrase from your recipe text: no match.

## Validation record

2026-12-10, Windows 11, Chromium (Playwright):

- Section 1: backend `.\mvnw verify` passed: 281 unit tests and 142 integration tests,
  Spotless clean. Frontend: format check, lint, 163 component tests and build all passed.
- Section 2: with `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true` the backend log shows
  `Schema version: 5` and
  `Analysis: fake analyzer, failure simulation on, timeout 30s, retry cooldown 60s, max retries 5`.
- Section 3: `npm run test:e2e` passed 12 of 12 in 1.1 minutes: status, account journey,
  journey §7.1 (draft ready within 10 s), journey §7.7 (failure, 60 s cooldown, retry, save),
  both keyboard flows, and axe at 390×844 and 1280×800 (002 screens plus every 003 screen and
  submission state).
- Section 4, scripted against the running app: (2) a `#fake:timeout` submission was `FAILED`
  with kind `ANALYSER_UNAVAILABLE` after 30 s, text intact; (4) two simultaneous retries of a
  failed submission answered 202 and 200, and `analysis_attempt` holds exactly two attempts
  (`SUBMISSION` FAILED, `OWNER_RETRY` SUCCEEDED); (5) a unique marker from the recipe text
  appears 0 times in the backend console. Check 1 is asserted by `ai-recipe-journey.spec.ts`
  (SC-002); check 3 (restart recovery after the lease) is covered by `AnalysisRecoveryIT`
  rather than a live restart.
