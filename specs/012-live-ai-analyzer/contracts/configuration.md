# Contract change: Configuration (feature 012)

Amends `specs/001-project-foundation/contracts/configuration.md`. All settings go in `.env.example`
with these defaults or placeholders. Invalid values fail startup with a message naming the
setting, never its value when it is a secret.

| Setting | Default | Rule |
|---|---|---|
| `COOKNOTE_ANALYZER` | `fake` | `fake` or `claude`; anything else fails startup |
| `ANTHROPIC_API_KEY` | *(empty; placeholder `change-me` is not accepted)* | Required, not blank, only when `COOKNOTE_ANALYZER=claude`. Never logged. Read from the environment or the root `.env` |
| `COOKNOTE_AI_MODEL` | `claude-haiku-5-5` | Not blank, at most 100 characters (`analysis_usage.model`). Changing it needs an ADR-0017 amendment (cost limits are based on Haiku prices) |
| `COOKNOTE_AI_MAX_OUTPUT_TOKENS` | `4096` | 256–16,000 |
| `COOKNOTE_AI_INPUT_PRICE_PER_MTOK` | `0.10` | US$ per million input tokens; 0–999,999.9999 with at most 4 decimal places (`analysis_usage.input_price_per_mtok`, `numeric(10,4)`) |
| `COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK` | `0.50` | US$ per million output tokens; 0–999,999.9999 with at most 4 decimal places (`analysis_usage.output_price_per_mtok`, `numeric(10,4)`) |
| `COOKNOTE_AI_MONTHLY_BUDGET_USD` | `5.00` | ≥ 0; `0` pauses all analysis. Takes effect at restart |
| `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER` | `20` | ≥ 1. Applies with either analyzer (spec clarification). Local end-to-end runs set it higher |
| `COOKNOTE_ENTRY_MAX_CHARACTERS` | `12000` | 1,000–15,200 (the sum of the per-field limits) |

Test-only, not in `.env.example`:

| Setting | Purpose |
|---|---|
| `COOKNOTE_AI_BASE_URL` | Points the live analyzer at the stub provider in tests (research R12). Defaults to the SDK's Anthropic URL |

Startup log line (NFR-DEV-03): `Recipe analyzer: claude (model claude-haiku-5-5, budget US$5.00 per month)`
or `Recipe analyzer: fake`.
