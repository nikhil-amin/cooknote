# Research: Admin Area

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-12-13

The spec has no open clarifications. The decisions below settle how the feature fits the existing
code (features 002–008). Each one is: Decision, Rationale, Alternatives considered.

## R1. Capability packages

**Decision**: Two new packages.

- `com.nikhilamin.cooknote.admin`: admin controllers, `AdminDashboardService`,
  `AdminSubmissionService`, `AdminQueryRepository` (read-only SQL over `user_account`, `recipe`,
  `submission`, `analysis_attempt`), `AdminRetryThrottle`, `AdminProperties`, `AdminErrors`, DTOs.
- `com.nikhilamin.cooknote.audit`: `AuditLog` (the only writer), `AuditAction`, `AuditOutcome`,
  `AuditRepository`. No controller (no viewer in the MVP, spec Assumptions).

The bootstrap lives in `account` (`AdminBootstrap`, `AdminBootstrapProperties`), since it creates an
account with the same username and password rules as registration.

Dependencies stay one-way: `admin` → `submission`, `account`, `audit`; `account` → `audit`;
`submission` → nothing new. No cycles; no new Maven module.

**Rationale**: The constitution names `admin` as a capability. The audit log is written from both
`account` (bootstrap, sign-in, sign-out, password change) and `admin` (details, retries), so it
cannot live in `admin` without a cycle `account` → `admin` → `account`.

**Alternatives considered**: Audit log in `shared/` (rejected: it owns a table and business rules,
so it is a capability, not plumbing); bootstrap in `admin` (rejected: it would need the account
package's internal policies and repository, and `account` would need `admin` for nothing else).

## R2. Role enforcement on the server (FR-004, FR-007)

**Decision**: Change the request rules in `SecurityConfig`, keeping their order:

1. Existing `permitAll` rules unchanged (status, session GET/POST/DELETE, registration, `/public/**`,
   `/photos/**`, API docs).
2. `/api/v1/admin/**` → `hasRole("ADMIN")`.
3. Shared by both roles → `authenticated()`: `GET /api/v1/account` and `PUT /api/v1/account/password`.
4. `anyRequest()` → `hasRole("USER")` (was `authenticated()`).

An anonymous request to an admin or user endpoint gets the existing 401 `NOT_AUTHENTICATED`; a
signed-in account with the wrong role gets the existing 403 `ACCESS_DENIED`. No admin data or role
hint is in either body.

**Rationale**: A whitelist for the two shared endpoints and a role default for everything else
means a future user endpoint is closed to administrators unless deliberately opened (FR-007:
"every user feature refused"). The existing handlers already produce identical problem bodies.

**Alternatives considered**: `@PreAuthorize` per controller (rejected: easy to forget on a new
endpoint; the URL rules already exist and are tested centrally); checking the role inside each
service (rejected: scattered and duplicates the filter).

Open endpoints (`/public/**`, `/photos/**`) need no change: they never use the caller's identity
except for the photo owner check, and an administrator owns no recipes, so an administrator sees
exactly what an anonymous visitor sees (FR-007).

## R3. Telling the frontend the role (FR-006)

**Decision**: `AccountResponse` gains `role` (`"USER"` or `"ADMIN"`). It is returned by
`GET /api/v1/session` (when signed in), `POST /api/v1/session` (successful login),
`POST /api/v1/accounts` (always `USER`) and `GET /api/v1/account`. Failed logins are unchanged
(same 401 `INVALID_CREDENTIALS` for every account), so nothing reveals an administrator before
sign-in succeeds.

**Rationale**: The SPA must route an administrator to `/admin` straight after login and on reload;
the role is the account's own information, shown only to its signed-in owner. The internal ID and
hash stay hidden.

**Alternatives considered**: A boolean `admin` (rejected: the role is already the model's word and
the enum leaves no ambiguity); probing `/api/v1/admin/dashboard` after login (rejected: an extra
request, and a 403 would be an expected error on every user login).

Affects the 002 contract (`accounts-api.md`): documented as a change in
[contracts/admin-api.md](contracts/admin-api.md#changed-endpoints).

## R4. Sign-in and routing in the SPA (FR-005, FR-006, FR-007)

**Decision**:

- `AuthContext` stores `role` next to `username`.
- After login: an administrator goes to `/admin` (or to the `returnTo` if it is an admin route); a
  user goes to `returnTo` as today. `safeReturnTo` accepts the admin routes too.
- `RequireAuth` (user routes) sends a signed-in administrator to `/admin`.
- New `RequireAdmin` for `/admin/*`: signed out → `/login?returnTo=…`; signed-in user → the
  "no access" screen, with a link to My Recipes.
- `RequireAnonymous` (login, registration) sends a signed-in administrator to `/admin`.
- `OpenLayout` (Explore, public recipe, public profile) shows the public frame for an
  administrator, with an "Admin area" link and Log out instead of Sign in / Register. Bookmark
  controls are not rendered for administrators (the server refuses them anyway).

**Rationale**: One login screen (OD-10). Hiding is convenience only; R2 is the protection.

**Alternatives considered**: Rendering the user navigation for administrators with items disabled
(rejected: confusing and contradicts FR-007).

## R5. Admin retry (FR-015, FR-016)

**Decision**:

- New attempt trigger `ADMIN_RETRY` (enum `AttemptTrigger`, check constraints on
  `submission.next_attempt_trigger` and `analysis_attempt.trigger`, migration V11).
- `SubmissionRepository.adminRetry(id, adminId, now)`: one conditional update
  `FAILED → PENDING_ANALYSIS`, setting `next_attempt_trigger = 'ADMIN_RETRY'`,
  `next_attempt_triggered_by = :admin` and `status_changed_at`, **without** touching `retry_count`
  or the cooldown inputs, `WHERE id = :id AND status = 'FAILED'` (no owner condition).
- When 0 rows change, the row is re-read: `PENDING_ANALYSIS`/`PROCESSING` → 200 with the current
  state (a simultaneous retry won, FR-SUB-06); `ANALYSIS_READY` → 409 `SUBMISSION_STATUS_CONFLICT`;
  `SAVED` or missing → 404 `SUBMISSION_NOT_FOUND` (R7).
- The worker, recovery and validation are unchanged: they already read the trigger from the row.
- Exposed through a new `SubmissionService.adminRetry(adminId, id)` used by `admin`; the existing
  owner `retry` is not changed.

**Rationale**: The same single conditional update as the owner retry gives idempotence across owner
and administrator retries for free: whichever update runs first wins, the other changes nothing.
Not touching `retry_count` keeps the owner's limit (spec Assumptions). The owner's cooldown is
computed from `last_failed_at`, so a failure of an attempt an administrator started leaves
`last_failed_at` as it was: the failure statements set it only when the running attempt is not an
`ADMIN_RETRY` and not a recovery of one. Recovery keeps the administrator in
`next_attempt_triggered_by` for that purpose (an owner's chain still recovers with `NULL`).
(Corrected after validation, 2026-12-13: originally a failed admin retry restarted the owner's
cooldown.)

**Alternatives considered**: Counting admin retries in `retry_count` (rejected by the spec);
a separate admin retry counter column (rejected: no requirement uses it; attempts already record
who triggered each one).

## R6. Admin retry rate limit (FR-016, NFR-SEC-05)

**Decision**: `AdminRetryThrottle`, in memory, a sliding one-minute window per administrator ID,
limit from `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE` (default 30, minimum 1). Every retry request
counts, accepted or not. Over the limit: 429 `ADMIN_RETRY_THROTTLED` with `retryAfterSeconds` and
`Retry-After`, and a refused audit entry.

**Rationale**: Same approach as `LoginThrottle` (single-process MVP, counters lost on restart are
acceptable). The setting is required by FR-016 ("configurable").

**Alternatives considered**: Database-backed counters (rejected: no multi-instance deployment in
scope); a fixed constant (rejected: the spec asks for a setting).

## R7. Which submissions administrators see (FR-012, FR-014, NFR-SEC-10)

**Decision**: Every admin query has `status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED',
'ANALYSIS_READY')` in its `WHERE` clause. A `SAVED` or unknown submission gets the same 404
`SUBMISSION_NOT_FOUND`. Admin responses are built from an explicit column list that never selects
`draft`, and never join `recipe` or `recipe_photo`.

**Rationale**: Enforcing the status in SQL (not by filtering results in Java) makes it impossible
for a saved submission to leak through a code path that forgets a check. Identical 404s follow the
pattern of features 003–008.

**Alternatives considered**: A database view for admin reads (rejected: one more object to
migrate for one query class; the repository is the single place anyway).

## R8. Admin submission list and paging (FR-011, NFR-PERF-01, NFR-PERF-02)

**Decision**: `GET /api/v1/admin/submissions?status=FAILED&cursor=…&size=20`. Exactly one status,
required. Order: `status_changed_at DESC, id DESC`. Keyset paging with the existing
`shared/web/KeysetCursor` (opaque cursor of time and ID; `size` 1–50, default 20). New index
`submission_status_changed_idx ON submission (status, status_changed_at DESC, id DESC)` (V11).
Owner username by `JOIN user_account`. Preview: first 120 characters of the text plus `…`, as in
the owner list (`SubmissionRepository.PREVIEW_LENGTH`).

**Rationale**: Keyset paging is stable while statuses change underneath (a page never repeats or
skips rows because one moved), which offset paging cannot promise. It reuses the Explore and Saved
cursor.

**Alternatives considered**: Offset paging like the owner list (rejected: rows move between statuses
during monitoring); listing several statuses at once (rejected: the spec lists one status at a time).

## R9. Dashboard (FR-010, SC-006)

**Decision**: `GET /api/v1/admin/dashboard` returns four counts from one SQL statement with four
scalar subqueries: `user_account WHERE role = 'USER'`, `recipe`, `submission WHERE status IN
('PENDING_ANALYSIS', 'PROCESSING')`, `submission WHERE status = 'FAILED'`. Read-only, `no-store`.
Not audited (counts only; spec Assumptions).

**Rationale**: One round trip, consistent snapshot. The status counts use the new index (R8);
counting 10,000 accounts and recipes is well under the 2-second target.

**Alternatives considered**: Stored counters (rejected: extra writes everywhere for a rarely viewed
screen; the spec says figures are not stored).

## R10. Submission details and retry history (FR-013)

**Decision**: `GET /api/v1/admin/submissions/{id}` returns the submission (ID, status, full
original text, owner username, submitted and status-change times, attempt count) and every attempt
ordered by number: number, trigger, triggering administrator's username (for `ADMIN_RETRY`), start,
end, outcome, failure category and failure detail. One query for the submission, one for attempts
with a `LEFT JOIN user_account` on `triggered_by`. The owner's own triggers show no username (the
owner is shown once at the top). An attempt whose triggering administrator no longer exists shows
`null`.

**Rationale**: Exactly what FR-013 lists; failure details are the technical diagnosis
administrators need and owners never see (003 FR-014).

**Alternatives considered**: Including the draft for ready submissions (forbidden by FR-014).

## R11. Audit log design (FR-018–FR-020)

**Decision**:

- Table `audit_entry` (V11): `id` (uuid), `occurred_at`, `actor_kind` (`ADMIN` or `BOOTSTRAP`),
  `actor_id` (nullable uuid, **no foreign key**), `action`, `target_type` (nullable: `SUBMISSION`,
  `ACCOUNT`), `target_id` (nullable uuid, no foreign key), `outcome` (`SUCCESS` or `REFUSED`),
  `reason` (nullable error code). Check constraints on every enumerated column.
- Actions: `ADMIN_CREATED` (bootstrap), `SIGN_IN`, `SIGN_OUT`, `PASSWORD_CHANGED`,
  `SUBMISSION_VIEWED`, `RETRY_REQUESTED`.
- Append-only: a trigger raises an error on `UPDATE` or `DELETE` of any row.
- `AuditLog.record(...)` runs with `Propagation.MANDATORY`: it must join the caller's transaction,
  so the action and its entry commit or roll back together (FR-020). For refused actions, the entry
  is written in a separate `REQUIRES_NEW` transaction before the error is thrown, because the
  refusal rolls back the caller's transaction.
- The method accepts only enums, UUIDs and an error code, so no text, password or content can be
  passed in (FR-019).
- Sign-in and sign-out: the controller records the entry in a short transaction just before the
  session is created (or just before it is ended), only when the principal's role is `ADMIN`; if
  recording fails the request fails and no session is created (or the session is not ended).

**Rationale**: A database table is durable, queryable by the operator and transactional with the
action, which a log file cannot be. No foreign keys, so entries outlive their targets (FR-019).
The type-restricted method makes "no user content" a compile-time property.

**Alternatives considered**: Writing to the `cooknote.security` log only (rejected: not
transactional, rotated away, and logs are not a record); foreign keys with `ON DELETE SET NULL`
(rejected: it would modify append-only rows and lose the identifier).

Integration tests clean the table with `TRUNCATE`, which the row trigger does not block.

## R12. First-admin bootstrap (FR-002, FR-003, ADR-0012)

**Decision**: `AdminBootstrap`, an `ApplicationRunner` in `account`, active only when
`COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true`. In one transaction:

1. `SELECT pg_advisory_xact_lock(<constant>)` to serialize concurrent starts.
2. If any `ADMIN` account exists → log `admin bootstrap skipped`, done.
3. Validate the username with `UsernamePolicy` and the password with `PasswordPolicy` (same rules
   and messages as registration, including reserved names and the weak-password list); check the
   username is not taken.
4. Insert the account with `UserAccount.newAdmin(...)` and record the `ADMIN_CREATED` audit entry
   (`actor_kind = BOOTSTRAP`).

Invalid or missing input throws `AdminBootstrapException`; a new `FailureAnalyzer` (pattern of
`MissingRequiredSettingFailureAnalyzer`) prints a clear reason naming the setting and the broken
rule, never the password, and startup stops. Logged lines carry the username and outcome only.

**Rationale**: Exactly ADR-0012. The runner runs after Flyway, so the table and role constraint
exist. The advisory lock makes "at most one administrator from concurrent starts" hold without a
constraint that would later block additional administrators.

**Alternatives considered**: A partial unique index allowing one `ADMIN` row (rejected: makes the
"future feature: more administrators" a migration); `@EventListener(ApplicationReadyEvent)`
(rejected: exceptions there do not stop startup).

## R13. Settings (FR-023, NFR-DEV-02)

**Decision**: New settings, documented in `.env.example` and
`specs/001-project-foundation/contracts/configuration.md`:

| Setting | Default | Secret |
|---|---|---|
| `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED` | `false` | no |
| `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME` | empty | no |
| `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD` | empty | **yes** |
| `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE` | `30` | no |
| `COOKNOTE_E2E_ADMIN_USERNAME` | empty | no (Playwright only) |
| `COOKNOTE_E2E_ADMIN_PASSWORD` | empty | **yes** (Playwright only) |

`StartupDiagnostics` reports whether the bootstrap is enabled, never the password.

**Rationale**: ADR-0012 names the first three. The end-to-end journey §7.8 needs to sign in as an
administrator of the running app (R15).

## R14. Admin password change (FR-008)

**Decision**: Reuse `PUT /api/v1/account/password` (opened to both roles in R2) and the existing
`AccountService.changePassword`, which already ends other sessions. When the account is an
administrator, it also records `PASSWORD_CHANGED` in the same transaction (refused attempts with a
wrong current password are recorded as `REFUSED`, reason `CURRENT_PASSWORD_INCORRECT`). The
frontend reuses the change-password form inside the admin layout at `/admin/password`.

**Rationale**: No second password-change path to secure and test.

## R15. End-to-end journey §7.8 (SC-002)

**Decision**: New `frontend/e2e/admin-retry.spec.ts`. It reads `COOKNOTE_E2E_ADMIN_USERNAME` and
`COOKNOTE_E2E_ADMIN_PASSWORD`; `playwright.config.ts` loads the root `.env` with Node's built-in
`process.loadEnvFile` when the file exists (no new dependency). If either value is missing, the
spec **fails** with a message pointing to the quickstart, rather than skipping, so the critical
journey is never silently left out. The operator creates that administrator once with the
bootstrap (quickstart step).

The journey (failure simulation on): a user submits text containing `#fake:provider-error-once`, so
the first attempt fails and a later one succeeds; the administrator signs in, goes from the
dashboard's failed figure to the submission, checks the details and retries; the user then sees a
ready draft (their own retry count still 0) and saves it. The "owner retry limit reached" case is
covered by an integration test, where the limit can be set to 1.

**Alternatives considered**: A test-only endpoint to create administrators (rejected: attack
surface, and ADR-0012 rejects any admin-creation endpoint); creating the administrator in SQL from
the test (rejected: bypasses validation, and Playwright has no database access).

## R16. Frontend structure (FR-005, FR-017, FR-021)

**Decision**: New `frontend/src/features/admin/`:

- `AdminLayout` (skip link, heading "CookNote admin", navigation: Dashboard, AI analysis, Change
  password, Log out), `RequireAdmin`, `NoAccessPage`.
- `AdminDashboardPage`: four labelled figures in a description list; pending and failed are links
  to the filtered list; Refresh button; error state with Try again.
- `AdminSubmissionsPage`: status tabs (as links with `aria-current`), a table with caption and
  column headers, Load more (cursor), empty state per status.
- `AdminSubmissionPage`: original text in a `<pre>`-style block (plain text), attempt history table,
  **Retry analysis** button for failed submissions only, live region for the result, polling with
  the existing `usePolling` while waiting or in progress. 404 → "This submission no longer exists".
- `adminApi.ts`, `adminMessages.ts`, `admin.css`; routes `/admin`, `/admin/submissions`,
  `/admin/submissions/:id`, `/admin/password`.

Every status is shown as text (never colour alone). No new library.

## R17. Logging (NFR-SEC-08)

**Decision**: `SubmissionEventLog` gains `ADMIN_RETRY_REQUESTED` and `ADMIN_RETRY_REFUSED` with the
submission and administrator IDs; `SecurityEventLog` gains `ADMIN_BOOTSTRAP` (outcome only). No
original text, failure detail, username or password is logged by any new code.
