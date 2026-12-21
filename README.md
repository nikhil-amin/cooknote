# CookNote

<img src="frontend/public/logo.svg" alt="CookNote logo: a recipe card taped to the counter, with a chilli" width="96">

A recipe notebook. You write a recipe in your own words; an AI model turns it into a structured,
private recipe that you can edit, publish and share. Anyone can browse public recipes; signed-in
users can save them and visit each cook's profile. An admin area shows figures and retries failed
analyses.

## Stack

| Part | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4, Maven Wrapper (`backend/`) |
| Frontend | React, TypeScript, Vite (`frontend/`) |
| Database | PostgreSQL 18 with Flyway, run by Docker Compose |
| AI | Any Spring AI chat model (OpenAI-compatible or Anthropic); none is set up by default |

How the code is organized: [docs/architecture.md](docs/architecture.md).
What the product does and does not do: [docs/product.md](docs/product.md).
How it looks: [DESIGN.md](DESIGN.md). The "Kitchen counter" look (handwritten titles, index
cards, spice covers, salt on publish) is decision 0025.

## Run it

You need Docker.

```powershell
docker compose up --build
```

Open <http://localhost:8081> once the three containers are healthy (`COOKNOTE_APP_PORT` changes the
port). `.env` is optional here: without it the app runs with the defaults and AI analysis off. These
are the production images, so rebuild with `--build` after a change. An AI service on
your own computer, such as Ollama, is `http://host.docker.internal:<port>/v1` from inside Docker.
`docker compose down -v` deletes all data.

## Development, with hot reload

You need JDK 25 (`JAVA_HOME` set), Node.js 26 (see [.nvmrc](.nvmrc)) and Docker Desktop running.
Maven is not needed; the backend uses `mvnw`. Commands below are PowerShell; on macOS or Linux
use `./mvnw`.

```powershell
Copy-Item .env.example .env      # then set COOKNOTE_DB_PASSWORD in .env
```

`.env` is read by Docker Compose, the backend and the Vite dev server. It is git-ignored; never
commit it. [.env.example](.env.example) describes every setting; only the database password is
required. On Safari, set `COOKNOTE_SESSION_COOKIE_SECURE=false` for local development only.

```powershell
docker compose up -d --wait db               # database only
cd backend;  .\mvnw spring-boot:run          # http://localhost:8080, API docs at /swagger-ui.html
cd frontend; npm ci; npm run dev             # http://localhost:5173
```

Flyway creates the schema on startup. Recipe photos are files, not in the database: in
`data/photos` here (set by `COOKNOTE_PHOTO_STORAGE_DIR`), and in a Docker volume when the whole app
runs in Docker. Both ways share the database, so run only one at a time.

## AI analysis

With `COOKNOTE_ANALYZER` empty, the app works but new recipes wait under **In review**. To analyse
them, set `COOKNOTE_ANALYZER` to `openai` (any OpenAI-compatible service, such as Groq or Ollama)
or `anthropic`, plus the model, address and key shown in `.env.example`, then restart the backend.
A hosted provider receives your recipe text and may cost money; the monthly budget and daily
per-user limits in `.env.example` cap that.

## First administrator

Registration only creates normal users. To create the first admin, set
`COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true` with `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME` and
`COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD` in `.env`, start the backend once, then set the flag back to
`false` and clear the password. The admin signs in on the normal login screen and lands on `/admin`.

## Tests

| What | Command | Folder |
|---|---|---|
| Backend unit and integration tests, plus format check | `.\mvnw verify` | `backend/` |
| Backend auto-format | `.\mvnw spotless:apply` | `backend/` |
| Frontend tests, lint, format check, build | `npm test`, `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` |

Integration tests start their own PostgreSQL with Testcontainers, so Docker must be running.
Tests never call a real AI service. The browser (end-to-end) tests run in CI on every pull request,
with a simulated AI provider; see [docs/testing.md](docs/testing.md).

## Live site and deployment

The live site runs on its own AWS Lightsail server, with recipe photos in a private S3 bucket. One
command (`deploy/setup.sh`) builds the whole setup, and every merge to `master` that passes the
checks is deployed automatically. There is no automatic rollback: if a release isn't healthy, the
Deploy run fails and GitHub emails you, and the site stays on that release until a fix is merged or
an earlier commit is deployed again. Setup, pausing to save money, access for helpers, restoring a
backup or a photo, and everyday server commands are all in [deploy/README.md](deploy/README.md).
Only the owner runs those scripts against AWS.

## License

The COOKNOTE LICENSE (MIT terms); see [LICENSE](LICENSE).
