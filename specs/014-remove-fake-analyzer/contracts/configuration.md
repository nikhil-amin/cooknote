# Contract: Configuration (feature 014)

Amends `specs/001-project-foundation/contracts/configuration.md`, `specs/013-provider-agnostic-ai/contracts/configuration.md`
and `.env.example`.

## Changed

| Setting | Before | Now |
|---|---|---|
| `COOKNOTE_ANALYZER` | default `fake` | default empty: **AI analysis not set up**, so entries wait. `none` means the same. `fake` is accepted for old `.env` files, means not set up, and logs a warning. Otherwise `openai`, `anthropic` (`claude`) or a provider ID, as feature 013 |

## Removed

| Setting | Now |
|---|---|
| `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION` | Ignored, with a startup warning if present. Removed from `.env.example` and the contracts |

`.env.example` keeps the provider examples of feature 013. Its comment for `COOKNOTE_ANALYZER` reads:
"Empty: AI analysis is not set up, and recipes wait until it is. Set a provider below to analyse
them."

## Test-only (not in `.env`)

| Property | Where | Meaning |
|---|---|---|
| `cooknote.test.simulated-provider` | `application-test.yaml` (`true`); tests that bring their own stub set `false` | Points the `test` profile at the JVM-wide simulated provider (research R7) |
| `COOKNOTE_E2E_PROVIDER_PORT` | environment, default `8091` | Port of the e2e simulated provider (research R9) |

## `scripts\start-local.ps1 -Simulated`

Starts the database, backend and frontend as before, plus the e2e simulated provider in a third
window. It sets these variables for the backend process only; they beat `.env`, which is not
changed:

```text
COOKNOTE_ANALYZER=openai
COOKNOTE_AI_BASE_URL=http://127.0.0.1:<COOKNOTE_E2E_PROVIDER_PORT>/v1
COOKNOTE_AI_MODEL=simulated
COOKNOTE_AI_API_KEY=simulated
COOKNOTE_AI_LOCAL=false
COOKNOTE_AI_PROVIDER_NAME=CookNote simulator
COOKNOTE_AI_INPUT_PRICE_PER_MTOK=0
COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK=0
```

The prices are 0 so that simulated calls never count against the monthly budget.

`scripts\stop-local.ps1` also stops the simulator window. Without `-Simulated`, the script behaves as
today and uses whatever `.env` says.
