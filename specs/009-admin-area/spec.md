# Feature Specification: Admin Area

**Feature Branch**: `009-admin-area`

**Created**: 2026-12-13

**Status**: Draft

**Input**: User description: "Admin area (feature 009)"

**Traces to**: FR-ADM-01 to FR-ADM-07; FR-SUB-05, FR-SUB-06, FR-SUB-07, FR-SUB-08 (admin part,
deferred by feature 003); FR-NAV-03 screens 16–18; requirements §2 (roles: `ADMIN`, no public admin
registration, first admin by local bootstrap, no promotion); journey §7.8 (retry failed AI analysis
as an administrator); BR-01, BR-10; NFR-SEC-02, NFR-SEC-03, NFR-SEC-05, NFR-SEC-07, NFR-SEC-08,
NFR-SEC-09, NFR-SEC-10; NFR-PERF-01, NFR-PERF-02; NFR-A11Y-01; §6.5 (design language, UI states);
NFR-DEV-02, NFR-DEV-03; Constitution; ADR-0006, ADR-0007, ADR-0011, ADR-0012, ADR-0014. Resolves
open decision OD-10 (separate admin login screen vs. standard login with role-based redirect) and the
ADR-0012 open question (whether an admin account may also act as a normal user).

## Scope

**In scope**: the `ADMIN` role; creating the first administrator through the opt-in local bootstrap
(ADR-0012); administrator sign-in and sign-out; the admin area at `/admin` with its own functional
layout in the Warm Cookbook design language; the admin dashboard with four figures (total users,
total recipes, pending submissions, failed submissions); AI analysis management (list submissions by
status, open one to see its original text, owner, status, failure details and retry history, and
retry a failed one); recording admin retries as attempts triggered by an administrator; an audit log
of administrator actions; server-side enforcement of the `ADMIN` role on every admin request.

**Out of scope for this feature**: an audit-log viewer in the UI (entries are recorded only;
FR-ADM-05 asks for recording, not viewing); production or remote administration (requirements §9).

**Never built** (requirements §2, §8, FR-ADM-06, FR-ADM-07): user promotion or demotion, creating
further administrators, or any admin-management screen; administrators saving, publishing,
unpublishing, editing or deleting users' recipes, drafts or photos; moderation, content reporting,
suspending or deleting users' accounts; complex analytics dashboards (charts, trends, exports);
public registration of administrators.

## Clarifications

### Session 2026-12-13

- Q: OD-10 — separate admin sign-in screen, or the standard sign-in with a role-based redirect?
  → A: Everyone signs in on the standard sign-in screen; an administrator is taken to `/admin`
  afterwards. There is no separate admin sign-in screen (FR-006).
- Q: May an administrator account also act as a normal user (ADR-0012 open question)? → A: No. An
  administrator account can use only the admin area, change its own password and sign out; every
  user feature is refused for it on the server. An operator who wants to cook registers a normal
  account (FR-007).
- Q: May administrators see `SAVED` submissions (FR-ADM-04 vs. NFR-SEC-10)? → A: No. Saved
  submissions are left out of every admin list and detail view; administrators see only waiting,
  in-progress, failed and ready submissions. The dashboard still counts all recipes (FR-012).

## User Scenarios & Testing *(mandatory)*

Actors: an **administrator**, a signed-in account with the `ADMIN` role; an **owner**, the
signed-in `USER` who created a submission; a **signed-in user** with the `USER` role who is not an
administrator; an **anonymous visitor**; and the **operator**, the person running CookNote locally
who controls its environment settings.

### User Story 1 - Retry a failed AI analysis as an administrator (Priority: P1)

An owner's recipe text failed analysis, perhaps several times, and the owner has used up their own
retries. The administrator opens the admin area, goes to AI analysis management, filters to failed
submissions, opens the one in question, reads the original text, the failure category and details of
each attempt and who triggered each one, and chooses **Retry analysis**. The submission goes back to
waiting for analysis; when analysis succeeds, the draft is available to the owner, who reviews and
saves it themselves.

**Why this priority**: It is the reason the admin role exists (§2: "monitors and retries AI
analysis") and critical journey §7.8; without it a submission that has exhausted owner retries is
stuck.

**Independent Test**: With failure simulation on, have an owner submit text that fails analysis and
exhaust their retries; sign in as an administrator, find the submission among failed submissions,
check the details shown, retry it, and confirm the owner sees a ready draft, that the new attempt is
recorded as triggered by that administrator, and that the retry is in the audit log.

**Acceptance Scenarios**:

1. **Given** a failed submission, **When** the administrator opens it, **Then** they see the full
   original text, the owner's username, the status, when it was submitted and last changed, and for
   every attempt its number, what triggered it (the owner's submission, an owner retry, automatic
   recovery or an administrator retry, naming the administrator), when it started and ended, its
   outcome, and for a failed or interrupted attempt its failure category and technical details.
2. **Given** a failed submission, **When** the administrator retries it, **Then** the submission
   returns to waiting for analysis, a new attempt is recorded as triggered by that administrator,
   the screen shows the new status, and an audit entry records the retry.
3. **Given** a failed submission whose owner has reached the owner retry limit or is inside the
   owner retry cooldown, **When** the administrator retries it, **Then** the retry is accepted; the
   owner's own retry count and cooldown are unchanged by it.
4. **Given** an administrator retry that succeeds, **When** the draft is ready, **Then** only the
   owner can see and review the draft; no recipe is saved or published, and the administrator sees
   only that the submission is ready, never the draft.
5. **Given** the owner and an administrator (or two administrators) retry the same failed
   submission at the same moment, **When** both requests are handled, **Then** at most one new
   analysis runs, and each request is told the submission's resulting status.
6. **Given** a submission that is not failed (waiting, in progress or ready), **When** the
   administrator's retry request arrives (for example from a stale screen), **Then** it is refused
   with a clear message and nothing changes.

---

### User Story 2 - Monitor AI analysis by status (Priority: P1)

The administrator opens AI analysis management and sees submissions listed by status, newest
activity first, a page at a time. They switch between statuses to see what is waiting, in
progress, failed or ready, and open any listed submission for its details.

**Why this priority**: FR-ADM-04; finding the failing submissions is the first half of User Story 1
and the main monitoring task.

**Independent Test**: Create submissions in each status across several owners; sign in as an
administrator, list each status and confirm the right submissions appear in the right order with the
right details, and that paging reaches every one of them.

**Acceptance Scenarios**:

1. **Given** submissions from several owners in several statuses, **When** the administrator lists
   one status, **Then** exactly the submissions in that status are shown, newest status change
   first, each with the owner's username, the time it was submitted, the time of its last status
   change, its number of attempts, and the start of its original text.
2. **Given** more submissions in a status than fit on one page, **When** the administrator moves
   through the pages, **Then** every submission appears exactly once and pages are fetched from the
   server, never all at once.
3. **Given** a status with no submissions, **When** the administrator lists it, **Then** a clear
   empty state says there are none.
4. **Given** the administrator opens a submission that the owner has since deleted (with its
   recipe or account), **When** the details are requested, **Then** a "this submission no longer
   exists" message is shown.
5. **Given** a submission that has been saved as a recipe, **When** the administrator looks for
   it in any list or opens its address directly, **Then** it is not listed and its details are
   answered as "not found", exactly like a submission that does not exist.
6. **Given** submissions in a status, **When** the list is shown, **Then** it never includes the
   analysed draft or a saved recipe, and offers no action other than opening details (and, for
   failed submissions, retrying).

Saved submissions are never listed or opened by administrators (FR-012).

---

### User Story 3 - Sign in to and work in the admin area (Priority: P1)

The administrator signs in and lands in the admin area at `/admin`, which has its own plain,
functional layout and navigation (Dashboard, AI analysis), in the same design language as the rest
of CookNote. They can change their password and sign out from it. Nobody else can reach any of it.

**Why this priority**: FR-ADM-01, FR-ADM-02, FR-NAV-03 screen 16 and OD-10; every other story
depends on it, and server-side enforcement is the security boundary of the whole feature.

**Independent Test**: Sign in as an administrator and confirm arrival in the admin area; sign in as
a normal user and as an anonymous visitor and confirm every admin screen and every admin request is
refused; confirm the administrator can change their password and sign out.

**Acceptance Scenarios**:

1. **Given** an administrator account, **When** its credentials are entered on the standard
   sign-in screen, **Then** the administrator is signed in and taken to the admin dashboard, even if
   the sign-in started from a user page.
2. **Given** an anonymous visitor, **When** they open any `/admin` address, **Then** they are asked
   to sign in and see no admin content; a direct admin request without a session is refused.
3. **Given** a signed-in user with the `USER` role, **When** they open any `/admin` address or send
   any admin request directly, **Then** it is refused, they see a friendly "no access" screen with a
   way back to their recipes, and no admin data is returned.
4. **Given** a signed-in administrator, **When** they open a user screen (My Recipes, Add Recipe,
   Saved, Profile, account settings other than password change) or send a user request directly,
   **Then** it is refused on the server and the screen sends them to the admin dashboard; normal
   users never see an admin navigation entry.
5. **Given** a signed-in administrator, **When** they change their password (current password
   required, same password rules as users) or sign out, **Then** it behaves as for users: other
   sessions end on password change, and sign-out ends the session.
6. **Given** an administrator's session has expired, **When** they act in the admin area, **Then**
   they are asked to sign in again and returned to the admin area.

An administrator can still browse Explore and open public recipes and profiles like an anonymous
visitor, with no extra power there (FR-007).

---

### User Story 4 - See the dashboard (Priority: P2)

On entering the admin area the administrator sees four figures: total users, total recipes, pending
submissions and failed submissions. Pending and failed figures link to the matching submission list.

**Why this priority**: FR-ADM-03; useful at a glance, but monitoring and retry work without it.

**Independent Test**: Create a known number of users, recipes and submissions in each status; open
the dashboard and confirm each figure matches exactly, then change the data and reload.

**Acceptance Scenarios**:

1. **Given** known data, **When** the administrator opens the dashboard, **Then** total users
   counts accounts with the `USER` role (administrators excluded), total recipes counts every saved
   recipe (private and public), pending submissions counts submissions waiting for or in analysis,
   and failed submissions counts failed submissions.
2. **Given** the dashboard is open, **When** the data changes and the administrator reloads or
   refreshes it, **Then** the figures are current.
3. **Given** the pending or failed figure, **When** the administrator selects it, **Then** the AI
   analysis list opens: for failed, the failed list; for pending, the waiting list, from which
   the in-progress list is one selection away. The pending figure's label says that it counts
   both waiting and in-progress submissions.
4. **Given** the figures cannot be loaded, **When** the dashboard opens, **Then** a friendly error
   with a retry action is shown instead of wrong or partial numbers.

---

### User Story 5 - Create the first administrator locally (Priority: P2)

The operator turns on the admin bootstrap in the local environment settings with a username and
password and starts CookNote. If no administrator exists, one is created with that username and
password; if one already exists, nothing happens. The operator then turns the bootstrap off and
removes the password from the settings.

**Why this priority**: ADR-0012; there is no other way to obtain an administrator, but it is a
one-time local operation.

**Independent Test**: Start with the bootstrap off and confirm no administrator exists; turn it on
with valid values, start, and confirm exactly one administrator exists and can sign in; start again
and with different values and confirm nothing changes; confirm the password never appears in output.

**Acceptance Scenarios**:

1. **Given** the bootstrap is off (the default), **When** CookNote starts, **Then** no
   administrator is created.
2. **Given** the bootstrap is on with a valid username and password and no administrator exists,
   **When** CookNote starts, **Then** exactly one administrator is created, the startup output names
   the username and the outcome only, and an audit entry records the creation.
3. **Given** the bootstrap is on and an administrator already exists, **When** CookNote starts,
   **Then** nothing is created and the output says the bootstrap was skipped.
4. **Given** the bootstrap is on with a username or password that breaks the registration rules
   (format, reserved names, length, weak password), or a username already taken by any account,
   **When** CookNote starts, **Then** startup stops with a clear error naming the problem, and no
   account is created.
5. **Given** two CookNote instances start at the same time with the bootstrap on, **When** both
   run it, **Then** at most one administrator exists afterwards.

---

### Edge Cases

- **Reserved names**: the bootstrap applies registration's username rules, including reserved names
  (`admin`, `api`, `support`, `root`, `cooknote`, …), so the administrator's username cannot be one
  of them; the operator picks an ordinary name.
- **Owner deletes the submission, its recipe or their account while an administrator views or
  retries it**: the administrator's next request reports that the submission no longer exists; a
  retry of a deleted submission changes nothing. Audit entries already recorded are kept (FR-019).
- **Owner saves the draft while the administrator is looking at the ready submission**: the
  submission becomes `SAVED`; the administrator's next request for it is answered as "not found",
  it leaves the ready list, and a retry is refused as for any non-failed submission (FR-012).
- **Analysis is interrupted after an administrator retry** (application stops mid-analysis):
  automatic recovery handles it exactly as for owner-triggered attempts (ADR-0007).
- **Administrator retries many submissions quickly**: administrator retries are rate-limited per
  administrator (FR-016); an over-limit request is refused with when it may be tried again.
- **Administrator's account is used on two devices**: works like any account; password change ends
  the other sessions.
- **A user's username changes**: admin screens show the current username, since ownership uses the
  immutable account identifier (BR-01).
- **Failure details are long or contain unusual characters**: they are shown in full as plain text,
  never interpreted as markup.
- **Dashboard or lists with no data at all** (fresh install): figures show zero and lists show their
  empty state.
- **An administrator opens a public recipe address or a user's profile address**: it behaves as for
  an anonymous visitor: public content is shown, with no save, edit or other action and no
  administrator power (FR-007).
- **An administrator opens a page that requires a normal user** (for example `/`, `/recipes/new`,
  `/saved`, `/profile`): they are sent to the admin dashboard; the matching requests are refused on
  the server (FR-007).
- **A normal user signs in after opening `/admin`**: they are signed in normally and shown the "no
  access" screen, with a way to their recipes.

## Requirements *(mandatory)*

### Functional Requirements

**Role, bootstrap and access**

- **FR-001** (§2, FR-ADM-07): The system MUST support two roles, `USER` and `ADMIN`. Registration
  MUST still create only `USER` accounts, and no screen or request can create an administrator,
  promote or demote an account, or change any account's role.
- **FR-002** (§2, ADR-0012, NFR-SEC-09): The first administrator MUST be creatable only through the
  opt-in local bootstrap: off by default; turned on, and given a username and password, only through
  environment settings that are never committed (the example settings file lists them with empty
  values); does nothing if any administrator exists; otherwise creates exactly one administrator,
  applying registration's username and password rules (including reserved names and the weak-password
  list) and stopping startup with a clear error on invalid input or a taken username; runs as one
  all-or-nothing step so concurrent starts cannot create two administrators.
- **FR-003** (ADR-0012, NFR-SEC-08, NFR-DEV-03): The bootstrap MUST report only the username and
  the outcome (created, skipped, failed with reason), never the password, and MUST record an audit
  entry when it creates an administrator.
- **FR-004** (FR-ADM-02, NFR-SEC-03, BR-10): Every admin capability MUST be authorized on the server
  for every request: only a signed-in account with the `ADMIN` role may use it. Requests without a
  session MUST be refused as unauthenticated; requests from `USER` accounts MUST be refused as
  forbidden; neither refusal may reveal any admin data. Hiding controls is never the protection.
- **FR-005** (FR-ADM-01, FR-NAV-03, §6.5): The admin area MUST live under `/admin` with its own
  functional layout and navigation (Dashboard, AI analysis, change password, sign out), using the
  Warm Cookbook design language, and MUST show a friendly "no access" screen to signed-in users
  without the `ADMIN` role and a sign-in prompt to anonymous visitors.
- **FR-006** (OD-10, FR-NAV-03 screen 16, FR-AUTH-12, FR-AUTH-13): Administrators MUST sign in on
  the standard sign-in screen, which serves as the "Admin login" screen; after sign-in an
  administrator MUST be taken to the admin dashboard and a user to their usual destination. There is
  no separate admin sign-in screen. Sign-in messages MUST NOT reveal whether an account is an
  administrator before sign-in succeeds. Administrator sign-in has the same rate limiting,
  brute-force protection and session timeouts as user sign-in.
- **FR-007** (ADR-0012 open question, FR-ADM-06, NFR-SEC-10): An administrator account MUST be
  limited to the admin area, changing its own password and signing out. Every user feature —
  creating submissions, retrying as an owner, saving, listing, editing, publishing or deleting
  recipes, photos, bookmarks, the personal profile, username change and account deletion — MUST be
  refused for it on the server, and the user screens MUST send an administrator to the admin
  dashboard. Open pages (Explore, public recipes, public profiles) behave for an administrator
  exactly as for an anonymous visitor. An administrator owns no recipes, submissions or bookmarks
  and has no public profile.
- **FR-008** (FR-AUTH-11, FR-AUTH-14): An administrator MUST be able to change their own password
  (current password required, same rules as users; other sessions end) and sign out.
- **FR-009** (§2, FR-ADM-07): Following FR-007, an administrator account MUST NOT be deletable or
  renameable through the UI, so the only administrator cannot be removed by accident; the operator can
  reset the database locally if needed.

**Dashboard**

- **FR-010** (FR-ADM-03): The admin dashboard MUST show four current figures: total users (accounts
  with the `USER` role), total recipes (all saved recipes, private and public), pending submissions
  (submissions waiting for or in analysis) and failed submissions. Each figure is a count only and
  reveals no recipe or submission content. Pending and failed figures MUST link to the matching
  submission list.

**AI analysis management**

- **FR-011** (FR-ADM-04, NFR-PERF-01, NFR-PERF-02): Administrators MUST be able to list submissions
  of one chosen status at a time, newest status change first, paged on the server, with for each:
  owner's current username, submitted time, last status change time, number of attempts and the
  start of the original text (plain text).
- **FR-012** (FR-ADM-04, NFR-SEC-10): The statuses an administrator can list and open MUST be
  exactly waiting for analysis, in progress, failed and ready for review. `SAVED` submissions MUST
  be left out of every admin list and detail view, and a request for one MUST be answered as "not
  found", indistinguishable from a submission that does not exist, so that no saved recipe's content
  reaches an administrator.
- **FR-013** (FR-ADM-04, FR-SUB-07): Opening a submission MUST show the full original text (plain
  text, never interpreted as markup), the owner's current username, the status, submitted and last
  status change times, and its retry history: every attempt with number, trigger (owner submission,
  owner retry, automatic recovery or administrator retry with the administrator's username), start
  and end times, outcome, and for failed or interrupted attempts the failure category and technical
  details.
- **FR-014** (FR-SUB-08, FR-ADM-06, NFR-SEC-10): No admin screen or response MAY include an analysed
  draft, a saved recipe, a photo, or a link that opens a private recipe; administrators MUST have no
  way to save, publish, unpublish, edit or delete a draft or recipe.
- **FR-015** (FR-SUB-05, FR-SUB-06, FR-SUB-07, FR-SUB-08): Administrators MUST be able to retry a
  failed submission. The retry MUST return it to waiting for analysis and record a new attempt
  triggered by that administrator; it MUST be idempotent with owner and other administrator retries
  (at most one new analysis; every request told the resulting status); it MUST be refused, without
  change, for a submission that is not failed or no longer exists; and a successful result MUST make
  the draft available to the owner only, never saving or publishing anything.
- **FR-016** (OD-03, NFR-SEC-05): Administrator retries MUST NOT be subject to the owner's retry
  cooldown or owner retry limit and MUST NOT change the owner's count or cooldown. They MUST be
  rate-limited per administrator by a configurable limit (default 30 retries per minute); an
  over-limit request is refused with when it may be tried again.
- **FR-017** (§6.5): Every admin screen MUST handle loading, empty, error, unauthorized, expired
  session and network interruption states with friendly messages and in-app dialogs, never browser
  alerts.

**Audit log**

- **FR-018** (FR-ADM-05): The system MUST record an audit entry for every administrator action:
  bootstrap creation of an administrator, administrator sign-in and sign-out, administrator password
  change, opening a submission's details, and every administrator retry request (accepted or
  refused, with the reason). Each entry holds when it happened, which administrator (or the
  bootstrap) acted, the action, the target's identifier where there is one, and the result.
- **FR-019** (FR-ADM-05, NFR-SEC-08, FR-AUTH-17): Audit entries MUST NOT contain passwords, session
  identifiers, original text, failure details or any recipe content. They are append-only (no screen
  or request changes or deletes them) and are kept when the target submission, recipe or account is
  deleted, holding only its opaque identifier.
- **FR-020** (FR-ADM-05): An audit entry MUST be recorded together with the action it describes:
  an action whose entry cannot be recorded does not take effect.

**Quality**

- **FR-021** (NFR-A11Y-01): Admin screens MUST meet WCAG 2.2 AA: keyboard access, visible focus,
  labelled controls, status conveyed by text and not colour alone, figures and tables readable by
  screen readers, and touch targets around 44–48 CSS px.
- **FR-022** (ADR-0014, NFR-SEC-07): Admin errors MUST use the standard problem-details format with
  a stable code per failure (for example not an administrator, submission not found, submission not
  failed, administrator retry rate-limited) and never expose stack traces or internal details beyond
  the attempt failure details deliberately shown in FR-013.
- **FR-023** (NFR-DEV-02): Every new setting (bootstrap switch, username, password; administrator
  retry rate limit) MUST be documented in the example settings file and the configuration contract
  without real values.

### Key Entities

- **Account role**: each account has exactly one role, `USER` or `ADMIN`. Only the bootstrap creates
  `ADMIN` accounts; nothing changes a role.
- **Administrator**: an account with the `ADMIN` role; username and password follow the registration
  rules. Owns no recipes, submissions or bookmarks and has no public profile (feature 007 already
  answers non-`USER` profile addresses with "not found").
- **Analysis attempt** (extended): its trigger may now also be an administrator retry, recording
  which administrator triggered it. Administrator retries are not counted as owner retries.
- **Audit entry**: an append-only record of one administrator action — time, acting administrator
  (or the bootstrap), action, target identifier (optional), result and refusal reason (optional). No
  user content. Kept independently of the target's lifetime.
- **Dashboard figures**: four counts computed from current data when requested; not stored.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of admin capabilities refuse anonymous visitors and `USER` accounts, verified by
  an automated test for every admin capability with both kinds of caller.
- **SC-002**: Critical journey §7.8 (retry failed AI analysis as an administrator, the owner then
  reviewing and saving the draft) passes as an automated end-to-end test.
- **SC-003**: From the dashboard, an administrator can reach a specific failed submission, read why
  it failed and retry it in at most 4 interactions and under 1 minute.
- **SC-004**: 100% of administrator actions listed in FR-018 produce exactly one audit entry, and
  0 audit entries contain a password, session identifier, original text, failure detail or recipe
  content, verified by automated tests.
- **SC-005**: 0 admin screens or responses contain an analysed draft, a saved recipe's content or
  a photo, verified by automated tests over every admin response.
- **SC-006**: Dashboard figures equal the true counts in 100% of tested data sets, and the dashboard
  and each submission list page appear within 2 seconds with 10,000 users and 100,000 submissions
  in a local environment.
- **SC-007**: Across repeated and concurrent starts with the bootstrap on, exactly one administrator
  exists afterwards in 100% of runs, and the password appears in 0 lines of output.
- **SC-008**: Simultaneous owner and administrator retries of one failed submission start exactly
  one new analysis in 100% of runs.
- **SC-009**: Admin screens pass automated accessibility checks with no WCAG 2.2 AA violations and
  are fully usable by keyboard.

## Assumptions

- **One administrator is the normal case.** The bootstrap creates the first; creating more is a
  future feature (§2). Nothing in this feature depends on there being exactly one.
- **The audit log has no viewer in the MVP.** Entries are recorded and kept indefinitely in the
  local database; reading them is an operator task. A viewer would be a separate, approved feature.
- **Opening a submission's details is audited** because it shows a user's original text to someone
  other than its owner; listing is not audited, as it shows only the start of the text.
- **The owner is not notified** of an administrator retry (notifications are excluded, §8); they see
  the changed status on their submissions screen as for any status change.
- **Administrator retries do not count toward the owner's limit** (FR-016); the owner's remaining
  retries are unchanged, so an administrator retry never makes an owner's situation worse.
- **"Pending submissions" on the dashboard** counts submissions waiting for analysis and those in
  analysis, since both are unfinished work; the list lets the administrator see them separately.
- **Administrator usernames follow the registration rules**, including reserved names; reserved
  names exist so that no user can impersonate the service, and an administrator's name never appears
  publicly.
- **Administrator sessions** use the same server-side session mechanism, timeouts and CSRF protection
  as users (ADR-0006).
- **Decisions recorded**: OD-10 is recorded as resolved in requirements §10, and the ADR-0012 open
  question is answered in ADR-0012 (both 2026-12-13).
