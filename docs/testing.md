# Testing

| Suite | Command | Folder | Needs |
|---|---|---|---|
| Backend unit + integration (`*IT`), format check | `.\mvnw verify` | `backend/` | Docker running (Testcontainers) |
| Frontend component tests | `npm test` | `frontend/` | |
| Lint, format, build | `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` | |
| End-to-end (Playwright) | `npm run test:e2e` | `frontend/` | App running with `-Simulated` (below) |
| Live AI accuracy evaluation | `.\mvnw -Pai-eval test` | `backend/` | Owner only; uses the real `COOKNOTE_AI_*` settings and costs money |

Integration tests use their own PostgreSQL container and the `test` profile, never your local
database or `.env`. No automated test calls a real AI service.

## Simulated AI provider

Tests talk to a fake OpenAI-compatible server instead of a real model. There are two copies that
behave the same: `StubOpenAiServer` + `SimulatedRecipeAnswers` in the backend tests, and
`frontend/e2e/simulated-provider` (started with `npm run e2e:provider`, port
`COOKNOTE_E2E_PROVIDER_PORT`, default 8091) for end-to-end runs. If you change one, change both.

It answers `POST /v1/chat/completions` by building a recipe from the entry text:

- **Name:** the title, or "Untitled recipe".
- **Veg / Non-veg:** Non-veg if a whole word is chicken, mutton, lamb, beef, pork, fish, prawn,
  prawns, shrimp, egg, eggs or crab.
- **Ingredients:** one per non-empty line. **Steps:** the method split at `.`, `!`, `?` and line
  breaks.
- Times and servings are left empty.

A line `#sim:<mode>` in the text makes it fail instead; add `-once` to fail only the first attempt.

| Mode | Reply |
|---|---|
| `empty` | 200 with empty content |
| `malformed` | Cut-off JSON |
| `wrong-format` | A JSON array instead of an object |
| `missing-fields` | No steps |
| `partial` | Stopped for length |
| `rule-violation` | Negative prep time |
| `provider-error` | HTTP 500 |
| `rate-limited` | HTTP 429 |
| `timeout` | No answer within the timeout |

## End-to-end runs

1. `npx playwright install chromium` (once).
2. Start the app with `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1 -Simulated`.
   It also starts the simulated provider and points the backend at it, without changing `.env`.
   While it runs, your own waiting recipes are analysed by the simulator too.
3. For the admin tests, set `COOKNOTE_E2E_ADMIN_USERNAME` and `COOKNOTE_E2E_ADMIN_PASSWORD` to an
   existing admin (see README).
4. `npm run test:e2e` in `frontend/`. It stops early if the app is not using the simulator.
   `COOKNOTE_E2E_BASE_URL` tests another address. The retry test waits out the real 60 s cooldown.
