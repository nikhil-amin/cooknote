# Testing

| Suite | Command | Folder | Needs |
|---|---|---|---|
| Backend unit + integration (`*IT`), format check | `.\mvnw verify` | `backend/` | Docker running (Testcontainers) |
| Frontend component tests | `npm test` | `frontend/` | |
| Lint, format, build | `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` | |
| End-to-end (Playwright) | `npm run test:e2e` | `frontend/` | App running with `-Simulated` (below) |
| Deployment script tests | `bash deploy/test/run-tests.sh` | repository root | bash, `jq`, `python3`; `shellcheck` if installed |
| Production images, end-to-end | `docker build`, then `deploy/ci/compose.e2e.yml` (below) | repository root | Docker |
| Live AI accuracy evaluation | `.\mvnw -Pai-eval test` | `backend/` | Owner only; uses the real `COOKNOTE_AI_*` settings and costs money |

The backend suite includes `S3PhotoStorageIT` and `S3PhotoStorageAppIT`, which run the S3 photo store
against a pinned `adobe/s3mock` container (Testcontainers), `ForwardedClientAddressIT` and
`FutureMigrationToleranceIT` (rollback starts, decision 0024). Everything else uses the local disk
store. `deploy/test/run-tests.sh` runs the deployment scripts against pretend `aws`, `ssh`, `gh`,
`docker` and `curl` programs in `deploy/test/`; no test reaches AWS, GitHub or a live AI service.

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

## End-to-end runs against the production images

CI does this for every pull request (the `e2e` job in `.github/workflows/ci.yml`), and you can do the
same locally, from the repository root. The runs use the simulated provider, local photo storage and
a throwaway administrator; nothing reaches AWS.

1. Make a settings file outside the repository with throwaway values: `APP_DOMAIN=localhost`,
   `ACME_EMAIL`, `COOKNOTE_DB_PASSWORD`, `COOKNOTE_S3_BUCKET`, `COOKNOTE_S3_REGION`,
   `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` (any text), `IMAGE_REGISTRY=local`, `IMAGE_TAG=ci`,
   `COOKNOTE_E2E_ADMIN_USERNAME` and `COOKNOTE_E2E_ADMIN_PASSWORD`.
2. `docker build -t local/cooknote-backend:ci backend` and
   `docker build -t local/cooknote-frontend:ci frontend`.
3. In `frontend/`, start the provider on all addresses so the container can reach it:
   `COOKNOTE_E2E_PROVIDER_HOST=0.0.0.0 npm run e2e:provider`.
4. `docker compose --env-file <your file> -f deploy/server/compose.prod.yml -f deploy/ci/compose.e2e.yml up -d --wait`
5. In `frontend/`, with `COOKNOTE_E2E_BASE_URL=http://localhost:8080` and the two admin variables
   set: `npm run test:e2e -- --workers=2` (more workers than the production backend container can serve make journeys time out).
6. `docker compose ... down -v` with the same files.
