---

description: "Task list for feature 009 — Admin Area"
---

# Tasks: Admin Area

**Input**: Design documents from `specs/009-admin-area/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/admin-api.md](contracts/admin-api.md),
[contracts/ui-screens.md](contracts/ui-screens.md), [quickstart.md](quickstart.md),
[ADR-0012](../../docs/adr/0012-first-admin-bootstrap.md)

**Tests**: Mandatory (Constitution III).
- Each phase starts with its tests, and they must fail before that phase's implementation is done.
- Backend integration tests use Testcontainers (`test` profile) and `MutableTestClock`. Never use
  `@DirtiesContext`. All ITs share one database, so tests never assume empty tables: counts are
  compared as differences before and after, and audit entries are looked up by the test's own
  administrator ID or target ID.
- Administrators in tests are created by `AdminTestSupport` (T014) with a direct insert of an
  `ADMIN` row and an `{argon2}` hash, then signed in through `POST /api/v1/session`. This is
  test-only and never shipped (ADR-0012 forbids any admin-creation endpoint).

**Organization**: Tasks are grouped by user story (spec.md):
- **US1**: retry a failed AI analysis as an administrator (P1)
- **US2**: monitor AI analysis by status (P1)
- **US3**: sign in to and work in the admin area (P1)
- **US4**: see the dashboard (P2)
- **US5**: create the first administrator locally (P2)

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (a different file, and no dependency on an unfinished task).
- **[Story]**: The user story the task belongs to.
- Paths are from the repository root. Two abbreviations are used:
  - `…/cooknote/` means `backend/src/main/java/com/nikhilamin/cooknote/`;
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: A green baseline and the new settings.

- [X] T001 On branch `009-admin-area`, run:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`.

  Result: backend `verify` passed. Frontend lint, format and build passed; 517 of 518 tests passed,
  `ProfileView (14) > heads the page with the username as the server spells it, focused` failed in
  the full run and passed alone (14/14): intermittent, not caused by this feature, not fixed.

  Record any pre-existing failure verbatim before changing code. The known flake
  `SubmissionApiIT.previewIsCutAt120CodePointsWithAnEllipsis` is noted, not fixed.
- [X] T002 [P] Add the settings of research R13 (contracts/admin-api.md "Settings"):
  - `.env.example`: an "Admin area (feature 009)" block with comments:
    `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=false`, `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME=`,
    `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD=` (comment: secret, remove after the first run),
    `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE=30`, `COOKNOTE_E2E_ADMIN_USERNAME=`,
    `COOKNOTE_E2E_ADMIN_PASSWORD=` (Playwright only);
  - `backend/src/main/resources/application.yaml`: `cooknote.admin.retry-limit-per-minute`,
    `cooknote.admin.bootstrap.enabled`, `.username`, `.password`, each from its environment
    variable with the defaults above;
  - `backend/src/test/resources/application-test.yaml`: `cooknote.admin.bootstrap.enabled: false`
    and `cooknote.admin.retry-limit-per-minute: 100000`, so ITs that send many admin retries
    (T020) are never throttled; only `AdminRetryThrottleIT` (T022) sets a low limit;
  - `specs/001-project-foundation/contracts/configuration.md`: one row per setting (secret: yes
    for both passwords).
- [X] T003 [P] In `frontend/playwright.config.ts`, load the root `.env` with
  `process.loadEnvFile(...)` when the file exists (resolve the path from the config file's folder;
  ignore a missing file). No new dependency (research R15).

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Every story needs these:
- migration V11 (roles, trigger values, index, audit table);
- the `audit` capability;
- the `ADMIN` role in the account model and in responses;
- the role rules in `SecurityConfig`;
- the `ADMIN_RETRY` trigger;
- backend test helpers;
- role in the frontend auth state, the admin route frame and the no-access screen.

### Tests for the foundation ⚠️ (write first; they must fail)

- [X] T004 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java` for version 11
  (data-model.md):
  - the existing assertion that inserting role `ADMIN` fails (around line 340) becomes: `ADMIN`
    succeeds, any other role (for example `OWNER`) fails on `user_account_role_ck`
    (`user_account.role`);
  - `ADMIN_RETRY` is accepted, an unknown value refused, for `submission.next_attempt_trigger` and
    `analysis_attempt.trigger`;
  - index `submission_status_changed_idx` exists with columns `(status, status_changed_at DESC,
    id DESC)`;
  - `audit_entry`: each check constraint refuses a bad row (`audit_entry.actor_kind` with
    `audit_entry.actor_id`; `audit_entry.target_type` with `audit_entry.target_id`;
    `audit_entry.outcome` with `audit_entry.reason`; `audit_entry.reason` format;
    `audit_entry.action` values); `UPDATE` and `DELETE` of a row fail with "append-only";
    `TRUNCATE` works; no foreign key exists on `actor_id` or `target_id`.
- [X] T005 [P] Create `…/cooknote-test/audit/AuditLogTest.java` (unit): the `AuditLog` API accepts
  only `AuditAction`, `AuditOutcome`, `AuditActorKind`, `AuditTargetType`, UUIDs and an error code;
  a reason that does not match `^[A-Z_]{1,40}$` is refused with `IllegalArgumentException` before
  any SQL (data-model.md `audit_entry.reason`); `SUCCESS` with a reason and `REFUSED` without one
  are refused.
- [X] T006 [P] Create `…/cooknote-test/audit/AuditLogIT.java`:
  - `record` outside a transaction throws (propagation `MANDATORY`);
  - inside a transaction that rolls back, no row remains (FR-020);
  - `recordRefusal` commits even when the caller's transaction rolls back (`REQUIRES_NEW`);
  - columns are stored as given; `occurred_at` comes from the test clock;
  - entries outlive their targets (FR-019): record `SUBMISSION_VIEWED` and `RETRY_REQUESTED`
    entries for a test user's submission, delete that user's account through
    `POST /api/v1/account/deletion`, and assert both rows are still there, unchanged, with the
    deleted submission's ID in `target_id`.
- [X] T007 [P] Create `…/cooknote-test/admin/AdminRoleBoundaryIT.java` (FR-004, FR-007, research
  R2; contracts/admin-api.md "Access rules"):
  - an `ADMIN` session gets 403 `ACCESS_DENIED` on every user endpoint: `POST`/`GET
    /api/v1/submissions`, `GET /api/v1/submissions/{id}`, `POST …/{id}/retry`, `POST …/{id}/recipe`,
    `GET /api/v1/recipes`, `GET`/`PUT`/`DELETE /api/v1/recipes/{id}`, `PUT …/{id}/visibility`,
    `PUT`/`DELETE …/{id}/photo`, `GET /api/v1/bookmarks`, `GET`/`PUT`/`DELETE
    /api/v1/bookmarks/{id}`, `PUT /api/v1/account/username`, `GET
    /api/v1/account/username-availability`, `POST /api/v1/account/deletion`;
  - the same `ADMIN` gets 200 on `GET /api/v1/session`, `GET /api/v1/account` and the open
    endpoints (`/api/v1/public/recipes`, a public recipe, a public photo); a private photo is 404;
  - a `USER` and an anonymous caller on `GET /api/v1/admin/anything` get 403 and 401 with the
    existing bodies (no admin data).
- [X] T008 [P] Extend `…/cooknote-test/account/LoginLogoutIT.java` and
  `…/cooknote-test/account/RegistrationIT.java`: login, `GET /api/v1/session` and `GET
  /api/v1/account` answer `role` (`USER` for users, `ADMIN` for an administrator from T014);
  registration answers `role: USER`; a wrong password for an administrator and for a user produce
  byte-identical 401 bodies (FR-006, research R3).
- [X] T009 [P] Frontend tests first:
  - `frontend/src/auth/AuthProvider.test.tsx` (create if missing): `role` is read from the
    session body and set by `signedIn(username, role)`;
  - `frontend/src/features/admin/RequireAdmin.test.tsx`: loading → loading text; signed out →
    `/login?returnTo=/admin…`; `USER` → No access screen (heading "You don't have access to this
    page", link to My Recipes) and no admin request is made; `ADMIN` → children; a session that
    ends while in the admin area (the client's not-authenticated signal) →
    `/login?ended=1&returnTo=<admin path>` (spec US3 scenario 6, FR-017);
  - `frontend/src/features/admin/AdminLayout.test.tsx`: skip link, "CookNote admin", username,
    navigation items with `aria-current`, Log out calls `useLogOut`.

### Implementation for the foundation

- [X] T010 Create `backend/src/main/resources/db/migration/V11__admin.sql` with a header comment
  citing this feature's data-model.md, exactly as data-model.md specifies:
  - re-create `user_account_role_ck` (`user_account.role`);
  - re-create `submission_next_trigger_ck` (`submission.next_attempt_trigger`) and
    `analysis_attempt_trigger_ck` (`analysis_attempt.trigger`);
  - create index `submission_status_changed_idx`;
  - create table `audit_entry` with each column as data-model.md defines it: `audit_entry.id`,
    `audit_entry.occurred_at`, `audit_entry.actor_kind`, `audit_entry.actor_id` (no foreign key),
    `audit_entry.action`, `audit_entry.target_type`, `audit_entry.target_id` (no foreign key),
    `audit_entry.outcome`, `audit_entry.reason`; its check constraints; index
    `audit_entry_occurred_idx`; function and trigger `audit_entry_append_only`
    (`BEFORE UPDATE OR DELETE … FOR EACH ROW`).
- [X] T011 [P] Create the `audit` capability in `…/cooknote/audit/` (research R11):
  - enums `AuditAction`, `AuditOutcome`, `AuditActorKind`, `AuditTargetType` with exactly the
    values of data-model.md `audit_entry.action`, `audit_entry.outcome`, `audit_entry.actor_kind`,
    `audit_entry.target_type`;
  - `AuditRepository` (`JdbcClient` insert only; no update, delete or select methods);
  - `AuditLog` with `record(actorKind, actorId, action, targetType, targetId)` for successes
    (`@Transactional(propagation = MANDATORY)`) and `recordRefusal(..., reason)`
    (`REQUIRES_NEW`). Before writing it validates, as data-model.md defines them: the
    `audit_entry.reason` format and its pairing with `audit_entry.outcome`; the
    `audit_entry.actor_id` pairing with `audit_entry.actor_kind`; the `audit_entry.target_id`
    pairing with `audit_entry.target_type`. `audit_entry.id` from `UUID.randomUUID()`,
    `audit_entry.occurred_at` from the `Clock`. Javadoc states that only enums, IDs and error
    codes can be passed (FR-019).
- [X] T012 Account model and responses (research R3; data-model.md `user_account.role`):
  - `…/cooknote/account/UserAccount.java`: `ROLE_ADMIN = "ADMIN"`, `newAdmin(username, hash,
    createdAt)`, `isAdmin()`;
  - `…/cooknote/account/UserAccountRepository.java`: `existsByRole(String role)`;
  - `…/cooknote/account/AccountPrincipal.java`: `isAdmin()`;
  - `…/cooknote/account/dto/AccountResponse.java`: add `role`; update its Javadoc;
  - `…/cooknote/account/dto/SessionResponse.java`, `SessionController.java`,
    `RegistrationController.java`, `AccountController.java` and `AccountService.currentUsername`
    (or a new `currentAccount`) so every `AccountResponse` carries the stored role.
- [X] T013 Role rules in `…/cooknote/shared/security/SecurityConfig.java` (research R2): after the
  existing `permitAll` rules add `/api/v1/admin/**` → `hasRole("ADMIN")`; `GET /api/v1/account`
  and `PUT /api/v1/account/password` → `authenticated()`; change `anyRequest()` to
  `hasRole("USER")`. Update the class comment. Extend `…/cooknote-test/shared/security/SecurityFilterChainIT.java`
  with the rule order.
- [X] T014 [P] Create `…/cooknote-test/admin/AdminTestSupport.java`: `newAdmin(port, jdbc,
  passwordEncoder, prefix)` inserts an `ADMIN` row with a unique username and returns a signed-in
  `ApiClient`; `adminId(...)`; `auditEntries(jdbc, actorId)` and `auditEntriesFor(jdbc, targetId)`
  returning rows in time order; `failedSubmission(...)` builds on `SubmissionTestSupport` with
  `#fake:provider-error` (or `-once`) text and waits for `FAILED`.
- [X] T015 Add `ADMIN_RETRY` to `…/cooknote/submission/AttemptTrigger.java` (data-model.md
  `submission.next_attempt_trigger`, `analysis_attempt.trigger`); check every `switch` over the
  enum (worker, attempt repository, owner response mapping) still compiles and treats it like the
  other triggers.
- [X] T016 Frontend role state:
  - `frontend/src/auth/authContext.ts`: `role: 'USER' | 'ADMIN' | null`; `signedIn(username,
    role)`;
  - `frontend/src/auth/AuthProvider.tsx`: read `account.role`;
  - every `signedIn(...)` caller (`LoginPage`, `RegistrationPage`, account username change) passes
    the role from the response;
  - `frontend/src/test/renderRoute.tsx` and test data helpers: allow a signed-in role.
- [X] T017 Create the admin frame in `frontend/src/features/admin/` (contracts/ui-screens.md
  "AdminLayout", "No access"; research R16):
  - `RequireAdmin.tsx`, `NoAccessPage.tsx` (rendered inside `SignedInLayout` for a `USER`),
    `AdminLayout.tsx` (skip link, header, `<nav aria-label="Admin">`, `<Outlet/>`), `admin.css`
    (tokens only), `adminApi.ts` (typed `getJson`/`postJson` wrappers, empty for now),
    `adminMessages.ts`, `testData.ts`;
  - `frontend/src/App.tsx`: an `/admin` route branch `RequireAdmin` → `AdminLayout` with a
    placeholder index page (replaced in US4).
- [X] T018 Run `.\mvnw verify` (backend) and `npm test` (frontend); T004–T009 pass and all
  existing tests still pass with the new role rules. Fix any existing test that signed in an
  account without the `USER` role.

**Checkpoint**: Roles are enforced, the audit log can be written, and the admin frame exists.

---

## Phase 3: User Story 1 - Retry a failed AI analysis as an administrator (Priority: P1) 🎯 MVP

**Goal**: An administrator opens a failed submission, sees its text and attempt history with
technical details, and retries it; the owner gets the draft.

**Independent Test**: With failure simulation on, make a submission fail and exhaust the owner's
retries; as an administrator open `/admin/submissions/{id}`, check the details, retry, and confirm
the owner sees a ready draft, the attempt is recorded as an admin retry, and the audit log has the
view and the retry.

### Tests for User Story 1 ⚠️ (write first; they must fail)

- [X] T019 [P] [US1] Create `…/cooknote-test/admin/AdminSubmissionApiIT.java` (FR-013, FR-014;
  contracts/admin-api.md `GET /api/v1/admin/submissions/{id}`):
  - a failed submission answers every member, attempts ordered by number with trigger, outcome,
    category and detail; an `ADMIN_RETRY` attempt carries the administrator's current username;
    other triggers `null`;
  - the original text with markup characters, line breaks and emoji comes back byte-identical;
  - a ready submission has no `draft` member and the body contains none of the seeded draft's
    ingredient names;
  - `SAVED`, unknown and malformed IDs answer byte-identical 404 `SUBMISSION_NOT_FOUND` bodies;
  - one `SUBMISSION_VIEWED` audit entry per successful read (`SUCCESS`, target = submission) and a
    `REFUSED` entry with `SUBMISSION_NOT_FOUND` for a 404.
- [X] T020 [P] [US1] Create `…/cooknote-test/admin/AdminRetryIT.java` (FR-015, FR-016; research R5;
  contracts/admin-api.md `POST …/retry`):
  - 202, status `PENDING_ANALYSIS`, `submission.next_attempt_trigger = ADMIN_RETRY` and
    `next_attempt_triggered_by` = the administrator; after the worker runs, the new
    `analysis_attempt.trigger` is `ADMIN_RETRY` with `triggered_by` = the administrator;
  - the owner's `retry_count` and the owner response's `retriesUsed` are unchanged; works with
    `COOKNOTE_SUBMISSION_MAX_RETRIES` reached and inside the owner cooldown;
  - `-once` failure text: after the admin retry the owner sees `ANALYSIS_READY` with a draft; no
    recipe row exists (FR-SUB-08);
  - already `PENDING_ANALYSIS` or `PROCESSING` → 200, nothing changed; `ANALYSIS_READY` → 409
    `SUBMISSION_STATUS_CONFLICT` with `currentStatus`; `SAVED` and unknown → 404;
  - an expired lease after an admin retry is recovered as for owner retries;
  - concurrency (SC-008): 50 rounds each of owner + admin and admin + admin retrying the same
    failed submission at once → exactly one new attempt per round. Each round uses a **fresh**
    failed submission (owner retries are limited to 5 per submission), and for owner + admin
    rounds the `MutableTestClock` is first moved past the owner cooldown so the owner's retry is
    allowed and genuinely races the admin's;
  - audit: one `RETRY_REQUESTED` per request; `SUCCESS` for 202 and 200, `REFUSED` with the code
    otherwise.
- [X] T021 [P] [US1] Create `…/cooknote-test/admin/AdminRetryThrottleTest.java` (unit, research
  R6): with limit 3 the fourth request within a minute is refused with the right whole seconds to
  wait; requests leave the window after 60 s; administrators are counted separately; and
  `…/cooknote-test/admin/AdminPropertiesTest.java`: default 30, values below 1 refused at
  startup binding.
- [X] T022 [P] [US1] Create `…/cooknote-test/admin/AdminRetryThrottleIT.java` (its own test property, so
  it does not share a context with T020): with `cooknote.admin.retry-limit-per-minute=2`,
  the third request answers 429 `ADMIN_RETRY_THROTTLED`,
  `retryAfterSeconds` and `Retry-After`, nothing changes, and a `REFUSED` audit entry is written.
- [X] T023 [P] [US1] Create `frontend/src/features/admin/AdminSubmissionPage.test.tsx`
  (contracts/ui-screens.md "Submission details"): summary, original text as text (a `<b>` in the
  text is shown literally), attempt table with trigger labels including "Admin retry by …"; the
  Retry button only for Failed; each outcome (202 → message, refresh and polling until Failed or
  Ready; 200; 409; 404 → not-found state; 429 with seconds) announced in the live region; no draft
  for Ready; back link keeps the status; a network failure while loading or retrying shows the
  friendly connection message with Try again and no partial data (FR-017).

### Implementation for User Story 1

- [X] T024 [US1] `…/cooknote/submission/SubmissionRepository.java`: add `adminRetry(id, adminId,
  now)` exactly as research R5 (one conditional update, no `owner_id` condition, `retry_count`
  untouched; sets `submission.next_attempt_trigger` and `submission.next_attempt_triggered_by`
  per data-model.md) and `findForAdmin(id)` returning the row only in the four visible statuses
  (research R7).
- [X] T025 [US1] `…/cooknote/submission/SubmissionService.java`: add `adminRetry(adminId, id)`
  returning the existing `RetryOutcome`-style result (accepted, already queued) or throwing
  `SubmissionStatusConflictException` / `SubmissionNotFoundException` (for `SAVED` too); add
  `ADMIN_RETRY_REQUESTED` and `ADMIN_RETRY_REFUSED` to `…/cooknote/submission/SubmissionEventLog.java`
  (IDs only, research R17). The owner `retry` is not changed.
- [X] T026 [P] [US1] Create `…/cooknote/admin/AdminProperties.java`
  (`cooknote.admin.retry-limit-per-minute`, `@Min(1)`, default 30) and
  `…/cooknote/admin/AdminRetryThrottle.java` (sliding window per administrator ID, `Clock`,
  `synchronized`, pruning like `LoginThrottle`).
- [X] T027 [P] [US1] Create `…/cooknote/admin/AdminErrors.java` (`AdminRetryThrottledException` →
  429 `ADMIN_RETRY_THROTTLED` with `retryAfterSeconds` and `Retry-After`, following
  `SubmissionErrors.RetryNotYetAvailableException`).
- [X] T028 [US1] Create `…/cooknote/admin/AdminQueryRepository.java` detail queries (research R7,
  R10): `submissionDetail(id)` with an explicit column list (never `draft`), `JOIN user_account` for
  the owner username, `WHERE status IN (the four)`; `attempts(id)` ordered by `attempt_no` with
  `LEFT JOIN user_account` on `triggered_by` returning the username only for `ADMIN_RETRY`.
- [X] T029 [US1] Create DTOs `…/cooknote/admin/dto/AdminSubmissionDetail.java` and
  `AdminAttempt.java` exactly as contracts/admin-api.md, and
  `…/cooknote/admin/AdminSubmissionService.java`:
  - `detail(adminId, id)`: read and `AuditLog.record(ADMIN, adminId, SUBMISSION_VIEWED,
    SUBMISSION, id)` in one read-write transaction; on not found `recordRefusal(...)` then throw;
  - `retry(adminId, id)`: throttle check (refusal audited, then 429); `SubmissionService.adminRetry`;
    audit `RETRY_REQUESTED` in the same transaction on success; on refusal `recordRefusal` with the
    error code, then rethrow; returns the fresh detail and whether it was accepted.
- [X] T030 [US1] Create `…/cooknote/admin/AdminSubmissionController.java`: `GET
  /api/v1/admin/submissions/{id}` and `POST /api/v1/admin/submissions/{id}/retry` (202 / 200),
  `no-store`, OpenAPI `@Tag(name = "Admin")` and `@Operation` descriptions; principal from
  `@AuthenticationPrincipal AccountPrincipal`. A malformed ID answers the same 404.
- [X] T031 [US1] Frontend: `adminApi.ts` `getSubmission(id)`, `retrySubmission(id)` with typed
  outcomes; create `frontend/src/features/admin/AdminSubmissionPage.tsx` per contracts/ui-screens.md
  "Submission details", using `usePolling` from `features/submissions`, `usePageTitle`, a polite
  live region, preserved-whitespace text block; add route `/admin/submissions/:id` in `App.tsx`.
- [X] T032 [US1] Run `.\mvnw verify` and `npm test`; T019–T023 pass.

**Checkpoint**: An administrator can open a failed submission by its address and retry it.

---

## Phase 4: User Story 2 - Monitor AI analysis by status (Priority: P1)

**Goal**: An administrator lists submissions of one status, newest change first, page by page, and
opens any of them.

**Independent Test**: Create submissions in each status across several owners; list each status as
an administrator and check membership, order, details, empty state and paging; `SAVED` is never
listed.

### Tests for User Story 2 ⚠️ (write first; they must fail)

- [X] T033 [P] [US2] Create `…/cooknote-test/admin/AdminSubmissionListIT.java` (FR-011, FR-012;
  research R8; contracts/admin-api.md `GET /api/v1/admin/submissions`):
  - each of the four statuses lists exactly its submissions (filter the result to the test's own
    owners), ordered by `status_changed_at DESC, id DESC`, with every member; `textPreview` is cut
    at 120 characters plus `…`;
  - `status` missing → 400 `REQUIRED`; `SAVED` or unknown → 400 `INVALID`; `size` 0 or 51 → 400
    `OUT_OF_RANGE`; malformed `cursor` → 400;
  - keyset paging with `size=2` over 7 rows returns each once; moving a row to another status
    between pages neither repeats nor skips the others; `nextCursor` is `null` on the last page;
  - no response body contains a seeded draft's ingredient name; listing writes no audit entry.
- [X] T034 [P] [US2] Create `frontend/src/features/admin/AdminSubmissionsPage.test.tsx`
  (contracts/ui-screens.md "AI analysis list"): status links with `aria-current`, default and
  invalid `status` → Failed, no Saved option; table caption per status, columns, preview links to
  details; Load more appends and moves focus to the first new row; empty state per status; error
  with Try again.

### Implementation for User Story 2

- [X] T035 [US2] Add `page(status, cursor, size)` to `…/cooknote/admin/AdminQueryRepository.java`:
  explicit columns, `JOIN user_account`, preview as in `SubmissionRepository.pageOpen`, keyset
  condition `(status_changed_at, id) < (:time, :id)`, `LIMIT size + 1` (research R8; data-model.md
  index on `submission.status_changed_at`).
- [X] T036 [US2] Create `…/cooknote/admin/dto/AdminSubmissionPage.java` (items as
  `AdminSubmissionSummary`, `nextCursor`), add `list(status, cursor, size)` with validation through
  `ValidationFailedException` and `KeysetCursor` to `AdminSubmissionService`, and `GET
  /api/v1/admin/submissions` to `AdminSubmissionController`.
- [X] T037 [US2] Frontend: `adminApi.ts` `listSubmissions(status, cursor)`; create
  `frontend/src/features/admin/AdminSubmissionsPage.tsx`; route `/admin/submissions`; the "AI
  analysis" navigation item in `AdminLayout` points to `?status=FAILED`.
- [X] T038 [US2] Run `.\mvnw verify` and `npm test`; T033–T034 pass.

**Checkpoint**: Monitoring and retry work end to end inside the admin area.

---

## Phase 5: User Story 3 - Sign in to and work in the admin area (Priority: P1)

**Goal**: Administrators sign in on the normal login screen, land in `/admin`, are kept out of user
screens, can change their password and sign out; all of it audited.

**Independent Test**: Sign in as an administrator → admin dashboard; as a user and anonymously,
every admin screen and request is refused; the administrator is redirected away from user screens,
sees open pages without save controls, changes the password and signs out; audit entries exist.

### Tests for User Story 3 ⚠️ (write first; they must fail)

- [X] T039 [P] [US3] Create `…/cooknote-test/admin/AdminAccessIT.java` (SC-001): for every admin
  endpoint (`GET /dashboard`, `GET /submissions`, `GET /submissions/{id}`, `POST
  /submissions/{id}/retry`): anonymous → 401 `NOT_AUTHENTICATED`, `USER` → 403 `ACCESS_DENIED`,
  `ADMIN` → allowed; POST without CSRF → 403 `CSRF_TOKEN_INVALID`; refusal bodies contain no
  counts, usernames or texts. (Endpoints from later phases are added to the list as they land.)
- [X] T040 [P] [US3] Create `…/cooknote-test/account/AdminSignInIT.java` (FR-006, FR-008, FR-018;
  data-model.md "Which actions produce which entries"):
  - administrator login writes one `SIGN_IN` entry before the session exists; logout writes one
    `SIGN_OUT`; a user login and logout write none; a failed administrator login writes none;
  - administrator password change: `PASSWORD_CHANGED` `SUCCESS` in the same transaction, other
    sessions ended; wrong current password → `REFUSED` with `CURRENT_PASSWORD_INCORRECT`; rule
    failure → `REFUSED` with `VALIDATION_FAILED`;
  - if the audit insert fails, administrator login answers 500 and no session is created. Simulate
    the failure with `@MockitoSpyBean` on `AuditRepository` throwing a `DataAccessException` (the
    pattern already used by `AccountDeletionIT` and `AnalysisWorkerIT`), in a separate test class
    `AdminSignInAuditFailureIT.java` so the spy does not affect other tests. No database objects
    are created or changed in the shared test database.
- [X] T041 [P] [US3] Frontend tests:
  - `frontend/src/auth/returnTo.test.ts`: admin routes accepted (`/admin`, `/admin/password`,
    `/admin/submissions?status=FAILED`, `/admin/submissions/{uuid}`), traversal variants still
    refused;
  - `frontend/src/features/auth/LoginPage.test.tsx`: `ADMIN` → `/admin` (or an admin `returnTo`);
    `ADMIN` with a user `returnTo` → `/admin`; `USER` with an admin `returnTo` → that route;
  - `frontend/src/auth/RequireAuth.test.tsx` and `RequireAnonymous` tests: `ADMIN` → `/admin`;
  - `frontend/src/components/OpenLayout.test.tsx` (or `PublicLayout`): `ADMIN` gets the public
    frame with "Admin area" and "Log out" and no Sign in / Register; `SaveRecipeButton` is not
    rendered for `ADMIN`;
  - `frontend/src/features/account/ChangePasswordPage.test.tsx`: with the admin destination prop,
    back link and success go to `/admin`.

### Implementation for User Story 3

- [X] T042 [US3] `…/cooknote/account/SessionController.java`: for an `ADMIN` principal, call
  `AuditLog.record(ADMIN, id, SIGN_IN, null, null)` in a short transaction (a small
  `@Transactional` helper method in `AccountService` or a new `AdminSessionAudit` component in
  `account`) **before** `sessionSignIn.signIn`; on logout record `SIGN_OUT` before the logout
  handler runs (research R11).
- [X] T043 [US3] `…/cooknote/account/AccountService.java` `changePassword`: for an administrator,
  `record(PASSWORD_CHANGED)` in the same transaction; refusals via `recordRefusal` with
  `CURRENT_PASSWORD_INCORRECT` or `VALIDATION_FAILED` before rethrowing (research R14).
- [X] T044 [US3] Frontend routing (contracts/ui-screens.md "Guards and redirects"; research R4):
  - `frontend/src/auth/returnTo.ts`: admin routes;
  - `frontend/src/features/auth/LoginPage.tsx`: redirect by role;
  - `frontend/src/auth/RequireAuth.tsx`, `RequireAnonymous.tsx`: `ADMIN` → `/admin`;
  - `frontend/src/components/OpenLayout.tsx` / `PublicLayout.tsx`: admin variant;
  - `frontend/src/features/saved/SaveRecipeButton.tsx`: render nothing for `ADMIN`;
  - `frontend/src/features/account/ChangePasswordPage.tsx`: optional destination prop; route
    `/admin/password` in `App.tsx` inside `AdminLayout`.
- [X] T045 [US3] Run `.\mvnw verify` and `npm test`; T039–T041 pass.

**Checkpoint**: The admin area is a complete, separate, audited working space.

---

## Phase 6: User Story 4 - See the dashboard (Priority: P2)

**Goal**: Four current figures at `/admin`, with pending and failed linking to their lists.

**Independent Test**: With known data changes, the figures change by exactly the expected amounts;
the links open the filtered lists.

### Tests for User Story 4 ⚠️ (write first; they must fail)

- [X] T046 [P] [US4] Create `…/cooknote-test/admin/AdminDashboardIT.java` (FR-010; research R9):
  take the figures, then add 2 users, 1 administrator, 3 recipes (one public), submissions in each
  status; take them again: users +2 (administrators not counted), recipes +3, pending + the number
  in `PENDING_ANALYSIS` and `PROCESSING`, failed + the number in `FAILED`; `Cache-Control:
  no-store`; no audit entry. Add the endpoint to `AdminAccessIT` (T039).
- [X] T047 [P] [US4] Create `frontend/src/features/admin/AdminDashboardPage.test.tsx`
  (contracts/ui-screens.md "Admin dashboard"): description list with four labelled figures; the
  pending label "Pending submissions (waiting or in progress)"; pending and failed links with the
  right `status` and link text; Refresh reloads and announces "Figures updated";
  loading text; error with Try again and no numbers.

### Implementation for User Story 4

- [X] T048 [US4] Add `dashboard()` (one statement, four scalar subqueries) to
  `…/cooknote/admin/AdminQueryRepository.java`; create `…/cooknote/admin/dto/AdminDashboard.java`,
  `…/cooknote/admin/AdminDashboardService.java` and `…/cooknote/admin/AdminDashboardController.java`
  (`GET /api/v1/admin/dashboard`, `no-store`, OpenAPI).
- [X] T049 [US4] Frontend: `adminApi.ts` `getDashboard()`; create
  `frontend/src/features/admin/AdminDashboardPage.tsx`; replace the placeholder index route.
- [X] T050 [US4] Run `.\mvnw verify` and `npm test`; T046–T047 pass.

**Checkpoint**: Dashboard → list → details → retry works without typing an address.

---

## Phase 7: User Story 5 - Create the first administrator locally (Priority: P2)

**Goal**: The opt-in bootstrap of ADR-0012.

**Independent Test**: Off → no administrator; on with valid values → exactly one, which can sign
in; on again or concurrently → still one; invalid values → startup stops with a clear message; the
password never appears in output.

### Tests for User Story 5 ⚠️ (write first; they must fail)

- [X] T051 [P] [US5] Create `…/cooknote-test/account/AdminBootstrapIT.java` (FR-002, FR-003,
  SC-007; research R12). Call the `AdminBootstrap` bean's `run` directly with test properties
  (the `test` profile keeps it off at startup), deleting `ADMIN` rows of earlier cases first (the
  test's own rows only, via the usernames it created) — or, where needed, start a small
  `SpringApplicationBuilder` context:
  - disabled → nothing; enabled with no administrator → one `ADMIN` with the given username, the
    password verifies with the encoder, an `ADMIN_CREATED` `BOOTSTRAP` audit entry targets it;
  - enabled with an administrator present → skipped, nothing written;
  - each invalid input (missing username, missing password, bad format, reserved name in any case,
    taken username in another case, short, weak, equal to username) → `AdminBootstrapException`
    naming the setting and rule, no row;
  - two threads running it at once → exactly one administrator;
  - captured log output (`OutputCaptureExtension`) contains the username and outcome and never the
    password.
- [X] T052 [P] [US5] Create `…/cooknote-test/account/AdminBootstrapFailureAnalyzerTest.java`: the
  analysis description names the setting and the broken rule, the action says how to fix `.env`,
  and neither contains the password.

### Implementation for User Story 5

- [X] T053 [US5] Create `…/cooknote/account/AdminBootstrapProperties.java`
  (`cooknote.admin.bootstrap.*`; `toString` never prints the password) and
  `…/cooknote/account/AdminBootstrapException.java`.
- [X] T054 [US5] Create `…/cooknote/account/AdminBootstrap.java` (`ApplicationRunner`, research R12):
  advisory transaction lock, `existsByRole(ADMIN)`, `UsernamePolicy` and `PasswordPolicy` checks
  with registration's rules, taken-username check, `UserAccount.newAdmin`, `AuditLog.record(BOOTSTRAP,
  null, ADMIN_CREATED, ACCOUNT, id)`, all in one transaction; `SecurityEventLog` `ADMIN_BOOTSTRAP`
  outcome lines and an INFO line with the username only.
- [X] T055 [US5] Create `…/cooknote/account/AdminBootstrapFailureAnalyzer.java` and register it in
  `backend/src/main/resources/META-INF/spring.factories`; add "admin bootstrap: enabled/disabled"
  to `…/cooknote/shared/config/StartupDiagnostics.java` (and its test).
- [X] T056 [US5] Run `.\mvnw verify`; T051–T052 pass.

**Checkpoint**: All five stories work; the first administrator can be created as documented.

---

## Phase 8: Polish & Cross-Cutting Concerns

- [X] T057 [P] Create `…/cooknote-test/admin/AdminPerformanceIT.java` (SC-006): seed 10,000 users
  and 100,000 submissions across statuses with set-based SQL (as `ExplorePerformanceIT`); dashboard,
  first and fifth page of each status list, 20 runs each, 95th percentile < 2 s; `EXPLAIN` of the
  list query uses `submission_status_changed_idx`. Remove the seeded rows afterwards with the same
  approach as the other performance ITs.
- [X] T058 [P] Extend `…/cooknote-test/shared/web/ApiDocsIT.java` (four admin endpoints documented
  under "Admin", `role` in `AccountResponse`) and
  `…/cooknote-test/shared/security/SensitiveLoggingIT.java` (admin flows: no original text,
  failure detail, password or session ID in logs; no text in `audit_entry` rows).
- [X] T059 [P] Create `frontend/e2e/admin-retry.spec.ts` (SC-002, SC-003; research R15) and add
  `loginAsAdmin` to `frontend/e2e/helpers.ts`: fail with a message pointing to
  `specs/009-admin-area/quickstart.md` when `COOKNOTE_E2E_ADMIN_USERNAME` or
  `COOKNOTE_E2E_ADMIN_PASSWORD` is missing; user submits `#fake:provider-error-once` text and sees
  Failed; user opening `/admin` sees No access; administrator signs in on `/login` → dashboard →
  Failed figure → the submission row → Retry analysis (count interactions ≤ 4) → status reaches
  Ready; administrator opening `/` lands on `/admin`, opening `/explore` shows no save control;
  user then reviews and saves the draft, retries used still 0.
- [X] T060 [P] Extend `frontend/e2e/accessibility.spec.ts` and `frontend/e2e/keyboard.spec.ts`
  (SC-009): dashboard, each list status (with and without rows), details with attempts and the
  retry result, No access, admin change password; no axe violations; every control reachable with
  visible focus.
- [X] T061 [P] Update `specs/002-accounts-auth/contracts/accounts-api.md` (`role` in
  `AccountResponse`; administrators refused on username change and deletion) and
  `specs/003-ai-recipe-creation/contracts/submissions-api.md` (trigger `ADMIN_RETRY` exists; owner
  responses unchanged).
- [X] T062 [P] Update `README.md`: a "First administrator" runbook section following ADR-0012 and
  quickstart.md (enable, start, disable, clear the password, never commit), the e2e admin settings,
  and the admin area in the feature list.
- [X] T063 [P] Update `CLAUDE.md` "Current state" with feature 009 (packages `admin` and `audit`,
  endpoints, role rules, migration V11, bootstrap, settings, frontend routes).
- [X] T064 Run the full checks and report the results verbatim:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test`, `npm run build` in `frontend/`;
  - with the app running, failure simulation on and an administrator created as in quickstart.md:
    `npm run test:e2e`.
- [X] T065 Walk through quickstart.md "Manual walk-through" steps 1–10 and record anything that
  differs.

---

### Results of T064 and T065 (2026-12-13)

- `.\mvnw verify`: 476 unit and 419 integration tests, 0 failures, 0 errors.
- Frontend: lint, format check and build pass; 589 component tests pass in 69 files.
- `npm run test:e2e`: 40 passed, against a temporary database with an administrator created by the
  bootstrap (the local database and `.env` were not used for it or changed).
- Walk-through steps 1–10: as described, except the bootstrap log line, now corrected in
  quickstart.md. Audit entries: no submission text; entries remain after the owner's account is
  deleted. Opening or polling the details page writes one `SUBMISSION_VIEWED` entry per request.
- Follow-up after validation (2026-12-13): polling now uses the unaudited
  `GET /api/v1/admin/submissions/{id}/status`; the details (one `SUBMISSION_VIEWED` entry) are
  read again only when the status changes. The admin retry locks the submission row before
  deciding, so a failed submission is never answered 200 "already being analysed". A failure of an
  administrator's attempt, or of a recovery of one, no longer restarts the owner's retry cooldown
  (`last_failed_at` unchanged; recovery keeps the administrator in `next_attempt_triggered_by`).

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Setup; blocks every story.
- **US1 (Phase 3)**: after Phase 2.
- **US2 (Phase 4)**: after Phase 2; shares `AdminQueryRepository`, `AdminSubmissionService` and the
  controller with US1, so do it after US1 (or coordinate the shared files).
- **US3 (Phase 5)**: after Phase 2; independent of US1 and US2 apart from extending
  `AdminAccessIT` as endpoints land.
- **US4 (Phase 6)**: after Phase 2; shares `AdminQueryRepository` with US1/US2.
- **US5 (Phase 7)**: after Phase 2 (needs `audit`, `UserAccount.newAdmin`); independent of the
  others.
- **Polish (Phase 8)**: after all stories. T059 needs US1–US4 and an administrator from US5 (or the
  test helper data in a running app).

### Within each story

- Tests first; they must fail.
- Repository → service → controller → frontend API → page → route.
- Finish with the story's run task before moving on.

### Parallel Opportunities

- Phase 1: T002 and T003.
- Phase 2 tests: T004–T009 all in parallel; implementation: T011 and T014 in parallel with T010;
  T012, T013, T015 after T010; T016–T017 (frontend) in parallel with the backend tasks.
- US1: T019–T023 in parallel; T026 and T027 in parallel.
- US3 and US5 can run in parallel with US1/US2 (different files) once Phase 2 is done.
- Polish: T057–T063 in parallel.

## Parallel Example: User Story 1

```text
Tests together:   T019 AdminSubmissionApiIT, T020 AdminRetryIT, T021 throttle unit tests,
                  T023 AdminSubmissionPage.test.tsx
Then together:    T026 AdminProperties + AdminRetryThrottle, T027 AdminErrors
Then in order:    T024 → T025 → T028 → T029 → T030 → T031 → T032
```

## Parallel Example: User Stories 3 and 5

```text
Developer A: T039–T045 (sign-in, redirects, password change)
Developer B: T051–T056 (bootstrap)
```

## Implementation Strategy

### MVP first

Phase 1 → Phase 2 → US1 → US3. That gives an audited, access-controlled admin area in which an
administrator can retry a failed submission by its address: the core of journey §7.8. Stop and
validate with `AdminRetryIT`, `AdminAccessIT` and the US1 component tests.

### Incremental delivery

1. US2: find failed submissions without knowing their address.
2. US4: the dashboard entry point.
3. US5: the documented way to create the first administrator (until then, administrators exist
   only in tests).
4. Polish: performance, docs, e2e journey §7.8, accessibility.

## Notes

- Every task traces to the spec's FRs and research decisions; nothing on the MVP exclusions list
  is built (no promotion, admin management, moderation, audit viewer or analytics).
- Never log or audit original text, failure details, passwords or session IDs.
- Commit only when the owner asks (CLAUDE.md).
