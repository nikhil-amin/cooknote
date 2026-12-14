# CookNote 🍳

### Your recipes, your way.

CookNote is an AI-powered digital recipe notebook that helps you capture, organize, save and share your favourite recipes.

Instead of manually formatting recipes, simply describe how you cook in natural language. CookNote uses AI to transform your description into a structured recipe that you can review, edit and save.

## ✨ Planned MVP Features

- AI-powered recipe creation from natural-language descriptions.
- Extraction of ingredients, quantities and cooking instructions, preserving your own measurements.
- Private personal recipe collection.
- Public recipe publishing and discovery.
- Bookmark recipes from other users.
- Simple public user profiles.
- Optional finished-dish photos.
- Admin area: dashboard figures, unfinished AI submissions and retry of failed analyses.

## 🛠️ Technology

| Area | Choice |
|---|---|
| Frontend | React, TypeScript, Vite |
| Backend | Java 25 (LTS), Spring Boot, Maven Wrapper |
| Database | PostgreSQL with Flyway migrations |
| Local environment | Docker Desktop + Docker Compose |
| AI | Provider-independent analyzer; you choose the provider, and none is set up by default |

Rationale for each choice is recorded in [docs/adr/](docs/adr/README.md).

## 🏗️ Repository Layout

CookNote is a monorepo with a React frontend and a single Java backend application.

```text
backend/      Spring Boot application (one Maven module, Maven Wrapper)
frontend/     React + TypeScript + Vite application (npm)
compose.yaml  Local PostgreSQL for development
docs/         Product requirements and architecture decisions
specs/        Spec Kit feature specifications, one folder per feature
.specify/     Spec Kit configuration, templates and constitution
```

## 🚧 Project Status

Project foundation, accounts, AI recipe creation, recipe management, publishing with Explore,
saved recipes, public profiles, recipe photos and the admin area are in place: you can register, log in and out, change your username and password,
delete your account, add a recipe in your own words and have AI save it as a private recipe,
then find, view, edit and delete your saved recipes, make one public and
share its link. Anyone, signed in or not, can browse and search public recipes in Explore, and
signed-in users can save other people's public recipes and visit each cook's profile. A recipe can
have one finished-dish photo, added with the recipe or later from it; it is shown on every card
and recipe view and is exactly as private as its recipe. No AI service is called until you set one
up (see *AI analysis*). An administrator can see the figures and retry failed analyses.
Development proceeds feature by feature using [GitHub Spec Kit](https://github.com/github/spec-kit).

## 🚀 Local Setup

Commands are shown for PowerShell on Windows; they work the same in a POSIX shell on macOS or
Linux, with `./mvnw` instead of `.\mvnw`.

### 1. Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 25 (LTS) | `java -version`; `JAVA_HOME` must point to the JDK 25 install |
| Node.js | 26 (LTS), pinned in [.nvmrc](.nvmrc) | `node -v` |
| Docker Desktop | running (WSL2 backend on Windows) | `docker info` |

Maven is **not** required: the backend uses the Maven Wrapper (`backend/mvnw`), which downloads
the pinned Maven version on first use.

### 2. Configure

```powershell
Copy-Item .env.example .env     # then edit .env and set COOKNOTE_DB_PASSWORD
```

- `.env` lives in the repository root and is read by Docker Compose, the backend and the Vite
  dev server. It is git-ignored; never commit it.
- [.env.example](.env.example) lists every setting with a description. Only
  `COOKNOTE_DB_PASSWORD` is required; all others have local defaults.
- Ports (`COOKNOTE_DB_PORT`, `COOKNOTE_BACKEND_PORT`, `COOKNOTE_FRONTEND_PORT`) can be changed
  in `.env` if a default port is already in use.
- Sessions and login protection have optional settings with safe defaults:

  | Setting | Default | Meaning |
  |---|---|---|
  | `COOKNOTE_SESSION_IDLE_TIMEOUT` | `24h` | A session ends after this much inactivity |
  | `COOKNOTE_SESSION_ABSOLUTE_TIMEOUT` | `14d` | A session ends this long after sign-in (must be ≥ the idle timeout) |
  | `COOKNOTE_SESSION_COOKIE_SECURE` | `true` | Session cookie sent over HTTPS only |
  | `COOKNOTE_LOGIN_MAX_FAILURES_PER_USERNAME` | `5` | Failed logins for one username from one client before blocking |
  | `COOKNOTE_LOGIN_MAX_FAILURES_PER_CLIENT` | `20` | Failed logins from one client before blocking |
  | `COOKNOTE_LOGIN_FAILURE_WINDOW` | `15m` | Window in which failures are counted |
  | `COOKNOTE_LOGIN_BLOCK_DURATION` | `15m` | How long a block lasts |
  | `COOKNOTE_SUBMISSION_RETRY_COOLDOWN` | `60s` | Wait after a failed analysis before you can retry |
  | `COOKNOTE_SUBMISSION_MAX_RETRIES` | `5` | Retries allowed per submission |
  | `COOKNOTE_ANALYSIS_TIMEOUT` | `30s` | An analysis taking longer fails as timed out |
  | `COOKNOTE_ANALYSIS_LEASE` | `2m` | How long an analysis may run before it is treated as interrupted and started again (longer than the timeout) |
  | `COOKNOTE_ANALYSIS_MAX_RECOVERIES` | `3` | Automatic restarts per submission before it fails |
  | `COOKNOTE_PHOTO_STORAGE_DIR` | `../data/photos` | Folder for recipe photo files; a relative path is relative to `backend/`, so the default is `data/photos` in the repository root (git-ignored) |

- **Safari:** Chrome, Edge and Firefox accept the secure session cookie on
  `http://localhost`; Safari does not, so you could not stay logged in. When developing with
  Safari, set `COOKNOTE_SESSION_COOKIE_SECURE=false` in `.env`. Never do this outside local
  development.

### AI analysis

CookNote starts without an AI provider: `COOKNOTE_ANALYZER` is empty. The app works, and new
recipes wait under **In review** until a provider is set up. Add Recipe, the waiting entry and the
admin dashboard say so.

To analyse recipes, set `COOKNOTE_ANALYZER` to `openai` (any OpenAI-compatible service, such as
Groq or a local Ollama) or `anthropic`, with the model, address and key that
[.env.example](.env.example) shows for each, and restart the backend. Waiting recipes are then
analysed. A hosted provider receives your recipe text and may cost money.

### Quick start (Windows)

With `.env` in place and Docker Desktop running, one command starts everything (database,
backend and frontend, each in its own window) and opens the app when the backend is ready:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1   # add -NoBrowser to skip the browser
powershell -ExecutionPolicy Bypass -File scripts\stop-local.ps1    # add -KeepDatabase to leave PostgreSQL up
```

The stop script keeps database data and photo files. Sections 3 to 5 describe the same steps
done by hand.

### 3. Database

| Action | Command (repository root) |
|---|---|
| Start (waits until healthy) | `docker compose up -d --wait` |
| Stop (data is kept) | `docker compose stop` |
| Reset (**deletes all local data**) | `docker compose down -v` |

The schema is created and migrated by Flyway automatically when the backend starts.

Recipe photos are files, not database rows: they live in the photo folder
(`COOKNOTE_PHOTO_STORAGE_DIR`, by default `data/photos` in the repository root). Resetting the
database does not delete them; delete that folder too for a clean start. An hourly sweep removes
files no stored photo owns.

### 4. Backend

```powershell
cd backend
.\mvnw spring-boot:run
```

The backend listens on `http://localhost:8080`. Startup logs show the active profile, the
database host, port and name, the schema version, the session timeouts and the photo folder
(never credentials). Photo conversion uses a native WebP library (ADR-0015); the backend is started
with `--enable-native-access=ALL-UNNAMED`, which the Maven Wrapper commands already pass. Stop it with `Ctrl+C`.

- Status endpoint: `GET http://localhost:8080/api/v1/status`
- API documentation: `http://localhost:8080/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`)

### 5. Frontend

```powershell
cd frontend
npm ci          # first time, or after dependencies change
npm run dev
```

Open `http://localhost:5173`. Signed out, you see **Explore**; choose **Register** (or **Log in**,
then **Create account**). Usernames are 3–30 letters, digits or underscores; passwords need at least 8
characters. There is **no password recovery**: if you forget your password, the account
cannot be recovered. After signing in you see **My Recipes**. The navigation (a bottom bar on a
phone) leads to **My Recipes**, **Explore**, **Saved**, **Add Recipe** and **Profile**, which shows
your public profile with **Log out** and **Account settings**, where you can change your username or
password or delete the account.

**Adding a recipe:** choose **Add Recipe**, write a title, the ingredients and the method in your
own words (up to 12,000 characters together), add a photo if you like and choose **Add recipe**.
The recipe waits under **In review** on **My Recipes**; a successful analysis saves it as a private
recipe. If the analysis fails, your text is kept and you can change it, delete it or retry after a
short wait.

**Managing recipes:** **My Recipes** lists your saved recipes, most recently updated first. Search
by part of a name, show only **Veg** or **Non-veg**, and sort by recently updated, newest, oldest
or name. Open a recipe to see it, then:

- **Edit** changes any field. If the recipe was changed somewhere else in the meantime, your save
  is refused and you can reload the latest version.
- **Delete** removes the recipe permanently after a confirmation, together with the original text
  you submitted for it.

**Publishing and sharing:** every recipe starts **Private**. On its page, **Make public** shows it
to anyone who has the link and lists it in Explore; **Copy link** (or **Share…**, where the browser
offers it) shares it. **Make private** takes it back after a confirmation: it leaves Explore and
the link stops working for everyone but you.

**Explore** (`/explore`) lists everyone's public recipes, most recently published first, with the
creator's username. Search by part of a name and show only **Veg** or **Non-veg**. More recipes
load with **Load more** (on a phone, also as you scroll). No account is needed.

**Saved recipes:** on someone else's public recipe, **Save** keeps it in **Saved** (`/saved`),
newest saved first; signed out, **Log in to save** brings you back to the recipe afterwards.
**Remove from Saved** takes it off the list, there or on the recipe. A saved recipe is a link to
the original, so the creator's changes show up; if they make it private or delete it, it leaves
your list. The API is `GET /api/v1/bookmarks` and `GET`/`PUT`/`DELETE`
`/api/v1/bookmarks/{recipeId}`.

**Public profiles:** every user has a profile at `/cooks/<username>`, open to everyone, with an
avatar made from the first letter, the number of published recipes and those recipes, newest first.
Select the creator's username on a recipe or card to open it. Private recipes are never listed or
counted. After a username change the profile is found under the new name only. The API is
`GET /api/v1/public/profiles/{username}` and `GET /api/v1/public/profiles/{username}/recipes`.

### 6. First administrator

Registration only ever creates ordinary users. The first administrator is created by an opt-in
step at startup ([ADR-0012](docs/adr/0012-first-admin-bootstrap.md)):

1. In `.env` set `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true`, `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME` and
   `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD`. The registration rules apply, and reserved names such as
   `admin` are refused.
2. Start the backend. The log says `Admin bootstrap created administrator <name>`; the password is
   never logged. If an administrator already exists, nothing is created.
3. Stop it, set `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=false` and clear the password line.

Never commit `.env` or the password. An administrator logs in on the normal Login screen and gets
the **admin area** (`/admin`): figures, the unfinished AI submissions by status, each one's original
text and attempts, **Retry analysis** for a failed one, and **Change password**. An administrator
account is not a user account: it has no recipes, saved recipes or profile, and never sees saved
recipes' content, drafts or photos of others. `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE` (default `30`)
limits retries per administrator. Administrator actions are recorded in the `audit_entry` table.

The system status page is at `http://localhost:5173/status` and should show
**Backend: running** and **Database: connected**. The dev server forwards `/api` requests to
the backend, so the page and the API share one origin, which the session cookie and CSRF
protection rely on. Stop it with `Ctrl+C`.

## 🧪 Tests and Code Style

| Purpose | Command | Directory |
|---|---|---|
| Backend unit + integration tests + style check | `.\mvnw verify` | `backend/` |
| Backend style check only | `.\mvnw spotless:check` | `backend/` |
| Backend auto-format | `.\mvnw spotless:apply` | `backend/` |
| Frontend component tests | `npm test` | `frontend/` |
| Frontend lint | `npm run lint` | `frontend/` |
| Frontend format check | `npm run format:check` | `frontend/` |
| Frontend auto-format | `npm run format` | `frontend/` |
| Frontend production build | `npm run build` | `frontend/` |
| Install the e2e browser (once) | `npx playwright install chromium` | `frontend/` |
| End-to-end tests (status, account, recipe creation, management, publishing and Explore, saved recipe, public profile, recipe photo, admin and account deletion journeys, failure and retry, keyboard, accessibility) | `npm run test:e2e` | `frontend/` |

- Backend integration tests (`*IT`) run against a disposable PostgreSQL container started by
  Testcontainers. Docker Desktop must be running; your local database and `.env` are never used.
- The end-to-end tests need the app running with the **simulated provider**, a test-only stand-in
  for an AI service. Stop the app, then start it with
  `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1 -Simulated`; `.env` is not
  changed. Against any other setup the run stops before it submits a recipe. Set
  `COOKNOTE_E2E_BASE_URL` to test a different address. The retry test waits out the real 60 s
  cooldown.
- While the app runs with `-Simulated`, **your own waiting recipes are analysed by the simulator
  too**, which only copies their lines. Delete or finish them first if that matters.
- Without the script, run `npm run e2e:provider` in `frontend/` and give the backend the settings
  listed in [the feature 014 configuration](specs/014-remove-fake-analyzer/contracts/configuration.md).
- To make the simulated provider fail, add a line `#sim:<mode>` to the recipe text, where `<mode>`
  is one of `empty`, `malformed`, `wrong-format`, `missing-fields`, `partial`, `rule-violation`,
  `provider-error`, `rate-limited` or `timeout`; append `-once` to fail only the first attempt.
- The admin journeys need an existing administrator (see *First administrator*) and its
  `COOKNOTE_E2E_ADMIN_USERNAME` and `COOKNOTE_E2E_ADMIN_PASSWORD` in `.env` or the environment.
- All commands are non-interactive and exit non-zero on failure.

## 🩺 Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Backend fails: `The first administrator was not created.` | The bootstrap settings break a username or password rule, named in the message. Correct them, or set `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=false`. |
| Backend fails: `Required setting COOKNOTE_DB_PASSWORD is not set.` | Copy `.env.example` to `.env` and set a value. |
| Backend fails: `Cannot reach PostgreSQL at localhost:5432.` | The database is not running. Run `docker compose up -d --wait`. |
| `docker compose` fails: `Set COOKNOTE_DB_PASSWORD in .env` | Same as above: create `.env` with a password. |
| `docker compose` or `.\mvnw verify` fails with a Docker connection error / "Could not find a valid Docker environment" | Start Docker Desktop and wait until it is running. |
| Port already in use (backend `Port 8080 was already in use`, Vite `Port 5173 is already in use`, or Compose `port is already allocated`) | Stop the other process, or change `COOKNOTE_BACKEND_PORT`, `COOKNOTE_FRONTEND_PORT` or `COOKNOTE_DB_PORT` in `.env`. |
| Backend fails with a Flyway validation error, or reports a migration newer than the code | The local schema does not match the code (e.g. after switching branches). Reset with `docker compose down -v` if the local data is disposable. |
| Backend fails after changing the database password | PostgreSQL keeps the password it was first created with. Reset with `docker compose down -v`. |
| `npm ci` fails with `Unsupported engine` | Install Node.js 26 (see [.nvmrc](.nvmrc)). |
| `.\mvnw` fails with an enforcer error naming Java 25 | Install JDK 25 and point `JAVA_HOME` to it. |
| Status page shows **Backend unreachable** | Start the backend (step 4). |
| Status page shows **Database: unavailable** | Start the database; the page recovers on its next refresh (every 10 s). |
| `npm run test:e2e` fails with a browser-not-installed error | Run `npx playwright install chromium`. |
| Logged out right after logging in (Safari) | Set `COOKNOTE_SESSION_COOKIE_SECURE=false` in `.env` for local development and restart the backend. |
| Login answers "Too many attempts" | Login protection blocked the username or client after repeated failures. Wait for the block to end (default 15 minutes) or restart the backend, which clears the counters. |
| Backend fails: `COOKNOTE_PHOTO_STORAGE_DIR: the photo folder … cannot be created or written to` | The folder is not writable or its path is invalid. Point `COOKNOTE_PHOTO_STORAGE_DIR` in `.env` at a writable folder. |

## 📖 Documentation

| Document | Purpose |
|---|---|
| [Product requirements](docs/product/requirements.md) | MVP scope, functional requirements, business rules, exclusions |
| [Architecture decisions](docs/adr/README.md) | Technology and architecture decision records |
| [Constitution](.specify/memory/constitution.md) | Permanent engineering principles |

## 📄 License

Not yet selected. A license will be chosen before any public release ([ADR-0010](docs/adr/0010-ci-and-license-deferred.md)).
