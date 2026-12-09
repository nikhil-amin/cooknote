# CLAUDE.md — CookNote working instructions

CookNote is an AI-powered recipe notebook: users describe a recipe in natural language,
an analyzer turns it into a structured draft, and the user reviews and saves it.

## Read first

| Document | Use it for |
|---|---|
| [.specify/memory/constitution.md](.specify/memory/constitution.md) | Non-negotiable engineering principles. Highest authority. |
| [docs/product/requirements.md](docs/product/requirements.md) | What to build: requirement IDs, business rules, MVP exclusions, open decisions. |
| [docs/adr/](docs/adr/README.md) | Why the stack and architecture are what they are. |
| `specs/###-feature/` | The feature currently being built (spec, plan, tasks). |

If these documents conflict, the higher one in the list wins. Point out the conflict
to the owner; do not quietly work around it.

## Current state

- Pre-implementation: no application code exists yet. `backend/` and `frontend/` are
  created by feature `001-project-foundation`.
- Build, test and run commands will be added here by that feature.

## Local environment

- Windows 11. PowerShell is the primary shell; Spec Kit scripts are PowerShell
  (`.specify/scripts/powershell/`).
- Java: Oracle JDK 25 LTS in `C:\Program Files\Java\jdk-25.0.5.1`. Use the Maven Wrapper
  only; Maven is not installed globally.
- Node.js 22 / npm 11. The pinned Node version is decided in the foundation plan.
- Docker Desktop on WSL2. Local PostgreSQL runs through Docker Compose; Testcontainers
  requires Docker Desktop to be running.
- No cloud services, deployment targets or CI are in scope.

## How work proceeds

1. One Spec Kit feature at a time: `/speckit-specify` → `/speckit-clarify` (if needed) →
   `/speckit-plan` → `/speckit-tasks` → `/speckit-implement`.
2. Stop for owner review after the spec and again after the plan. Do not continue to the
   next stage without approval.
3. Each numbered feature has its own branch created from an up-to-date `master`
   (ADR-0013). Changes reach `master` only through a pull request.
4. Commit or push only when the owner asks. Never merge a pull request, push directly to
   `master`, or force-push.

## Rules

- Trace every piece of work to a requirement ID (`FR-…`, `BR-…`, `NFR-…`). If no
  requirement covers it, ask before building it.
- Never build anything on the MVP exclusions list (requirements §8), including unused
  tables, columns, flags or endpoints.
- Never call a paid or live AI API. Use the `FakeRecipeAnalyzer` (ADR-0005).
- Never commit credentials or `.env` files. Commit only example config with placeholders.
- Tests are mandatory (Constitution III). Run them before reporting results. Never say
  tests passed unless they were executed; report failures verbatim.
- Do not add a dependency, module, framework or infrastructure component without stating
  why it is needed. Significant decisions need a new ADR, accepted by the owner.
- If a requirement is ambiguous, ask one focused question. Record unresolved points as
  open decisions in the requirements document.
- Before editing an existing file, read it. Do not overwrite work you have not inspected.
- When an architectural decision changes, update the ADRs and this file in the same change.

## Open items

- ADR-0011 (data consistency) and ADR-0012 (first-admin bootstrap) are **Proposed**,
  not yet accepted.
- Open product decisions OD-01 to OD-10 are listed in requirements §10.
- License: not selected; required before any public release (ADR-0010).
