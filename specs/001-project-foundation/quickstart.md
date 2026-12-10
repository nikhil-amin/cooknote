# Quickstart Validation: Project Foundation

A guide to prove the feature works end to end. Run from the repository root in PowerShell
unless noted. Exact commands are finalized in the README by this feature (FR-026).

## Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 25 (LTS) | `java -version` and `$env:JAVA_HOME` |
| Node.js | 26 (LTS) | `node -v` |
| Docker Desktop | running | `docker info` |

## 1. Configure

```powershell
Copy-Item .env.example .env      # then set COOKNOTE_DB_PASSWORD in .env
git status --short               # .env must NOT appear
```

## 2. Start the database (Story 1)

```powershell
docker compose up -d --wait
```

Expected: the command returns once PostgreSQL is healthy.

## 3. Start the backend (Story 1, Story 3)

```powershell
cd backend; .\mvnw spring-boot:run
```

Expected log lines: the active profile, the database host, port and name (no password), and
schema version `1`.

## 4. Start the frontend (Story 1)

```powershell
cd frontend; npm ci; npm run dev
```

Open `http://localhost:5173`. Expected: the CookNote name and tagline, Warm Cookbook
colours, and "Backend: running" and "Database: connected" in text.

## 5. Status and error contracts (Story 4)

| Request | Expected |
|---|---|
| `GET http://localhost:5173/api/v1/status` (through the proxy) | 200, body per [status-api](contracts/status-api.md) |
| `GET http://localhost:5173/api/v1/nope` | 404 `application/problem+json` per [error-format](contracts/error-format.md) |
| Open `http://localhost:8080/swagger-ui.html` | API docs list the status endpoint |

## 6. Degradation and recovery (edge cases, SC-004)

1. `docker compose stop`. Within 30 s the page shows "Database: unavailable", and the status
   endpoint returns 503 `DEGRADED`.
2. `docker compose up -d --wait`. Within 30 s the page shows healthy again.
3. Stop the backend. The page shows "Backend unreachable".

## 7. Automated tests (Story 2)

```powershell
cd backend;  .\mvnw verify                 # unit + Testcontainers ITs + spotless:check
cd frontend; npm test                      # Vitest, non-interactive
cd frontend; npm run lint; npm run format:check
cd frontend; npx playwright install chromium   # once
cd frontend; npm run test:e2e              # app from steps 2-4 must be running
```

Expected: every command exits 0, and none prompts for input. With Docker stopped,
`mvnw verify` fails fast with a Docker-not-available message.

## 8. Failure messages (edge cases)

| Action | Expected |
|---|---|
| Remove `COOKNOTE_DB_PASSWORD` from `.env`, start the backend | Startup fails, naming `COOKNOTE_DB_PASSWORD`; no secret printed |
| Start the backend with the database stopped | Startup fails: "Cannot reach PostgreSQL at localhost:5432 …" |
| Run `npm ci` on Node 22 | Fails with an unsupported-engine message naming Node 26 |
| Run `mvnw verify` with a non-25 JDK | Enforcer fails, naming Java 25 |

## 9. Repository hygiene (Story 5)

After all steps above plus opening the project in IntelliJ or VS Code:
`git status --short` shows no build output, `node_modules`, `.idea/`, `.env`, logs or
Playwright reports.
