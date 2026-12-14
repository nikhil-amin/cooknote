# Quickstart: Validate Provider-Agnostic AI Analysis (feature 013)

How to show that the feature works. Details: [contracts/](contracts/), [data-model.md](data-model.md),
[research.md](research.md).

## 1. Automated checks (no live AI, no cost)

From `backend/`:

```powershell
.\mvnw verify
```

Expected: every test passes, including:

- **Selection**:
  - `fake` creates no chat model;
  - `openai`, `anthropic` and `claude` create exactly one;
  - an ID with no starter fails with "add spring-ai-starter-model-<id> to backend/pom.xml";
  - a missing Anthropic key fails without the key in the message.
- **Defaults**: the model, base URL and key from `.env`, no retries and the timeout reach the chosen
  provider; the owner's own values win; local and the notice name are worked out from the address.
- **OpenAI-compatible stub** (the Groq path):
  - success → private recipe;
  - `length` → "analysis failed";
  - `content_filter` → "analysis failed";
  - 429, 500, unreachable or slow → "analyser unavailable";
  - missing `usage` → estimate recorded;
  - one HTTP call per attempt.
- **Anthropic stub**:
  - success → private recipe;
  - `max_tokens` → "analysis failed";
  - refusal → "analysis failed";
  - 429, 500 or slow → "analyser unavailable";
  - one HTTP call per attempt;
  - the schema is sent unless `COOKNOTE_AI_NATIVE_SCHEMA=false`.
- **Generic mapping** (mocked chat model as "a provider you added"):
  - unknown exceptions → "analyser unavailable";
  - missing token counts → estimate recorded;
  - zero prices → startup warning.
- **Usage rows**: `provider` stored; V14 backfill; the dashboard counts every live provider.
- **Settings endpoint**: `aiProvider` and `aiLocal` for fake, hosted and local.

From `frontend/`: `npm run lint; npm run format:check; npm test; npm run build`. With the app running
on the fake: `npm run test:e2e`.

Run on 2026-12-14: in the first parallel end-to-end run on a freshly started app, 47 of 52 tests
passed and 5 timed out; those 5 passed when rerun one at a time.

## 2. Owner-only: switch providers (`.env` only)

Restart after each change (`scripts\stop-local.ps1`, then `scripts\start-local.ps1`). The backend log
names the provider, model, notice name and budget, and warns when prices are 0 for a hosted service.

**Groq** (the owner's choice; a free tier with rate limits):

```properties
COOKNOTE_ANALYZER=openai
COOKNOTE_AI_BASE_URL=https://api.groq.com/openai/v1
COOKNOTE_AI_MODEL=<a model from Groq's model list>
COOKNOTE_AI_API_KEY=<your Groq key>
```

- The notice says "Groq", worked out from the address.
- Prices can stay unset on the free tier. The log then warns that the budget does not limit
  spending, and the daily per-user limit still applies.
- If every attempt fails with status 400, the model may not support the output schema: add
  `COOKNOTE_AI_NATIVE_SCHEMA=false`.

**Other services**: see the examples table in
[contracts/configuration.md](contracts/configuration.md): OpenRouter, OpenAI, Anthropic, and Ollama
or LM Studio on this PC. For a local server, add `COOKNOTE_ANALYSIS_TIMEOUT=120s` if the machine is
slow. A service that is not OpenAI-compatible also needs its starter in `pom.xml`.

Then check by hand:

1. Add Recipe shows the right notice: the provider's name, or the local text.
2. Add "Poha" with "2 katoris poha, salt to taste, soak 10 minutes". It is saved as a private recipe,
   and salt has no amount.
3. The admin dashboard counts the attempt.

Switch off: `COOKNOTE_ANALYZER=fake`, or remove the line.

## 3. Owner-only: accuracy evaluation of the configured model

Set the same variables as in §2 in the shell, then from `backend/`:

```powershell
.\mvnw -Pai-eval test
```

Expected: `target/ai-eval/report.md` names the provider, model and host. It shows every check, the
totals, tokens, cost and the verdict. Switch a model on for users only when the verdict is **Ready**
(ADR-0018, FR-AI-25).
