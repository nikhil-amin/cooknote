# Contract: Environment Configuration

Settings are read from the environment. For local development they live in the git-ignored
root `.env` (copied from the committed `.env.example`), which Docker Compose, the backend and
the Vite dev server all read.

| Setting | Required | Local default | Secret | Used by | Description |
|---|---|---|---|---|---|
| `COOKNOTE_DB_HOST` | no | `localhost` | no | backend | PostgreSQL host |
| `COOKNOTE_DB_PORT` | no | `5432` | no | compose, backend | PostgreSQL port on the host |
| `COOKNOTE_DB_NAME` | no | `cooknote` | no | compose, backend | Database name |
| `COOKNOTE_DB_USERNAME` | no | `cooknote` | no | compose, backend | Database user |
| `COOKNOTE_DB_PASSWORD` | **yes** | none | **yes** | compose, backend | Database password; startup fails if missing |
| `COOKNOTE_BACKEND_PORT` | no | `8080` | no | backend, Vite proxy | Backend HTTP port |
| `COOKNOTE_FRONTEND_PORT` | no | `5173` | no | Vite | Frontend dev-server port |
| `COOKNOTE_E2E_BASE_URL` | no | `http://localhost:5173` | no | Playwright | App URL for the smoke test |
| `COOKNOTE_SESSION_IDLE_TIMEOUT` | no | `24h` | no | backend | A session ends after this much inactivity (feature 002) |
| `COOKNOTE_SESSION_ABSOLUTE_TIMEOUT` | no | `14d` | no | backend | A session ends this long after sign-in, regardless of activity (feature 002) |
| `COOKNOTE_SESSION_COOKIE_SECURE` | no | `true` | no | backend | Send the session cookie over HTTPS only; `false` only for a local browser that rejects it (feature 002) |
| `COOKNOTE_LOGIN_MAX_FAILURES_PER_USERNAME` | no | `5` | no | backend | Failed logins for one username from one client before blocking (feature 002) |
| `COOKNOTE_LOGIN_MAX_FAILURES_PER_CLIENT` | no | `20` | no | backend | Failed logins from one client across all usernames before blocking (feature 002) |
| `COOKNOTE_LOGIN_FAILURE_WINDOW` | no | `15m` | no | backend | Window in which failed logins are counted (feature 002) |
| `COOKNOTE_LOGIN_BLOCK_DURATION` | no | `15m` | no | backend | How long a blocked key is refused (feature 002) |
| `COOKNOTE_SUBMISSION_RETRY_COOLDOWN` | no | `60s` | no | backend | Wait after a failed analysis before the owner can retry (feature 003) |
| `COOKNOTE_SUBMISSION_MAX_RETRIES` | no | `5` | no | backend | Owner retries allowed per submission (feature 003) |
| `COOKNOTE_ANALYSIS_TIMEOUT` | no | `30s` | no | backend | An analysis taking longer fails as timed out (feature 003) |
| `COOKNOTE_ANALYSIS_LEASE` | no | `2m` | no | backend | How long a claimed analysis may run before recovery treats it as interrupted; must be longer than the timeout (feature 003) |
| `COOKNOTE_ANALYSIS_MAX_RECOVERIES` | no | `3` | no | backend | Automatic recoveries per submission before it becomes FAILED (feature 003) |
| `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION` | no | `false` (`.env.example`: `true`) | no | backend | Honour `#fake:<mode>` lines to simulate analyzer failures; local development and tests only (feature 003) |
| `COOKNOTE_PHOTO_STORAGE_DIR` | no | `../data/photos` | no | backend | Folder for recipe photo files; relative to the backend's working directory, created at startup if missing (feature 008) |
| `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED` | no | `false` | no | backend | Create the first administrator at startup if none exists (feature 009, ADR-0012) |
| `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME` | only when enabled | none | no | backend | Username of the first administrator (feature 009) |
| `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD` | only when enabled | none | **yes** | backend | Password of the first administrator; remove after the first run (feature 009) |
| `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE` | no | `30` | no | backend | Administrator retries per administrator per minute; at least 1 (feature 009) |
| `COOKNOTE_E2E_ADMIN_USERNAME` | for end-to-end tests | none | no | Playwright | An existing administrator for the admin journey (feature 009) |
| `COOKNOTE_E2E_ADMIN_PASSWORD` | for end-to-end tests | none | **yes** | Playwright | Password of that administrator (feature 009) |
| `COOKNOTE_ANALYZER` | no | `fake` | no | backend | `fake`, `openai` (any OpenAI-compatible service), `anthropic` (or `claude`), or the ID of an added provider; a hosted one receives recipe text (features 012, 013, ADR-0018) |
| `COOKNOTE_AI_MODEL` | with a live provider, except Anthropic | `claude-haiku-5-5` for Anthropic | no | backend | Model name, at most 100 characters (feature 013) |
| `COOKNOTE_AI_BASE_URL` | for an OpenAI-compatible service other than OpenAI | the provider's own | no | backend | Service address, including `/v1` (feature 013) |
| `COOKNOTE_AI_API_KEY` | for a hosted provider | none (`.env.example`: `change-me`, treated as missing) | **yes** | backend | Provider API key (feature 013) |
| `ANTHROPIC_API_KEY` | no | none | **yes** | backend | Read for Anthropic when `COOKNOTE_AI_API_KEY` is not set (feature 012) |
| `COOKNOTE_AI_PROVIDER_NAME` | no | from the address or provider | no | backend | Name in the entry form notice, at most 50 characters (feature 013) |
| `COOKNOTE_AI_LOCAL` | no | `true` for a localhost or private-network address | no | backend | Local provider: no key needed, and the notice says the text is not sent out (feature 013) |
| `COOKNOTE_AI_NATIVE_SCHEMA` | no | `true` | no | backend | `false` if the model or server rejects the output schema (feature 013) |
| `COOKNOTE_AI_MAX_OUTPUT_TOKENS` | no | `4096` | no | backend | Anthropic output limit and estimate fallback, 256–16,000 (feature 012) |
| `COOKNOTE_AI_INPUT_PRICE_PER_MTOK` | no | `0.10` Anthropic, else `0` | no | backend | US$ per million input tokens, for the estimate (features 012, 013) |
| `COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK` | no | `0.50` Anthropic, else `0` | no | backend | US$ per million output tokens, for the estimate (features 012, 013) |
| `COOKNOTE_AI_MONTHLY_BUDGET_USD` | no | `5.00` | no | backend | Analysis pauses when the UTC month's estimate reaches it; `0` pauses all (feature 012) |
| `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER` | no | `20` | no | backend | Analyses one user may start in 24 hours, at least 1 (feature 012) |
| `COOKNOTE_ENTRY_MAX_CHARACTERS` | no | `12000` | no | backend | Most characters in title, ingredients and method together, 1,000–15,200 (feature 012) |

Details and examples for the provider settings:
[feature 013 configuration](../../013-provider-agnostic-ai/contracts/configuration.md).

## Rules

- `.env.example` lists every setting above with a description and a placeholder value;
  `COOKNOTE_DB_PASSWORD` uses `change-me`, which is not a real credential.
- `.env` is ignored by git (FR-012).
- A missing required setting stops startup with a message naming it (FR-013).
- Secret values are never logged or echoed (NFR-SEC-08).
- Later features add settings to this table and to `.env.example` in the same change.
