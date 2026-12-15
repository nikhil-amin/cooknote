# CLAUDE.md

Working instructions for AI assistants in this repository.

## Read first

1. [.specify/memory/constitution.md](.specify/memory/constitution.md): engineering principles; wins any conflict.
2. [docs/product.md](docs/product.md): what to build, rules, and what never to build.
3. [docs/architecture.md](docs/architecture.md): code layout, key flows and decisions.
4. [docs/testing.md](docs/testing.md): test suites and the simulated AI provider.

If two of these disagree, tell the owner instead of working around it.

## Commands

| Purpose | Command | Folder |
|---|---|---|
| Start / stop everything | `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1` / `stop-local.ps1` | root |
| Database up / reset (deletes data) | `docker compose up -d --wait` / `docker compose down -v` | root |
| Run backend (8080) | `.\mvnw spring-boot:run` | `backend/` |
| Backend tests + format check | `.\mvnw verify` (format: `.\mvnw spotless:apply`) | `backend/` |
| Run frontend (5173) | `npm ci`, then `npm run dev` | `frontend/` |
| Frontend checks | `npm test`, `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` |
| End-to-end tests | start the app with `start-local.ps1 -Simulated`, then `npm run test:e2e` | `frontend/` |
| Deployment script tests | `bash deploy/test/run-tests.sh` (needs bash, `jq`, `python3`; WSL on Windows) | root |
| Build the production images | `docker build -t cooknote-backend:local backend`, then the same for `frontend` | root |

Backend integration tests need Docker running. The owner works on Windows 11 with PowerShell,
JDK 25 and Node 26; Maven is used only through the wrapper.

## How work proceeds

- One Spec Kit feature at a time (`/speckit-specify` → `/speckit-plan` → `/speckit-tasks` →
  `/speckit-implement`), with owner review after the spec and after the plan.
- Each feature gets its own branch from an up-to-date `master` and reaches it by pull request.
- Commit or push only when the owner asks. Never merge a pull request, push to `master` or
  force-push.

## Rules

- Never build anything on the "Not in the MVP" list in `docs/product.md`.
- Never call a live AI API from tests or as an assistant. Tests use the simulated provider. Only
  the owner runs the accuracy evaluation or switches on a live provider.
- Never commit `.env` or any credential; only placeholder example config.
- The `deploy/` scripts are run against real AWS, a real server or real GitHub settings only by the
  owner. Assistants run them only against the pretend programs in `deploy/test/` (`run-tests.sh`).
- Never edit an applied Flyway migration; add a new one. Migrations only add (decision 0024): no
  rename or removal until the release after the one that stopped using it.
- Tests are mandatory. Run them before reporting, never claim they passed without running them,
  and report failures as they are.
- Keep backend code in its feature package, controllers thin and entities out of the API.
- Explain any new dependency or component; significant ones need an owner-approved decision in
  `docs/architecture.md`.
- Read a file before editing it. When behaviour or setup changes, update the docs in the same change.
- If something is unclear, ask one focused question.
