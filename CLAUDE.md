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

- Project foundation (feature `001-project-foundation`) in place: Spring Boot 4.2 backend in
  `backend/` (package `com.nikhilamin.cooknote`), React + Vite frontend in `frontend/`,
  PostgreSQL 18 via `compose.yaml`, Flyway baseline `V1` (no tables), `GET /api/v1/status`
  and a status page (now at `/status`).
- Accounts and authentication (feature `002-accounts-auth`): registration, login/logout,
  username and password change, account deletion. Package `com.nikhilamin.cooknote.account`;
  security config in `shared/security`. Endpoints `/api/v1/session` (GET/POST/DELETE),
  `POST /api/v1/accounts` and `/api/v1/account*` (see
  `specs/002-accounts-auth/contracts/accounts-api.md`). Server-side sessions in PostgreSQL via
  Spring Session JDBC (cookie `COOKNOTE_SESSION`, ADR-0006), SPA CSRF with the `XSRF-TOKEN`
  cookie and `X-XSRF-TOKEN` header, Argon2id password hashes, migrations `V2` (`user_account`)
  and `V3` (Spring Session tables). Frontend routes: `/`, `/login`, `/register`, `/account`,
  `/account/password`, `/account/delete`, `/status`.
- AI recipe creation (feature `003-ai-recipe-creation`, changed by `010` below): packages
  `com.nikhilamin.cooknote.submission` (submission job, worker, poller, recovery, retry; analyzer
  contract and `DraftValidator` in `submission.analysis`) and
  `com.nikhilamin.cooknote.recipe` (JPA `Recipe`). Endpoints
  `/api/v1/submissions` (POST, GET list), `/{id}` (GET, PUT, DELETE) and `/{id}/retry` (POST)
  — see `specs/003-ai-recipe-creation/contracts/submissions-api.md`. Migrations `V4`
  (`submission`, `analysis_attempt`) and `V5` (`recipe`, `recipe_ingredient`, `recipe_step`).
  Analysis runs in the background (poller + `analysisExecutor`, ADR-0007); the frontend polls.
  Frontend routes `/recipes/new` and `/in-review/:id`
  (`frontend/src/features/submissions`).
- Recipe management (feature `004-recipe-management`), in the `recipe` package. Endpoints
  `GET /api/v1/recipes` (`q`, `classification`, `sort`, `page`, `size`) and `GET`/`PUT`/`DELETE`
  `/api/v1/recipes/{id}` — see `specs/004-recipe-management/contracts/recipes-api.md`. Edits send
  the recipe `version`; a stale one is answered 409. Deleting a recipe also deletes its source
  submission and attempts in the same transaction (ADR-0011 note): `recipe` publishes
  `RecipeDeleted`, which `submission` handles. Migration `V6` (list indexes). My Recipes is the
  home screen (`/`), with `/recipes/:id` and `/recipes/:id/edit`
  (`frontend/src/features/recipes`). All signed-in routes share `SignedInLayout` (skip link and
  main navigation). The recipe editor used by edit
  is in `frontend/src/components/recipe-editor`.
- Publishing and Explore (feature `005-publishing-explore`), in the `recipe` package.
  `PUT /api/v1/recipes/{id}/visibility` (owner only) switches `PRIVATE`/`PUBLIC` without changing
  the recipe `version`. Anonymous `GET /api/v1/public/recipes` (`q`, `classification`, `cursor`,
  `size`; keyset paging, newest published first) and `GET /api/v1/public/recipes/{id}` return only
  public recipes, never owner or submission data — see
  `specs/005-publishing-explore/contracts/`. Migration `V7` (`visibility`, `published_at`,
  `pg_trgm`, two partial indexes). Frontend routes `/explore` and `/recipes/:id` are open to
  everyone (`OpenLayout` picks `SignedInLayout` or `PublicLayout`); signed-out `/` goes to
  `/explore`; the main navigation has an Explore entry (`frontend/src/features/explore`).
- Saved recipes (feature `006-saved-recipes`), package `com.nikhilamin.cooknote.bookmark`.
  Signed-in `GET /api/v1/bookmarks` (`cursor`, `size`; newest saved first) and
  `GET`/`PUT`/`DELETE /api/v1/bookmarks/{recipeId}`; only other users' public recipes can be saved
  — see `specs/006-saved-recipes/contracts/bookmarks-api.md`. Migration `V8` (`bookmark`). Making
  a recipe private removes its bookmarks in the same transaction (`recipe` publishes
  `RecipeMadePrivate`, which `bookmark` handles); recipe and account deletion remove them by
  cascade. The paging cursor shared with Explore is `shared/web/KeysetCursor`. Frontend route
  `/saved` and the save control on the public recipe view (`frontend/src/features/saved`).
- Public user profiles (feature `007-public-profiles`), package `com.nikhilamin.cooknote.profile`
  (read-only, no tables of its own; reads accounts and public recipes). Anonymous
  `GET /api/v1/public/profiles/{username}` (username and published-recipe count) and
  `GET .../{username}/recipes` (`cursor`, `size`; newest published first); unknown, malformed,
  deleted and non-`USER` addresses are all 404 `PROFILE_NOT_FOUND` — see
  `specs/007-public-profiles/contracts/profiles-api.md`. Migration `V9` (partial index for one
  user's public recipes). Frontend routes `/cooks/:username` (open to everyone) and `/profile`
  (signed in; own public profile plus Account settings and Log out), in
  `frontend/src/features/profile`. Creator usernames link to the profile. Profile replaces Account
  in the main navigation; Log out is on `/profile` and `/account` (`useLogOut`).
- Recipe photos (feature `008-recipe-photos`), package `com.nikhilamin.cooknote.photo`. One
  optional finished-dish photo per recipe: added on Add Recipe or Recipe in review (stored for
  the entry, see `010`) or from recipe details (`PUT`/`DELETE /api/v1/recipes/{id}/photo`; the recipe
  `version` is unchanged). JPEG, PNG or WebP up to 5 MiB and 40 MP, checked by content, converted to
  two metadata-free WebP files (display ≤1600 px, thumbnail ≤400 px) with the native
  `webp-imageio` library (ADR-0015; the JVM runs with `--enable-native-access=ALL-UNNAMED`). Files
  live under `COOKNOTE_PHOTO_STORAGE_DIR` (default `../data/photos`, i.e. root `data/photos`,
  git-ignored) as `{owner}/{recipe}/{photoId}-{display|thumbnail}.webp`; written before the row,
  removed only after commit (or after rollback for an unsaved change). `GET
  /api/v1/photos/{photoId}/{display|thumbnail}` is open to all but serves a photo only while its
  recipe is public or to its owner; every refusal is the same 404 `PHOTO_NOT_FOUND` — see
  `specs/008-recipe-photos/contracts/photos-api.md`. Image GETs never set the CSRF cookie
  (`shared/security/ImageRequestsCsrfTokenRepository`). Migration `V10` (`recipe_photo`). Recipe
  and account deletion remove the files after commit (`account` now publishes `AccountDeleted`);
  an hourly `PhotoSweeper` removes orphans older than 1 h. Every recipe response and card has a
  nullable `photo` member. Frontend: shared components in `frontend/src/components/photo`
  (`PhotoPicker`, `PhotoThumbnail`, `RecipePhotoImage`), `PhotoSection` and `RemovePhotoDialog` on
  recipe details; the edit page has no photo controls.
- Admin area (feature `009-admin-area`), packages `com.nikhilamin.cooknote.admin` and `audit`.
  `/api/v1/admin/**` requires role `ADMIN`; `GET /api/v1/account` and `PUT /api/v1/account/password`
  any signed-in account; every other non-public endpoint requires `USER` (an administrator is not a
  user). Account and session responses carry `role`. Endpoints `GET /api/v1/admin/dashboard`,
  `GET /api/v1/admin/submissions` (`status`, `cursor`, `size`), `GET .../{id}` and
  `POST .../{id}/retry`, plus the unaudited `GET .../{id}/status` that the details page polls (it
  re-reads the audited details only when the status changes) — see
  `specs/009-admin-area/contracts/admin-api.md`. Administrators see only
  unfinished submissions, never drafts, saved recipes or photos. An admin retry uses trigger
  `ADMIN_RETRY`, leaves the owner's retry count alone and is rate limited per administrator
  (`COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE`). Sign-in, sign-out, password change, viewing a
  submission, retries and the bootstrap are written to the append-only `audit_entry` table
  (`AuditLog`; enums, IDs and codes only, never content). Migration `V11`. The first administrator
  comes from the opt-in `AdminBootstrap` runner (ADR-0012, `COOKNOTE_ADMIN_BOOTSTRAP_*`). Frontend
  routes `/admin`, `/admin/submissions`, `/admin/submissions/:id`, `/admin/password`
  (`frontend/src/features/admin`, own `AdminLayout`). End-to-end admin tests need
  `COOKNOTE_E2E_ADMIN_USERNAME`/`PASSWORD`.
- Guided recipe creation (feature `010-guided-recipe-creation`, constitution 2.0.0). The user
  writes a title, ingredients and method, with an optional photo; a successful analysis saves a
  private recipe in the same transaction, with no review step. An unfinished entry is
  `PENDING_ANALYSIS`, `PROCESSING` or `FAILED`; its owner can change (`PUT`, multipart `entry` and
  optional `photo`, stale `version` answered 409) or delete it except while `PROCESSING` — see
  `specs/010-guided-recipe-creation/contracts/`. Migration `V12`: `title`, `ingredients_text`,
  `planned_recipe_id` (the future recipe ID and photo folder), `submission_photo`; drafts that
  were waiting for review became private recipes. A database trigger keeps the texts unchanged
  while an entry is analysed or saved. Frontend: `RecipeEntryForm` on `/recipes/new` and
  `/in-review/:id`; My Recipes shows an In review group and a Public/Private switch on each card
  (`features/recipes`); `/submissions*` redirect.
- UI redesign (feature `011-ui-redesign`, presentation only, ADR-0016): the "Seed packet" design
  system. Tokens in `frontend/src/styles/tokens.css` (colour roles, four type sizes, space, radius,
  lines, shadows, layout, motion; no raw colours or font sizes elsewhere), base rules in
  `global.css`, shared component classes in `components.css`, bundled fonts (Bricolage Grotesque
  and Barlow Semi Condensed from `@fontsource`, `fonts.css`, ≤ 150 KB). Shared components
  `Icon`, `FoodMark`, `StateBadge`, `InfoStrip` and `EmptyState` in `frontend/src/components`;
  recipe cards are packet cards (`RecipeCard`, `PublicPacketCard` for Explore, Saved and
  profiles). Phones get a bottom tab bar, desktops a sticky top bar. A missing card value reads
  "Not given". `DESIGN.md`, `PRODUCT.md` and `.impeccable/` hold the Impeccable design record;
  `e2e/visual-layout.spec.ts` checks the phone layout and the accessibility scans run at
  320, 390 and 1280 px.
- Live AI analysis (feature `012-live-ai-analyzer`, ADR-0017; provider handling changed by `013`
  below). The prompt and output schema are in `resources/submission/prompts`. Migration `V13`
  (`analysis_usage`: tokens, prices and estimated cost per attempt, no text, kept when recipes and
  accounts are deleted). Limits, decided when an attempt is claimed (`submission.usage.AiLimits`): a
  monthly budget (`ANALYSIS_PAUSED` on retry) and a daily number per user
  (`DAILY_ANALYSIS_LIMIT_REACHED`); title, ingredients and method are at most 12,000 characters
  together. The admin dashboard has an `ai` object. A provider failure is one recorded attempt with
  no retry; a reply with no content is `UNEXPECTED_FORMAT` with an estimated cost (ADR-0017 note).
- Provider-agnostic AI (feature `013-provider-agnostic-ai`, ADR-0018). `COOKNOTE_ANALYZER` is
  empty (default; see `014`), `openai` (any OpenAI-compatible service, such as Groq or Ollama),
  `anthropic` (`claude` still works) or the ID of a provider whose Spring AI starter was added to
  `backend/pom.xml`; switching among the included ones needs `.env` only
  (`COOKNOTE_AI_MODEL`, `_BASE_URL`, `_API_KEY`; see
  `specs/013-provider-agnostic-ai/contracts/configuration.md`). `AnalyzerDefaults` maps those to the
  chosen provider's Spring AI properties, and `ChatModelRecipeAnalyzer` uses only the neutral
  `ChatModel`: no provider types in `src/main`. Migration `V14` (`analysis_usage.provider`).
  `GET /api/v1/submissions/settings` returns `aiProvider` and `aiLocal` for the form's notice. Tests
  use `StubOpenAiServer` and `StubAnthropicServer`, never a live API.
- No fake analyzer (feature `014-remove-fake-analyzer`, ADR-0019, constitution 3.0.0). With
  `COOKNOTE_ANALYZER` empty or `none` (the old `fake` too, with a startup warning) AI analysis is
  **not set up**: no attempt is claimed, entries stay `PENDING_ANALYSIS` and are analysed once a
  provider is configured, and retries are 503 `ANALYSIS_NOT_CONFIGURED`. The submission settings and
  the admin dashboard `ai` object say whether it is set up, and the UI shows a notice. Tests use a
  simulated provider: `SimulatedRecipeAnswers` behind `StubOpenAiServer` in the `test` profile
  (`cooknote.test.simulated-provider`), and `frontend/e2e/simulated-provider` (`npm run
  e2e:provider`) for end-to-end runs, which stop unless the app uses it. `#sim:<mode>[-once]` lines
  in recipe text make either one fail.
- API errors use RFC 9457 problem details under `/api/v1` (ADR-0014).
- Settings come from the root `.env` (git-ignored); every setting is listed in `.env.example`
  and in `specs/001-project-foundation/contracts/configuration.md`.

## Commands

Run from the directory shown. All commands are non-interactive.

| Purpose | Command | Directory |
|---|---|---|
| Start whole app (DB, backend and frontend in new windows) | `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1` | root |
| Stop whole app (keeps data) | `powershell -ExecutionPolicy Bypass -File scripts\stop-local.ps1` | root |
| Start database (waits until healthy) | `docker compose up -d --wait` | root |
| Stop database (keeps data) | `docker compose stop` | root |
| Reset database (deletes data) | `docker compose down -v` | root |
| Run backend (port 8080) | `.\mvnw spring-boot:run` | `backend/` |
| Backend tests (unit + Testcontainers ITs) + Spotless check | `.\mvnw verify` | `backend/` |
| Backend format check / apply | `.\mvnw spotless:check` / `.\mvnw spotless:apply` | `backend/` |
| Install frontend dependencies | `npm ci` | `frontend/` |
| Run frontend dev server (port 5173, proxies `/api`) | `npm run dev` | `frontend/` |
| Accuracy evaluation against the live model (**owner only**, costs money; needs `ANTHROPIC_API_KEY` in the environment) | `.\mvnw -Pai-eval test` | `backend/` |
| Frontend build | `npm run build` | `frontend/` |
| Frontend component tests | `npm test` | `frontend/` |
| Frontend lint / format check / format | `npm run lint` / `npm run format:check` / `npm run format` | `frontend/` |
| Install Playwright browser (once) | `npx playwright install chromium` | `frontend/` |
| Start whole app for end-to-end tests (simulated AI provider) | `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1 -Simulated` | root |
| End-to-end tests (app must be running with `-Simulated`) | `npm run test:e2e` | `frontend/` |

Backend integration tests need Docker Desktop running; they use a Testcontainers database
and the `test` profile, never the local database or `.env`.

## Local environment

- Windows 11. PowerShell is the primary shell; Spec Kit scripts are PowerShell
  (`.specify/scripts/powershell/`).
- Java: Oracle JDK 25 LTS in `C:\Program Files\Java\jdk-25.0.5.1`. Use the Maven Wrapper
  only; Maven is not installed globally.
- Node.js 26 (LTS), pinned in `.nvmrc` and enforced by `engines` + `engine-strict`.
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
- Never call the live AI API from automated tests or as an AI assistant; use a simulated
  provider (ADR-0019). Only the owner runs the live accuracy
  evaluation or switches a live provider on (ADR-0017, ADR-0018).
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

- Product decisions are listed in requirements §10. OD-01 and OD-03 to OD-10 are resolved
  (2026-12-10 to 2026-12-13; OD-01 by ADR-0017: Anthropic Claude Haiku 5.5 with cost limits, built
  in feature `012-live-ai-analyzer`; widened to any provider by ADR-0018); one remains open:
  - OD-02: license; not selected, required before any public release (ADR-0010).
- Feature 013: the owner has not yet tried a live provider by hand (Groq) or run the accuracy
  evaluation (`specs/013-provider-agnostic-ai/quickstart.md` §2 and §3).
- ADR-0016 (frontend design system) is Proposed until the owner accepts it.
- ADR-0019 (remove the fake analyzer) is Proposed until the owner accepts it.
- CI is deferred (ADR-0010).
- All nine critical journeys in requirements §7 run as automated end-to-end tests.
