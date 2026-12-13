# Implementation Plan: Admin Area

**Branch**: `009-admin-area` | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/009-admin-area/spec.md`

## Summary

CookNote gets its `ADMIN` role. The operator creates the first administrator with the opt-in local
bootstrap (ADR-0012). Administrators sign in on the normal login screen and are sent to `/admin`
(OD-10). An administrator account can do nothing else: every user endpoint refuses it. In the admin
area an administrator sees four dashboard figures, lists unfinished submissions by status, opens
one to read its original text and attempt history with technical failure details, and retries a
failed one. Admin retries skip the owner's cooldown and limit, are idempotent with owner retries
and are rate-limited per administrator. Saved submissions, drafts, recipes and photos never reach
an administrator. Every administrator action is recorded in an append-only audit table in the same
transaction as the action.

**Backend** (research R1–R17):
- **New packages**: `admin` (controllers, dashboard and submission services, read-only query
  repository, retry throttle, settings, errors, DTOs) and `audit` (`AuditLog`, the table's only
  writer) (R1).
- **Authorization**: `/api/v1/admin/**` needs `ADMIN`; `GET /account` and `PUT /account/password`
  are open to both roles; every other protected endpoint now needs `USER` (R2).
- **Role in responses**: `AccountResponse` gains `role` (session, login, registration, account) (R3).
- **Admin retry**: new trigger `ADMIN_RETRY`; one conditional `FAILED → PENDING_ANALYSIS` update
  without owner conditions and without touching `retry_count` (R5); in-memory limit of 30 per
  minute per administrator (R6).
- **Visibility**: every admin query lists only the four unfinished statuses; `SAVED` and unknown
  are the same 404; no query selects the draft or joins recipes or photos (R7).
- **Endpoints**: `GET /admin/dashboard`, `GET /admin/submissions` (one status, keyset paging),
  `GET /admin/submissions/{id}`, `POST /admin/submissions/{id}/retry` (R8–R10).
- **Audit log**: table `audit_entry`, no foreign keys, append-only trigger; written in the action's
  transaction, refusals in their own; the method accepts only enums, IDs and error codes (R11).
- **Bootstrap**: `AdminBootstrap` runner in `account`, advisory lock, registration rules, startup
  stops with a clear failure analysis on bad input (R12).
- **Migration `V11`**: role and trigger checks widened, one index, the audit table (data-model.md).
- **Settings**: three bootstrap settings, `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE`, and two
  Playwright-only admin credentials (R13).

**Frontend** (R4, R16): `role` in the auth context; role-aware `RequireAuth`, `RequireAnonymous`,
`OpenLayout` and login redirect; new `features/admin/` with `AdminLayout`, `RequireAdmin`,
`NoAccessPage`, dashboard, submission list and details pages; the change-password form reused at
`/admin/password`.

**Tests**: unit tests for the throttle, settings and role mapping; Testcontainers ITs for access
rules, bootstrap, dashboard, lists, details, retry, concurrency, audit, sign-in, migration and
performance; component tests; a new e2e spec for journey §7.8 plus accessibility and keyboard
checks. Mapping in [quickstart.md](quickstart.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: Spring Boot 4.2 (MVC, Security, `JdbcClient`, JPA), React 19, React
Router 8. **No new library** in either project.

**Storage**: PostgreSQL 18, migration `V11__admin.sql` (constraint changes, one index, table
`audit_entry`).

**Testing**: JUnit, AssertJ, Spring Boot Test with Testcontainers PostgreSQL; Vitest with Testing
Library; Playwright with axe.

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**: Dashboard and each list page within 2 s at 10,000 users and 100,000
submissions (SC-006): the dashboard is one statement of four counts; lists use keyset paging on
the new `(status, status_changed_at DESC, id DESC)` index; details are two indexed queries.

**Constraints**:
- **Spec decisions**: standard login with role redirect; admin-only accounts; saved submissions
  invisible to administrators (spec Clarifications).
- **Server-side enforcement only** (BR-10): URL role rules in one place; hidden controls are
  convenience.
- **No user content in audit entries or logs** (FR-019, NFR-SEC-08).
- **Audit with the action, or no action** (FR-020).
- **No admin creation path except the bootstrap** (§2, ADR-0012).

**Scale/Scope**: Local MVP.
- **Backend**: about 14 new classes in `admin`, 5 in `audit`, 3 in `account`; changes to
  `SecurityConfig`, `AccountResponse`, `SessionController`, `AccountService`, `UserAccount`,
  `SubmissionRepository`, `SubmissionService`, `AttemptTrigger`, `SubmissionEventLog`,
  `SecurityEventLog`, `StartupDiagnostics`; 1 migration; 4 new endpoints; 4 response bodies
  extended; 4 new settings (+2 for Playwright).
- **Frontend**: about 10 new and 10 changed modules, 4 new routes, 1 new e2e spec.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ New capabilities `admin` and `audit` (R1); the constitution itself names `admin`. Controllers delegate to services; responses are records. Dependencies `admin` → `submission`, `account`, `audit`; `account` → `audit`; no cycles; no new module |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; nothing speculative | ✅ | ✅ Every FR traces to FR-ADM-01 to -07, FR-SUB-05 to -08, §2, ADR-0012. No promotion, admin management, moderation, user suspension, audit viewer or analytics. No new library. One new setting beyond ADR-0012 (rate limit, required by FR-016) and two test-only settings (R13). See Complexity Tracking |
| III. Testing | Unit tests for rules and validation; Testcontainers ITs for persistence and API; component and e2e tests | ✅ | ✅ SC-001 to SC-009 mapped in [quickstart.md](quickstart.md); journey §7.8 is an e2e test that fails, not skips, when admin credentials are missing (R15) |
| IV. Security and privacy | Server-side authorization; validated input; private never visible; nothing sensitive in logs | ✅ | ✅ Role rules in `SecurityConfig` with a `USER` default (R2); identical 401/403 and 404 bodies; no role hint before login succeeds (R3); saved submissions, drafts, recipes and photos excluded in SQL (R7); audit and log inputs typed to exclude text (R11, R17); bootstrap password only from the git-ignored `.env`, never logged (R12) |
| V. Trustworthy AI | Original text immutable; admin actions never save or publish | ✅ | ✅ Admin retry only re-queues; the existing immutability trigger guards text and owner; the draft goes to the owner only (R5, FR-015) |
| VI. Data integrity | Flyway only; atomic operations; explicit concurrency; paginated lists | ✅ | ✅ V11 only. Admin retry is one conditional update, racing owner retries safely (R5). Bootstrap serialized by an advisory lock (R12). Audit written in the same transaction (R11). Lists keyset-paged in SQL with an index (R8) |
| VII. Local-first | No cloud; pinned tools; non-interactive commands; config from env | ✅ | ✅ All new settings in `.env.example` and the configuration contract; Playwright loads `.env` with Node's built-in loader; commands unchanged |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ OD-10 and the ADR-0012 question were decided at spec review; the owner approved all eight design decisions below on 2026-12-13 |

**Result**: PASS. The owner approved all decisions below on 2026-12-13. No principle is violated; the
Complexity Tracking entries are approved.

## Owner decisions at plan review (2026-12-13)

All eight items below were **approved** by the project owner.

1. **Audit log as a database table** `audit_entry`, append-only by trigger, no foreign keys so
   entries outlive their targets, with a fixed list of actions (R11, data-model.md). Opening a
   submission's details and refused retries are audited; listing and the dashboard are not; failed
   sign-ins are not (only logged), so nothing reveals an administrator before sign-in.
2. **`role` returned to the signed-in account** in session, login, registration and account
   responses (R3). This changes the 002 contract.
3. **User endpoints require `USER`**: administrators get 403 everywhere except session, `GET
   /account` and password change (R2). Existing ITs keep passing because test users are `USER`.
4. **Admin retry rate limit** `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE`, default 30, in memory per
   administrator (R6).
5. **Admin lists: one status at a time, keyset paging**, newest status change first, new index in
   V11 (R8).
6. **Bootstrap**: `ApplicationRunner` with an advisory lock; bad input stops startup with a
   failure analysis; a username already used by any account is refused (R12).
7. **End-to-end admin credentials** `COOKNOTE_E2E_ADMIN_USERNAME` / `_PASSWORD` in the git-ignored
   `.env`, loaded by `playwright.config.ts`; the admin journey fails with guidance if they are
   missing (R15).
8. **Administrators on open pages** see the public frame with "Admin area" and "Log out" and no
   save controls (R4).

No new ADR is proposed: the bootstrap follows ADR-0012, sessions ADR-0006, errors ADR-0014, and
the admin retry ADR-0007. ADR-0012 already records the spec-stage answers. `CLAUDE.md` ("Current
state"), the README (bootstrap runbook, as ADR-0012 requires), the 002 accounts contract and the
configuration contract are updated during implementation.

## Project Structure

### Documentation (this feature)

```text
specs/009-admin-area/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R17
├── data-model.md                # Phase 1: V11, audit_entry, invariants
├── quickstart.md                # Phase 1: bootstrap steps, tests ↔ success criteria, walk-through
├── contracts/
│   ├── admin-api.md             # Access rules, admin endpoints, changed endpoints, settings
│   └── ui-screens.md            # Routes, guards, layout, dashboard, list, details
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
backend/src/main/
├── java/com/nikhilamin/cooknote/
│   ├── admin/                                 # NEW capability
│   │   ├── AdminDashboardController.java      # GET /api/v1/admin/dashboard
│   │   ├── AdminSubmissionController.java     # GET list, GET {id}, POST {id}/retry
│   │   ├── AdminDashboardService.java
│   │   ├── AdminSubmissionService.java        # visibility rule, audit, throttle, delegates retry
│   │   ├── AdminQueryRepository.java          # JdbcClient: counts, list, detail, attempts
│   │   ├── AdminRetryThrottle.java            # sliding minute per administrator
│   │   ├── AdminProperties.java               # cooknote.admin.retry-limit-per-minute
│   │   ├── AdminErrors.java                   # ADMIN_RETRY_THROTTLED (+ reuses submission codes)
│   │   └── dto/AdminDashboard, AdminSubmissionPage, AdminSubmissionDetail, AdminAttempt
│   ├── audit/                                 # NEW capability
│   │   ├── AuditLog.java                      # record(...) MANDATORY; recordRefusal(...) REQUIRES_NEW
│   │   ├── AuditAction.java, AuditOutcome.java, AuditActorKind.java, AuditTargetType.java
│   │   └── AuditRepository.java
│   ├── account/
│   │   ├── AdminBootstrap.java                # NEW ApplicationRunner
│   │   ├── AdminBootstrapProperties.java      # NEW
│   │   ├── AdminBootstrapException.java, AdminBootstrapFailureAnalyzer.java   # NEW
│   │   ├── UserAccount.java                   # + ROLE_ADMIN, newAdmin(...)
│   │   ├── UserAccountRepository.java         # + existsByRole
│   │   ├── AccountService.java                # password change audited for administrators
│   │   ├── SessionController.java             # role in body; admin sign-in/out audited
│   │   ├── SecurityEventLog.java              # + ADMIN_BOOTSTRAP
│   │   └── dto/AccountResponse.java           # + role
│   ├── submission/
│   │   ├── AttemptTrigger.java                # + ADMIN_RETRY
│   │   ├── SubmissionRepository.java          # + adminRetry(...)
│   │   ├── SubmissionService.java             # + adminRetry(...)
│   │   └── SubmissionEventLog.java            # + ADMIN_RETRY_REQUESTED / _REFUSED
│   ├── shared/security/SecurityConfig.java    # role rules (R2)
│   └── shared/config/StartupDiagnostics.java  # bootstrap enabled yes/no
└── resources/
    ├── application.yaml                       # cooknote.admin.*, bootstrap properties
    ├── META-INF/spring.factories              # + AdminBootstrapFailureAnalyzer
    └── db/migration/V11__admin.sql

backend/src/test/java/com/nikhilamin/cooknote/
├── admin/   AdminAccessIT, AdminRoleBoundaryIT, AdminDashboardIT, AdminSubmissionListIT,
│            AdminSubmissionApiIT, AdminRetryIT, AdminPerformanceIT, AdminRetryThrottleTest,
│            AdminPropertiesTest, AdminTestSupport
├── audit/   AuditLogIT, AuditLogTest
├── account/ AdminBootstrapIT, AdminBootstrapFailureAnalyzerTest, AdminSignInIT; existing ITs
│            updated for `role`
└── shared/  FlywayMigrationIT (11), ApiDocsIT, SecurityFilterChainIT, SensitiveLoggingIT extended

frontend/
├── playwright.config.ts                       # load root .env if present
├── src/
│   ├── App.tsx                                # /admin routes
│   ├── auth/authContext.ts, AuthProvider.tsx  # + role
│   ├── auth/RequireAuth.tsx, RequireAnonymous.tsx, returnTo.ts (+ tests)   # role-aware
│   ├── components/OpenLayout.tsx, PublicLayout.tsx (+ tests)               # admin variant
│   ├── features/auth/LoginPage.tsx (+ test)   # redirect by role
│   ├── features/account/ChangePasswordPage.tsx (+ test)   # back/success destination prop
│   ├── features/saved/SaveRecipeButton.tsx    # not rendered for administrators
│   └── features/admin/                        # NEW
│       ├── AdminLayout.tsx, RequireAdmin.tsx, NoAccessPage.tsx
│       ├── AdminDashboardPage.tsx, AdminSubmissionsPage.tsx, AdminSubmissionPage.tsx
│       ├── adminApi.ts, adminMessages.ts, admin.css, testData.ts
│       └── *.test.tsx for each page and guard
└── e2e/
    ├── admin-retry.spec.ts                    # NEW: journey §7.8, access refusals
    ├── helpers.ts                             # + loginAsAdmin
    └── accessibility.spec.ts, keyboard.spec.ts   # + admin screens (SC-009)

Root: .env.example (+ 6 settings), specs/001-project-foundation/contracts/configuration.md,
specs/002-accounts-auth/contracts/accounts-api.md (role), README.md (bootstrap runbook), CLAUDE.md.
```

**Structure Decision**: The monorepo layout is unchanged. Backend work is two new capability
packages (`admin`, `audit`), the bootstrap in `account`, one new trigger and update in
`submission`, the role rules in `shared/security`, and one migration. Frontend work is a new
`features/admin` folder plus role awareness in the existing auth guards and layouts.

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| New `audit` package and `audit_entry` table with an append-only trigger | FR-ADM-05 requires an audit log; FR-020 requires it to commit with the action; it is written by both `account` and `admin` | Log lines are not transactional and are rotated away; putting it in `admin` creates a package cycle with `account` |
| `AdminRetryThrottle` and its setting | FR-016 and NFR-SEC-05 require a configurable per-administrator rate limit on retries | No limit contradicts NFR-SEC-05; a database counter adds writes for a single-process MVP |
| Playwright loads the root `.env`; two test-only settings | Journey §7.8 must sign in as an administrator of the running app (R15) | A test endpoint creating administrators is forbidden by ADR-0012; skipping the test leaves a critical journey unproved |
