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

## Rules

- `.env.example` lists every setting above with a description and a placeholder value;
  `COOKNOTE_DB_PASSWORD` uses `change-me`, which is not a real credential.
- `.env` is ignored by git (FR-012).
- A missing required setting stops startup with a message naming it (FR-013).
- Secret values are never logged or echoed (NFR-SEC-08).
- Later features add settings to this table and to `.env.example` in the same change.
