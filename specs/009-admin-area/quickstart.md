# Quickstart: Validating the Admin Area

**Feature**: 009-admin-area | Contracts: [admin-api.md](contracts/admin-api.md),
[ui-screens.md](contracts/ui-screens.md) | Data: [data-model.md](data-model.md)

## Prerequisites

- Docker Desktop running; JDK 25 and Node.js 26 as in `CLAUDE.md`.
- Root `.env` from `.env.example`, including the new admin lines (all empty or default at first).
- `npm ci` in `frontend/` and `npx playwright install chromium` once.

## One-time: create the first administrator (ADR-0012)

1. In `.env` set `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true`, `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME=<name>`
   and `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD=<password>` (registration rules apply; reserved names
   such as `admin` are refused).
2. Start the backend (`.\mvnw spring-boot:run` in `backend/`). The log shows
   `Admin bootstrap created administrator <name>` (the username only).
3. Stop it, set `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=false` and clear the password line.
4. For end-to-end tests only, set `COOKNOTE_E2E_ADMIN_USERNAME` and `COOKNOTE_E2E_ADMIN_PASSWORD`
   to the same administrator in `.env` (git-ignored).

## Automated checks

| Command | Directory | Covers |
|---|---|---|
| `.\mvnw verify` | `backend/` | Unit tests, Testcontainers ITs, Spotless |
| `npm run lint`, `npm run format:check`, `npm test`, `npm run build` | `frontend/` | Lint, format, component tests, type check and build |
| `npm run test:e2e` (app running, failure simulation on, step 4 above done) | `frontend/` | End-to-end, accessibility and keyboard checks |

## Tests mapped to success criteria

| Criterion | Proved by |
|---|---|
| SC-001 every admin capability refuses anonymous and `USER` callers | `AdminAccessIT`: each admin endpoint × {anonymous → 401, `USER` → 403, `ADMIN` → allowed}, bodies contain no admin data; `AdminRoleBoundaryIT`: an `ADMIN` gets 403 on every user endpoint (submissions, recipes, visibility, photos change, bookmarks, username, deletion) and 200 on session, account and password change; `SecurityFilterChainIT` extended |
| SC-002 journey §7.8 | e2e `admin-retry.spec.ts` (research R15) |
| SC-003 failed submission reached and retried in ≤ 4 interactions, < 1 min | `admin-retry.spec.ts` counts interactions: dashboard Failed link → submission row → Retry analysis |
| SC-004 one audit entry per action, no content | `AuditLogIT`: each action in the data-model table produces exactly one entry with the expected columns, also for refusals; rows cannot be updated or deleted; `AuditLogTest` (the API accepts only enums, IDs and codes); `SensitiveLoggingIT` extended (no text, detail, password in entries or logs) |
| SC-005 no draft, recipe or photo in admin responses | `AdminSubmissionApiIT`: ready submission has no `draft`; `SAVED` → 404 identical to unknown; JSON of every admin response checked for draft, recipe name and photo URL strings seeded in the data |
| SC-006 exact figures; pages within 2 s at 10,000 users / 100,000 submissions | `AdminDashboardIT` (exact counts per role, visibility, status); `AdminPerformanceIT` (seeded data, dashboard and each status list first and later pages, 95th percentile < 2 s, plan uses `submission_status_changed_idx`) |
| SC-007 one administrator after repeated and concurrent starts; no password in output | `AdminBootstrapIT`: off → none; on → one, audit entry; on again → skipped; two concurrent runs → one; invalid inputs → startup failure message; captured output has no password; `AdminBootstrapFailureAnalyzerTest` |
| SC-008 simultaneous owner and admin retries start one analysis | `AdminRetryIT`: owner and admin, and two admins, retry together 50 times → exactly one new attempt each time |
| SC-009 accessibility and keyboard | `accessibility.spec.ts` and `keyboard.spec.ts` extended with dashboard, each list status, details with attempts, no-access screen |

Further tests per the constitution:

- **Unit**: `AdminRetryThrottleTest` (window, limit, wait seconds), `AdminPropertiesTest`,
  `AttemptTrigger` mapping, `UserAccount.newAdmin`.
- **Integration**: `AdminRetryIT` (accepted 202 with `ADMIN_RETRY` attempt and admin ID; owner
  `retriesUsed` and cooldown unchanged; works at the owner limit; 200 when queued; 409 ready; 404
  saved and unknown; 429 over limit; the worker completes and the owner sees the draft; recovery of
  an interrupted admin attempt), `AdminSubmissionListIT` (one status only, order, keyset paging
  without repeats while statuses change, validation errors, `SAVED` refused), `AdminSubmissionApiIT`
  (detail members, attempt history with admin username, plain text preserved), `AdminSignInIT`
  (standard login answers `role`; failed logins identical for admin and user; sign-in, sign-out and
  password change audited), `FlywayMigrationIT` (version 11, constraints, trigger), `ApiDocsIT`
  (admin endpoints documented), existing account, submission and recipe ITs still pass with the new
  role rules.
- **Component**: `RequireAdmin`, `NoAccessPage`, `AdminLayout`, `AdminDashboardPage`,
  `AdminSubmissionsPage`, `AdminSubmissionPage` (each retry outcome, polling, not found),
  `RequireAuth` / `RequireAnonymous` / `OpenLayout` for administrators, `LoginPage` redirect by role,
  `safeReturnTo` admin routes.

## Manual walk-through (about 10 minutes)

1. `docker compose up -d --wait` (root), `.\mvnw spring-boot:run` (`backend/`), `npm run dev`
   (`frontend/`), with failure simulation on and an administrator created as above.
2. Register **ana**, add a recipe whose text contains a line `#fake:provider-error`. Wait for
   Failed; retry until the limit is reached (or wait out the cooldown once).
3. Open `/admin` while signed in as ana → "You don't have access to this page". Log out.
4. Sign in on the normal login screen as the administrator → the dashboard opens. Failed shows at
   least 1.
5. Select the Failed figure → the list shows ana's submission with its preview and attempts. Open
   it → full text, each attempt with category and detail.
6. Select **Retry analysis** → "Analysis queued again";
   the status moves to In progress and back to Failed (the directive always fails). The attempt
   list shows "Admin retry by <admin>".
7. Open `/`, `/saved` or `/recipes/new` as the administrator → back to the dashboard. Open
   `/explore` → public recipes with "Admin area" and "Log out", no save buttons.
8. Change the administrator's password at `/admin/password`; log out; sign in with the new one.
9. Query the audit log in the database:
   `docker compose exec postgres psql -U cooknote -c "SELECT occurred_at, action, outcome, reason FROM audit_entry ORDER BY occurred_at"`
   → bootstrap, sign-ins, views, retries, password change, sign-outs; no text.
10. Sign in as ana and delete the account; the audit entries for ana's submission remain.
