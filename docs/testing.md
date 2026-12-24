# Testing

| Suite | Command | Folder | Needs |
|---|---|---|---|
| Backend unit + integration (`*IT`), format check | `.\mvnw verify` | `backend/` | Docker running (Testcontainers) |
| Frontend component tests | `npm test` | `frontend/` | |
| Lint, format, build | `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` | |
| End-to-end (Playwright) | `npm run test:e2e` | `frontend/` | Run by CI; locally see End-to-end runs (below) |
| Deployment script tests | `bash deploy/test/run-tests.sh` | repository root | bash, `jq`, `python3`; `shellcheck` if installed |
| Lambda image with its start-up cache | `deploy/serverless/build-image.sh <registry>/cooknote:test` | repository root | Docker and a registry to push to; CI runs it with a local registry |
| Live AI accuracy evaluation | `.\mvnw -Pai-eval test` | `backend/` | Owner only; uses the real `COOKNOTE_AI_*` settings and costs money |

The backend suite includes `S3PhotoStorageIT` and `S3PhotoStorageAppIT`, which run the S3 photo store
against a pinned `adobe/s3mock` container (Testcontainers), `ForwardedClientAddressIT`, and
`LambdaProfileIT`, which runs the app with the `lambda` profile. The sign-in counts are in the shared test
database, so tests of the limits clear table `throttle_event` before and after.
Everything else uses the local disk store. `deploy/test/run-tests.sh` runs the deployment scripts
against pretend `aws`, `ssh`, `gh` and `docker` programs in `deploy/test/`; no test reaches AWS, GitHub or a live AI service.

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

CI runs the browser journeys for every pull request (the `e2e` job in `.github/workflows/ci.yml`):
it starts the app with Docker Compose and runs Playwright against it.
[deploy/ci/compose.e2e.yml](../deploy/ci/compose.e2e.yml) adds the simulated AI provider and a
throwaway administrator, so nothing reaches a live AI service. To reproduce a run locally, from the
repository root. It uses the same database as `docker compose up`, so start from an empty one
(`docker compose down --volumes`) if that database already has an administrator.

1. `npx playwright install chromium` in `frontend/` (once).
2. Set `COOKNOTE_E2E_ADMIN_USERNAME` and `COOKNOTE_E2E_ADMIN_PASSWORD` (any valid username and
   password) in your shell.
3. `docker compose -f docker-compose.yml -f deploy/ci/compose.e2e.yml up --build --detach --wait`
4. `npm run test:e2e` in `frontend/` (the app is at <http://localhost:8081>).
5. `docker compose -f docker-compose.yml -f deploy/ci/compose.e2e.yml down --volumes` (deletes the
   local database and photos).


The accessibility checks in `e2e/accessibility.spec.ts` look at each screen once it has settled:
before the first check on a page they turn on reduced motion, which the global rule in
`global.css` uses to switch every animation off, and it stays on for that page. Cards fade and tilt
in as they land (decision 0025), so a check taken mid-flight would report low contrast and a few
pixels of sideways scroll that nobody sees once the cards are down. Waiting for the animations to
end doesn't work, because the simmer pot and the steam loop forever.
