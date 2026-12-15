# Architecture

One Spring Boot backend and one React frontend in a monorepo. The frontend dev server forwards
`/api` to the backend, so both share one origin (needed for the session cookie and CSRF).

## Backend (`backend/`, package `com.nikhilamin.cooknote`)

Code is grouped by feature, not by layer. Controllers stay thin, services hold the rules, and the
API uses DTOs (`dto/` packages), never JPA entities.

| Package | What it does |
|---|---|
| `account` | Registration, login, username and password change, account deletion, first-admin bootstrap |
| `submission` | A recipe entry waiting for or going through AI analysis: the job, poller, retries, recovery |
| `submission.analysis` | The `RecipeAnalyzer` contract, the Spring AI analyzer and the output validator |
| `submission.usage` | Token use, estimated cost, monthly budget and daily per-user limits |
| `recipe` | Saved recipes: list, view, edit, delete, publish, and the public Explore list |
| `photo` | One finished-dish photo per recipe, converted to WebP and stored on disk |
| `bookmark` | Saving other people's public recipes |
| `profile` | Public cook profiles (read-only) |
| `admin` | Admin dashboard, unfinished submissions and admin retry |
| `audit` | Append-only log of admin and sign-in actions (no content) |
| `system` | `GET /api/v1/status` |
| `shared` | Security, configuration, API errors, paging (`KeysetCursor`, `PageSize`) |

Resources: Flyway migrations in `db/migration` (never edit an applied one; add a new `V…` file),
the AI prompt and output schema in `submission/prompts`, the weak-password list in `account`.

## Frontend (`frontend/src`)

| Folder | What it holds |
|---|---|
| `features/` | One folder per screen area: `auth`, `account`, `submissions`, `recipes`, `explore`, `saved`, `profile`, `admin`, `status` |
| `components/` | Shared layout, navigation, recipe editor, photo controls, cards |
| `api/` | Fetch client with CSRF handling and problem-detail errors |
| `auth/` | Session state and route guards |
| `styles/` | Design tokens (`tokens.css`) and shared component styles; no raw colours or sizes elsewhere |

## Key flows

- **Adding a recipe.** `POST /api/v1/submissions` stores the user's text as `PENDING_ANALYSIS`.
  A scheduled poller claims it (`PROCESSING`), calls the analyzer and, on valid output, saves a
  private recipe in the same transaction (`SAVED`). A failure is `FAILED`; the owner can edit and
  retry after a cooldown. A crashed run is picked up again after its lease expires. The frontend
  polls the status. With no AI provider set up, entries simply wait.
- **Privacy and deletion.** Making a recipe private removes everyone's bookmarks of it in the same
  transaction. Deleting a recipe or account removes its rows in one transaction and its photo
  files after commit; an hourly sweep deletes orphaned files. Features talk through Spring events
  (`RecipeDeleted`, `RecipeMadePrivate`, `AccountDeleted`).
- **Security.** Server-side sessions in PostgreSQL (Spring Session JDBC, cookie
  `COOKNOTE_SESSION`), CSRF token from the `XSRF-TOKEN` cookie sent back as `X-XSRF-TOKEN`,
  Argon2id passwords. Roles are `USER` and `ADMIN`; an admin account cannot use user features.
- **Errors.** Every `/api/**` error is an RFC 9457 problem detail, with a stable `code` where one applies; 5xx
  responses carry a `correlationId` that is also logged.

## Decisions

Numbers are kept because the constitution and older commits refer to them.

| # | Decision |
|---|---|
| 0001 | Precedence: constitution, then `docs/product.md`, then these decisions, then `CLAUDE.md` |
| 0002 | Monorepo; one Maven module; packages by feature |
| 0003 | Java 25 and Node 26 pinned; Maven only through the wrapper |
| 0004 | Local only: Docker Compose PostgreSQL, Testcontainers, Flyway, settings from `.env` |
| 0005 | Business code depends only on the `RecipeAnalyzer` contract |
| 0006 | Server-side sessions with CSRF protection; all of a user's sessions end on password change or deletion |
| 0007 | The submission row is the job; in-process poller, no message broker |
| 0009 | Prep and cook times are nullable whole minutes, never guessed; total time is derived |
| 0010 | CI is deferred but builds stay non-interactive; no license until the owner picks one |
| 0011 | Privacy changes and deletions are single transactions with cascading foreign keys |
| 0012 | First admin comes from an opt-in, one-time startup bootstrap |
| 0013 | `master` is the only long-lived branch; every change arrives by reviewed pull request |
| 0014 | API under `/api/v1`; errors are RFC 9457 problem details |
| 0015 | Photos are converted with `webp-imageio` (native libwebp); the JVM needs `--enable-native-access=ALL-UNNAMED` |
| 0016 | Plain CSS on design tokens ("Seed packet"), two bundled fonts, no UI library (proposed, not yet accepted) |
| 0018 | Any provider and model may be switched on by the owner after it passes the accuracy evaluation (`.\mvnw -Pai-eval test`), within the cost limits |
| 0019 | No fake analyzer: without a provider, entries wait; tests use simulated providers only |

0008 (an integration branch) was replaced by 0013, and 0017 (Claude Haiku only) by 0018.
New decisions get the next number in this table and need the owner's approval.
