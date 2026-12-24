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
| `photo` | One finished-dish photo per recipe, converted to WebP and stored behind the `PhotoStorage` interface: on disk (`local`, development and tests) or in a private S3 bucket (`s3`, production), chosen by `COOKNOTE_PHOTO_STORAGE` |
| `bookmark` | Saving other people's public recipes |
| `profile` | Public cook profiles (read-only) |
| `admin` | Admin dashboard, unfinished submissions and admin retry |
| `audit` | Append-only log of admin and sign-in actions (no content) |
| `system` | `GET /api/v1/status`; on Lambda, the daily task (expired sessions, photo sweep, old sign-in counts) |
| `shared` | Security, configuration, API errors, paging (`KeysetCursor`, `PageSize`), the sign-in and retry counts (`throttle`), the Lambda edge filter |

## Deployment (`deploy/`, `.github/workflows/`)

| Path | What it does |
|---|---|
| `deploy/*.sh`, `deploy/lib.sh` | Owner-run Bash scripts that set up, pause, check and give access to the AWS setup; `server.sh` prepares the server over SSH; `serverless.sh` sets up Lambda, Amplify and the daily schedule (0026) |
| `deploy/serverless/build-image.sh` | Builds the Lambda image (`lambda` stage of `backend/Dockerfile`), makes its Java start-up cache against a throwaway PostgreSQL and pushes it |
| `deploy/aws/` | The bucket lifecycle, IAM policies, ECR lifecycle and Amplify headers the scripts apply |
| `deploy/server/` | What ends up on the server: `compose.prod.yml`, `Caddyfile`, `backup-db.sh`, `install.sh`, `.env.example` |
| `docker-compose.yml` | Runs the whole app locally (database, backend, frontend) from the two images |
| `deploy/ci/compose.e2e.yml` | Adds the simulated AI provider to `docker-compose.yml` for the end-to-end tests in CI |
| `deploy/test/` | Script tests against pretend AWS, SSH, GitHub and Docker |
| `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf` | The two production images |
| `.github/workflows/` | `ci.yml` (checks, end-to-end tests, the Lambda image, the script tests), `deploy.yml` (Lightsail), `deploy-serverless.yml` (Lambda and Amplify) |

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
- **Production request path.** Browser to Caddy (HTTPS, HSTS) to nginx (serves the React build,
  proxies only `/api/`, sets the content security headers) to Spring Boot to PostgreSQL. Caddy and
  nginx run on the private Docker network; with `server.forward-headers-strategy=native` Tomcat takes
  the client address and scheme from `X-Forwarded-*`, but only from private-address proxies. Photos
  are read from S3 by the backend and served after the usual owner or public checks; the bucket is
  private and the browser never talks to it. Swagger UI and `/v3/api-docs` aren't proxied, so they
  aren't reachable in production.
- **Deploy.** After CI passes on `master`, `deploy.yml` pushes images tagged with the commit id and
  `latest`, then pulls them on the server and restarts the app over SSH, waits until every container
  is healthy, removes the one-time admin bootstrap lines from `.env` and checks the site over HTTPS.
  A failed release fails the Deploy run, so the owner is told; there is no automatic rollback.
- **Backups (Lightsail).** A nightly cron job dumps PostgreSQL to `~/backups` (last 7 kept) and uploads the dump
  to `backups/` in the bucket (30 days).
- **On AWS Lambda (0026, `lambda` profile).** Amplify Hosting serves the React build and forwards
  `/api/*` to the function's URL under a secret first path part. `EdgeRequestFilter` refuses every
  request without it (403), takes it off the path, and takes the visitor's address from
  `CloudFront-Viewer-Address`, never from `X-Forwarded-For`. The Lambda Web Adapter turns events into
  HTTP requests. No timers run (`cooknote.scheduling.enabled=false`); an EventBridge schedule invokes the
  function every night at 21:00 UTC, the adapter posts that to `/internal/daily` under the same secret,
  and `DailyTasks` removes expired sessions, runs the photo sweep and deletes old sign-in counts. There is
  no nightly backup there; Neon's free plan can restore to any moment in the last 6 hours. The sign-in
  and admin-retry limits are counted in table
  `throttle_event`, so every copy of the function shares them. Photos larger than 3 MB are redrawn
  smaller in the browser before upload (Lambda takes requests of at most 6 MB). AI analysis is off on
  Lambda: nothing starts analyses there yet, so new entries wait.
- **Errors.** Every `/api/**` error is an RFC 9457 problem detail, with a stable `code` where one applies; 5xx
  responses carry a `correlationId` that is also logged.

## Decisions

Numbers are kept because the constitution and older commits refer to them.

| # | Decision |
|---|---|
| 0001 | Precedence: constitution, then `docs/product.md`, then these decisions, then `CLAUDE.md` |
| 0002 | Monorepo; one Maven module; packages by feature |
| 0003 | Java 25 and Node 26 pinned; Maven only through the wrapper |
| 0004 | Local development: Docker Compose PostgreSQL (or the whole app from the production images), Testcontainers, Flyway, settings from `.env` (production hosting is 0020) |
| 0005 | Business code depends only on the `RecipeAnalyzer` contract |
| 0006 | Server-side sessions with CSRF protection; all of a user's sessions end on password change or deletion |
| 0007 | The submission row is the job; in-process poller, no message broker |
| 0009 | Prep and cook times are nullable whole minutes, never guessed; total time is derived |
| 0011 | Privacy changes and deletions are single transactions with cascading foreign keys |
| 0012 | First admin comes from an opt-in, one-time startup bootstrap |
| 0013 | `master` is the only long-lived branch; every change arrives by reviewed pull request |
| 0014 | API under `/api/v1`; errors are RFC 9457 problem details |
| 0015 | Photos are converted with `webp-imageio` (native libwebp); the JVM needs `--enable-native-access=ALL-UNNAMED` |
| 0016 | Plain CSS on design tokens ("Seed packet"), two bundled fonts, no UI library (proposed, not yet accepted) |
| 0018 | Any provider and model may be switched on by the owner after it passes the accuracy evaluation (`.\mvnw -Pai-eval test`), within the cost limits |
| 0019 | No fake analyzer: without a provider, entries wait; tests use simulated providers only |
| 0020 | Production runs on its own AWS Lightsail server (not shared with other apps): Docker Compose with Caddy for HTTPS, nginx for the frontend, the backend and PostgreSQL; the database is dumped to a private S3 bucket every night. Sign-up stays open to anyone; the AI cost limits (0018) cap what users can spend. Behind the proxies the backend takes the client address from `X-Forwarded-For`, trusting only proxies on the private Docker network |
| 0021 | In production, photos are stored in a private, versioned S3 bucket behind the `PhotoStorage` interface and served only through the app; deleted or replaced photos are kept as hidden copies for 30 days. Development and tests keep the local disk |
| 0022 | GitHub Actions runs the checks on every pull request; after they pass on `master`, it builds the images, pushes them to GitHub Container Registry and deploys them to the server over SSH by pulling and restarting. The end-to-end tests run with Docker Compose and the simulated provider. No automatic rollback or scheduled monitoring. Amended for 0026: GitHub signs in to AWS with short-lived tokens, checks the new Lambda version before it goes live, and uploads the React build to Amplify; no SSH |
| 0023 | License: the COOKNOTE LICENSE in `LICENSE` (MIT terms) |
| 0025 | "Kitchen counter" layer over 0016: a third bundled face, Kalam (OFL, `@fontsource/kalam`, latin 400/700, about 44 KB), for page titles and recipe titles only; index-card shadows and tilt; a spice palette for photo-less covers; and longer decorative motion (card drop, steam, simmer pot, salt on publish) that stops under reduced motion. No UI or animation library |
| 0026 | Production moves to pay-per-use hosting (feature 016), replacing 0020 once the live move is done (the site's address is switched; Lightsail then only holds the old data until it is imported): the React build on AWS Amplify Hosting, which forwards `/api` to the backend; the backend as a container image on AWS Lambda; PostgreSQL on Neon's free plan; all in Sydney. Proved in AWS on 2026-12-23. The image holds a Java start-up cache, and Amplify forwards to a secret path so that the backend can refuse direct calls and trust the visitor's address |
| 0027 | Amends 0007 for production on Lambda: the submission row is still the job, with the same states, lease and recovery, but an asynchronous Lambda invocation starts the work instead of a poller. Local runs keep the poller. No separate queue service. Deferred by the slim move (2026-12-24): AI analysis stays off on Lambda until this is built |
| 0028 | Replaced by the slim move (2026-12-24), not built: photos keep going to the backend in the request, and the browser redraws a photo over 3 MB as a smaller JPEG first, so the request fits Lambda's 6 MB. The server's checks and conversion are unchanged. (Was: the browser uploads straight to a private `uploads/` folder with a short-lived signed address) |
| 0029 | The slim move to 0026 (owner's choice, 2026-12-24, aiming at about $0 a month): one Lambda function, which also runs the nightly clean-up from an EventBridge schedule (expired sessions, photo sweep, old sign-in counts); no nightly backup, so Neon's 6 hours of restore history and the bucket's 30 days of earlier photo copies are what's left; the sign-in limits in PostgreSQL; secrets as the function's settings, set by `deploy/serverless.sh`; Flyway runs when the function starts. No second function, no SSM, no email alerts. A notice says when the site is waking up |

0008 (an integration branch) was replaced by 0013, 0010 (CI deferred, no license) by 0022 and 0023,
and 0017 (Claude Haiku only) by 0018. 0024 (migrations only add, for automatic rollback) was dropped
with the rollback.
0022 (as amended) and 0026 to 0028 were accepted on 2026-12-23 and take effect with feature 016; 0029,
chosen on 2026-12-24, narrows how 0026 is built and is accepted when its pull request is merged. Until its
live move is done, production runs as described under Deployment and in 0020.
New decisions get the next number in this table and need the owner's approval.
