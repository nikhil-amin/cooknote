# Quickstart: Validate Live Recipe Analysis (feature 012)

How to show that the feature works. Details: [contracts/](contracts/), [data-model.md](data-model.md),
[research.md](research.md).

## 1. Automated checks (no live AI, no cost)

From `backend/`:

```powershell
.\mvnw verify
```

Expected: all unit and Testcontainers tests pass, including:
- **Analyzer selection**: default `fake`; `claude` without a key fails startup with a message that
  doesn't contain the key; an unknown value fails startup.
- **`ClaudeRecipeAnalyzer` against the stub provider** (research R12):
  - the request has the schema, effort `low`, `max_tokens` 4096, the delimited texts and **no**
    `temperature`/`top_p`/`top_k`;
  - success, refusal, `max_tokens`, 429, 500, 529, slow and invalid replies map as in
    [analyzer-contract.md](contracts/analyzer-contract.md);
  - exactly one HTTP call per attempt.
- **Limits**:
  - 12,000-character total on create and edit;
  - daily limit at claim (entry saved, `DAILY_LIMIT_REACHED`, retry given back) and on retry (429);
  - budget at claim (`BUDGET_REACHED`) and on owner/admin retry (503);
  - admin retries and recoveries not counted.
- **Usage records**: tokens and cost stored; prices copied; estimates on timeout and crash; rows
  survive recipe and account deletion with their links cleared; no text in any row or log line.
- **Admin dashboard**: `ai` figures for the current UTC month.

`.\mvnw verify` never runs the `live-ai` evaluation and never calls the live API (FR-019).

From `frontend/`:

```powershell
npm run lint; npm run format:check; npm test; npm run build
```

Expected: the form shows the count and, with `aiProvider` set, the notice; the new Needs attention
messages render; the dashboard shows the AI group.

End-to-end (app running with the fake; `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER` raised for the
journey accounts):

```powershell
npm run test:e2e
```

Expected: all existing journeys still pass, and the accessibility scans pass at 320, 390 and
1280 px. Limit behaviour is covered by the backend integration tests and the frontend component
tests, not by a separate end-to-end server start.

## 2. Owner-only: accuracy evaluation against the live model (costs ≈ US$0.05)

Prerequisites:
- an Anthropic API key, with a monthly spend limit set in the Anthropic Console (ADR-0017 backstop);
- Anthropic's data-retention terms checked and noted on ADR-0017.

From `backend/`:

```powershell
$env:ANTHROPIC_API_KEY = "<your key>"; .\mvnw -Pai-eval test; Remove-Item Env:ANTHROPIC_API_KEY
```

Expected: `target/ai-eval/report.md` shows each example's checks, the totals, tokens and cost, and
the verdict. **Ready** requires: 100% valid, 0 invented ingredients, quantities or durations, and
every other check ≥ 90% (spec Story 6).

## 3. Owner-only: switch the live analyzer on

In the root `.env`:

```properties
COOKNOTE_ANALYZER=claude
ANTHROPIC_API_KEY=<your key>
```

Restart the app (`scripts\start-local.ps1`). The backend log shows `Recipe analyzer: claude (model
claude-haiku-5-5, budget US$5.00 per month)`.

Then check by hand:
1. Add Recipe shows the Anthropic notice and the character count.
2. Add "Poha" with "2 katoris poha, salt to taste, soak 10 minutes". Within about 30 s it appears in
   My Recipes as a private recipe; salt has no amount; prep time is not taken from the soaking.
3. The admin dashboard shows a small spend (cents) and 1 AI review.
4. Set `COOKNOTE_AI_MONTHLY_BUDGET_USD=0`, restart, and add a recipe. It shows "AI review is paused
   until 1 …", and Retry is refused. Set the budget back.

To switch off: `COOKNOTE_ANALYZER=fake` (or remove the line) and restart. The app is fully offline
again.
