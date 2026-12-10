# Feature Specification: Accounts and Authentication

**Feature Branch**: `002-accounts-auth`

**Created**: 2026-12-10

**Status**: Draft

**Input**: User description: "Accounts and authentication for CookNote (requirements §3.1, FR-AUTH-01 to FR-AUTH-17; NFR-SEC-01, -02, -03, -05, -08; BR-01, BR-06, BR-10; ADR-0006, ADR-0011). Username and password only; no email is collected. Users can register (username, password, confirmation; the form states clearly that there is no password recovery), log in, log out, change their username (availability checked first), change their password, and permanently delete their account after re-entering their password and seeing a warning that it cannot be undone. Username rules: 3–30 letters, numbers or underscores; unique regardless of letter case; reserved names rejected (at least admin, api, support, root, cooknote); the username is also the public display name. Password rules: at least 8 characters with no character-class rules; common weak passwords rejected; show/hide on every password field. Server-side sessions in secure, HttpOnly cookies with CSRF protection; passwords stored with an adaptive hash; login rate-limited and protected against brute force; logout, password change and account deletion invalidate the affected sessions. Ownership always uses an immutable internal user ID, never the username. Registration always creates a USER account. The ADMIN role, the first-admin bootstrap (ADR-0012) and the admin login (OD-10) belong to the later admin feature. Account deletion in this feature removes the account and its sessions; the cascades to recipes, photos, submissions and bookmarks (FR-AUTH-17, BR-06) are added by the features that introduce those data, and this feature must not create tables or columns for them. Screens: Login, Registration, Account settings, Change password, Delete account confirmation, plus a minimal signed-in landing page with the username and a logout action; full app navigation arrives with My Recipes. Use the Warm Cookbook design and WCAG 2.2 AA, follow ADR-0014 for errors, and never log passwords, session IDs or other sensitive data. Must resolve: OD-04 (session idle and absolute timeouts) and OD-05 (source of the common-weak-password list)."

**Traces to**: FR-AUTH-01 to FR-AUTH-17 (FR-AUTH-17 partially, see Scope); NFR-SEC-01, NFR-SEC-02,
NFR-SEC-03, NFR-SEC-04, NFR-SEC-05, NFR-SEC-07, NFR-SEC-08; NFR-A11Y-01; BR-01, BR-06, BR-10;
FR-NAV-03 screens 1, 2, 13, 14, 15; requirements §6.5 (Warm Cookbook design);
Constitution principles II, III, IV, VI; ADR-0006, ADR-0011, ADR-0014.
Resolves open decisions OD-04 and OD-05.

## Scope

**In scope**: registration, login, logout, the signed-in landing page, username change, password
change, account deletion (account and its sessions), session handling, login throttling, and the
six screens listed below.

**Out of scope for this feature** (delivered by later features):

- The `ADMIN` role, the first-admin bootstrap (ADR-0012), the admin login and OD-10.
- Removal of recipes, photos, submissions and bookmarks on account deletion. Each feature that
  introduces one of these kinds of data extends account deletion to remove it in the same
  transaction (FR-AUTH-17, BR-06, ADR-0011). This feature creates no tables, columns or
  placeholders for them.
- Public user profiles (FR-PRF-*) and full app navigation (FR-NAV-01, FR-NAV-02).

**Never built** (requirements §8): email collection, email-based password recovery, or any other
password-recovery mechanism.

## Clarifications

### Session 2026-12-10

- Q: What are the session idle and absolute timeouts (OD-04)? → A: Idle 24 hours, absolute
  14 days (FR-019).
- Q: Which common-weak-password list is used (OD-05)? → A: A bundled, openly licensed public list
  of about the 10,000 most common leaked passwords, checked offline (FR-011). An online
  breached-password service was rejected because it conflicts with local-first development
  (Constitution VII, NFR-DEV-01).

## User Scenarios & Testing *(mandatory)*

Actors: an **anonymous visitor** (not signed in) and a **signed-in user** (`USER` role).

### User Story 1 - Register an account (Priority: P1)

A visitor opens the Registration screen, chooses a username, types a password twice and creates
an account. The screen tells them clearly, before they submit, that CookNote has no password
recovery, so a forgotten password means the account cannot be recovered. After registering
they are signed in and arrive at the signed-in landing page, which greets them by username.

**Why this priority**: Without accounts no other CookNote capability can exist; registration is
the first step of critical user journey 1.

**Independent Test**: On an empty system, register a new account through the Registration
screen and confirm the landing page shows the chosen username; then try each invalid input and
confirm it is rejected with a clear message.

**Acceptance Scenarios**:

1. **Given** a visitor on the Registration screen, **When** they view the form, **Then** a
   notice stating that there is no password recovery is visible without scrolling past the
   submit button.
2. **Given** a valid, available username and a matching valid password and confirmation,
   **When** the visitor submits, **Then** a `USER` account is created, the visitor is signed in,
   and the landing page shows their username exactly as they typed it.
3. **Given** the username `Cook_Book` already exists, **When** a visitor tries to register
   `cook_book`, **Then** registration is refused with a "username is not available" message and
   no account is created.
4. **Given** a visitor enters a reserved name in any letter case (for example `Admin`), **When**
   they submit, **Then** registration is refused with a "username is not available" message.
5. **Given** a username shorter than 3 or longer than 30 characters, or containing anything other
   than letters, numbers and underscores (for example a space, hyphen or accented letter),
   **When** the visitor submits, **Then** the form shows a message explaining the username rules.
6. **Given** a password shorter than 8 characters, a password on the common-weak-password list,
   or a confirmation that does not match, **When** the visitor submits, **Then** the form shows a
   message for the specific problem and no account is created.
7. **Given** a password of 8 or more characters made only of lowercase letters that is not on the
   weak-password list, **When** the visitor submits, **Then** it is accepted (no character-class
   rules).
8. **Given** any password field, **When** the visitor activates its show/hide control, **Then**
   the password becomes readable (or hidden again) without losing what was typed, and the
   control's state is announced to assistive technology.

---

### User Story 2 - Log in and log out (Priority: P1)

A registered user opens the Login screen, enters their username and password and arrives at the
signed-in landing page. From the landing page they log out and return to a signed-out state.
Repeated failed attempts are slowed down so passwords cannot be guessed at scale.

**Why this priority**: Returning to an account is as essential as creating it; every protected
feature depends on a trustworthy signed-in state.

**Independent Test**: With an existing account, log in, confirm the landing page, log out, and
confirm that protected screens now require login again; then exceed the failed-attempt limit
and confirm further attempts are refused for the throttling period.

**Acceptance Scenarios**:

1. **Given** an existing account `Cook_Book`, **When** the user logs in as `cook_book` with the
   correct password, **Then** they are signed in and see the landing page showing `Cook_Book`.
2. **Given** a wrong password or a username that does not exist, **When** the user submits,
   **Then** the same generic message ("username or password is incorrect") is shown in both
   cases.
3. **Given** a signed-in user, **When** they log out, **Then** their session ends, they see the
   Login screen, and using the browser's Back button does not show protected content.
4. **Given** a user has just logged out, **When** any request is made with the session they
   held, **Then** it is treated as signed out.
5. **Given** a visitor who is not signed in, **When** they open a protected screen (landing page,
   Account settings, Change password, Delete account), **Then** they are sent to the Login screen
   and, after logging in, returned to the screen they asked for.
6. **Given** a signed-in user, **When** they open the Login or Registration screen, **Then** they
   are sent to the landing page.
7. **Given** 5 failed login attempts for the same username from the same client within
   15 minutes, **When** a sixth attempt is made (even with the correct password), **Then** it is
   refused with a message saying to wait and try again later, and the wait time is stated.
8. **Given** a signed-in user who is inactive for longer than the idle timeout, or whose session
   is older than the absolute timeout, **When** they next act, **Then** they are treated as
   signed out and sent to the Login screen with a message that their session ended.

---

### User Story 3 - Change password (Priority: P2)

A signed-in user opens Change password from Account settings, enters their current password and
a new password twice, and saves. Any other device where they were signed in is signed out.

**Why this priority**: Without password recovery, the ability to change a password the user
fears is compromised is the main account-protection tool.

**Independent Test**: Sign in on two browsers, change the password in one, confirm the other is
signed out, the old password no longer works and the new one does.

**Acceptance Scenarios**:

1. **Given** a signed-in user, **When** they enter the correct current password and a valid,
   confirmed new password, **Then** the password is changed and a confirmation is shown.
2. **Given** the user was also signed in on another device, **When** the password change
   succeeds, **Then** the other device's session no longer works, and the device where the
   change was made stays signed in with a new session.
3. **Given** a wrong current password, **When** the user submits, **Then** the change is refused
   and nothing is altered.
4. **Given** a new password that breaks the password rules or does not match its confirmation,
   **When** the user submits, **Then** the change is refused with the specific reason.
5. **Given** the password has been changed, **When** anyone logs in with the old password,
   **Then** login fails.

---

### User Story 4 - Change username (Priority: P2)

A signed-in user opens Account settings, types a new username, sees whether it is available,
and saves it. The new username is shown everywhere from then on; their account and everything it
owns stay the same.

**Why this priority**: The username is the public display name (FR-AUTH-07), so users need to be
able to change it; it is less urgent than signing in or protecting the account.

**Independent Test**: Change a username, log out, log in with the new username, and confirm the
old one is rejected for login and is free for others to register.

**Acceptance Scenarios**:

1. **Given** a signed-in user on Account settings, **When** they enter a candidate username,
   **Then** they are told whether it is available before they save.
2. **Given** an available, valid new username, **When** the user saves, **Then** the username is
   changed, the landing page shows the new name, and the internal account identity is unchanged.
3. **Given** the candidate is taken by another account (in any letter case), reserved or breaks
   the username rules, **When** the user saves, **Then** the change is refused with the reason.
4. **Given** the user only changes the letter case of their own username (for example
   `cook_book` → `Cook_Book`), **When** they save, **Then** the change is accepted.
5. **Given** availability was reported as free but another user takes the name before saving,
   **When** the user saves, **Then** the change is refused as "not available" and the current
   username is kept.
6. **Given** a username change has been applied, **When** anyone logs in with the old username,
   **Then** login fails, and the old username can be registered by someone else.

---

### User Story 5 - Delete account permanently (Priority: P2)

A signed-in user chooses to delete their account. The Delete account screen warns that deletion
is permanent and cannot be undone, and asks for their password. On confirmation the account and
all its sessions are removed and the user is signed out.

**Why this priority**: Users must be able to leave and have their data removed (critical user
journey 9); it is a privacy guarantee rather than an everyday action.

**Independent Test**: Sign in on two browsers, delete the account from one, confirm both are
signed out, the credentials no longer work, and the username can be registered again.

**Acceptance Scenarios**:

1. **Given** a signed-in user on the Delete account screen, **When** the screen opens, **Then** a
   clear warning states that deletion is permanent and cannot be undone, before the password
   field and confirm action.
2. **Given** the correct password, **When** the user confirms, **Then** the account is removed,
   every session of the user (on all devices) ends, and the user sees a signed-out screen that
   confirms the deletion.
3. **Given** a wrong password, **When** the user confirms, **Then** nothing is deleted and an
   error is shown.
4. **Given** an account was deleted, **When** anyone tries to log in with its credentials,
   **Then** login fails with the generic message, and the username is available for
   registration.
5. **Given** the user cancels from the Delete account screen, **When** they return to Account
   settings, **Then** nothing has changed.

---

### Edge Cases

- **Simultaneous registration or rename to the same username** (in any letter case): exactly one
  succeeds; the other is told the name is not available.
- **Leading or trailing spaces** in a username: rejected by the username rules, not silently
  trimmed. Passwords are used exactly as typed, including spaces.
- **Unicode look-alikes** (for example a Cyrillic "а"): rejected, because only the letters A–Z and
  a–z, digits 0–9 and underscore are allowed.
- **Reserved names with different case or as a rename target** (for example renaming to `ROOT`):
  rejected exactly as at registration.
- **Password equal to the username** (ignoring case): rejected as weak.
- **Very long passwords**: accepted up to 128 characters; longer input is refused with a message,
  never silently truncated.
- **Changing the password to the current password**: refused with a message that the new
  password must be different.
- **Request with a missing or wrong anti-forgery token**: any state-changing action is refused
  and nothing is changed; the user sees a friendly "please try again" message.
- **Session ended elsewhere** (logout on this device in another tab, password change or deletion
  on another device): the next action in this tab sends the user to the Login screen with a
  "your session has ended" message; no partial change is applied.
- **Throttled login**: the throttle is per username and client, so a person guessing passwords
  for one account cannot lock other users out, and the real owner logging in from another client
  is not blocked by the attacker's failures.
- **Throttling more broadly**: a single client that fails too often across many usernames is also
  refused for a period (see FR-014).
- **Network failure or server error during any form submission**: the form keeps the user's
  input (except password fields, which are cleared), shows a friendly error, and the user can
  retry. Double submission of the same form is prevented while a request is in progress.
- **Deletion is interrupted part way**: the account is either fully deleted with all its sessions
  or not deleted at all.

## Requirements *(mandatory)*

### Functional Requirements

**Registration**

- **FR-001** (FR-AUTH-01): The system MUST let a visitor create an account by providing a
  username, a password and a password confirmation. No email address or other personal data is
  requested.
- **FR-002** (FR-AUTH-02): The Registration screen MUST state clearly, before submission, that
  there is no password recovery and a forgotten password cannot be reset.
- **FR-003** (FR-AUTH-01, §2): Every account created by registration MUST have the `USER` role.
  No input can request or influence a different role.
- **FR-004**: After successful registration the new user MUST be signed in and taken to the
  signed-in landing page.

**Username rules**

- **FR-005** (FR-AUTH-03): A username MUST be 3–30 characters made only of ASCII letters (A–Z,
  a–z), digits (0–9) and underscores. Anything else, including spaces, MUST be rejected.
- **FR-006** (FR-AUTH-04): Usernames MUST be unique regardless of letter case. The system MUST
  keep the letter case the user chose for display, and MUST match usernames case-insensitively
  for login and availability.
- **FR-007** (FR-AUTH-05): The system MUST reject reserved usernames in any letter case. The list
  MUST contain at least `admin`, `api`, `support`, `root` and `cooknote`, and MUST apply to both
  registration and username change.
- **FR-008** (FR-AUTH-06): A signed-in user MUST be able to check whether a candidate username is
  available, and MUST be able to change their username. Availability and all username rules MUST
  be checked again when the change is applied, so that two users can never end up with the same
  username.
- **FR-009** (FR-AUTH-07): The username MUST be the only name shown for the user. There is no
  separate display-name field.

**Password rules**

- **FR-010** (FR-AUTH-08): A password MUST be at least 8 and at most 128 characters. No
  character-class composition rules (uppercase, digits, symbols) may be imposed.
- **FR-011** (FR-AUTH-09): The system MUST reject passwords that appear on the common-weak-password
  list (compared case-insensitively) and passwords equal to the username (ignoring case). The
  list (OD-05) is a bundled, openly licensed public list of about the 10,000 most common leaked
  passwords, checked entirely offline. Its license MUST allow redistribution in the repository,
  and its source and license MUST be recorded alongside it.
- **FR-012** (FR-AUTH-10): Every password field (registration, confirmation, login, current
  password, new password, deletion confirmation) MUST offer a show/hide control. Passwords MUST
  be hidden by default.
- **FR-013** (FR-AUTH-11): A signed-in user MUST be able to change their password by entering
  the current password and a new password with confirmation. The new password MUST follow
  FR-010 and FR-011 and MUST differ from the current password.

**Sessions and login**

- **FR-014** (FR-AUTH-12, FR-AUTH-13, NFR-SEC-05): Users MUST be able to log in with username and
  password and log out. Failed login attempts MUST be throttled:
  - after 5 failed attempts for the same username from the same client within 15 minutes,
    further attempts for that username from that client are refused for 15 minutes;
  - after 20 failed attempts from the same client within 15 minutes, regardless of username,
    further attempts from that client are refused for 15 minutes;
  - a refused attempt MUST NOT reveal whether the password would have been correct;
  - a successful login resets the per-username failure count for that client.
- **FR-015**: Failed login messages MUST NOT reveal whether the username exists.
- **FR-016** (NFR-SEC-02): The signed-in state MUST be held only in a server-side session
  referenced by a cookie that scripts cannot read, that is sent only over secure connections
  outside local development, and that is not sent with cross-site requests. No authentication
  token may be kept in browser storage.
- **FR-017** (NFR-SEC-02): Every state-changing request MUST carry a valid anti-forgery (CSRF)
  token; requests without one MUST be refused with no change applied.
- **FR-018**: A new session identifier MUST be issued at login and at registration, so that a
  session identifier known before sign-in cannot be used after it.
- **FR-019** (OD-04): A session MUST end after a period of inactivity (idle timeout) and after a
  maximum lifetime regardless of activity (absolute timeout). The idle timeout is 24 hours and
  the absolute timeout is 14 days. Both are configuration settings.
- **FR-020** (FR-AUTH-14): Session invalidation:
  - logout ends the current session only;
  - password change ends every other session of the user and replaces the current session with
    a new one, so the user stays signed in on the device used;
  - account deletion ends every session of the user.
- **FR-021**: Sessions MUST survive a restart of the application, so that a restart does not sign
  every user out, and invalidation MUST remain effective after a restart.

**Account deletion**

- **FR-022** (FR-AUTH-15, FR-AUTH-16): A signed-in user MUST be able to delete their account
  permanently after a screen that warns the deletion cannot be undone and after re-entering
  their password. A wrong password MUST leave everything unchanged.
- **FR-023** (FR-AUTH-17, BR-06): Deleting an account MUST remove the account record and all of
  the user's sessions in one all-or-nothing operation. After deletion the username becomes
  available. (Removal of recipes, photos, submissions and bookmarks is added by the features that
  introduce them; see Scope.)

**Identity, authorization and errors**

- **FR-024** (BR-01): Every account MUST have an internal identifier that never changes, is never
  reused, and is not derived from the username. Anything that refers to a user (sessions now;
  recipes, submissions and bookmarks later) MUST refer to this identifier, never to the username.
- **FR-025** (BR-10, NFR-SEC-03): Every account operation (username change, password change,
  deletion, landing page data) MUST be authorized on the server against the signed-in user and
  MUST act only on that user's own account; no request can name another account to act on.
- **FR-026** (NFR-SEC-04, ADR-0014): All input MUST be validated on the server, whatever the
  screens already check. Errors MUST use the project's standard error format with a stable error
  code per failure (for example username not available, weak password, wrong current password,
  too many attempts, not signed in, session expired), and field-level problems MUST identify the
  field.
- **FR-027** (NFR-SEC-07, NFR-SEC-08): Passwords, password hashes, session identifiers and
  anti-forgery tokens MUST NOT appear in logs or in any response. The value typed as a username in
  a failed login MUST NOT be logged. Security events (login success, login failure, throttling,
  logout, password change, username change, account deletion) MUST be logged with the internal
  user identifier where known and the outcome.
- **FR-028** (NFR-SEC-01): Passwords MUST be stored only as a salted, adaptive (deliberately slow)
  one-way hash. Plain passwords MUST never be stored.

**Screens**

- **FR-029** (FR-NAV-03): The feature MUST provide these screens: Login, Registration, Account
  settings (username change and links to Change password and Delete account), Change password,
  Delete account confirmation, and a minimal signed-in landing page that shows the username and
  offers logout and a link to Account settings. Login and Registration MUST link to each other.
- **FR-030**: Anonymous visitors opening a protected screen MUST be sent to Login and returned to
  the requested screen after logging in. Signed-in users opening Login or Registration MUST be
  sent to the landing page.
- **FR-031** (§6.5): The screens MUST use the Warm Cookbook design (Warm Ivory backgrounds,
  Forest Green primary actions, Muted Sage secondary surfaces, Charcoal text), show consistent
  loading and error states, use in-app messages instead of browser alert dialogs, and work on
  mobile and desktop widths.
- **FR-032** (NFR-A11Y-01): The screens MUST meet WCAG 2.2 AA: every field has a visible label;
  errors are shown in text next to the field, linked to it, and announced to assistive
  technology; keyboard access and visible focus everywhere; touch targets of at least 44 CSS px;
  no information conveyed by colour alone.
- **FR-033** (NFR-REL-02): While a form submission is in progress the submit action MUST be
  disabled to prevent duplicate submissions.

### Key Entities

- **User account**: a registered person. Attributes: immutable internal identifier; username
  (display form as chosen, unique ignoring case); stored password hash; role (`USER` for every
  account created by this feature); creation time. No email or other personal data.
- **Session**: a signed-in state on one device. Belongs to exactly one user account by internal
  identifier; has a creation time and last-activity time, used for the idle and absolute
  timeouts. Removed on logout, timeout, password change (other sessions) or account deletion.
- **Reserved username list**: fixed set of names no account may use, compared ignoring case.
- **Common-weak-password list**: fixed set of about 10,000 commonly leaked passwords that are
  refused, compared ignoring case; bundled from an openly licensed public source (OD-05).
- **Login throttle record**: count of recent failed attempts per username-and-client and per
  client, used for FR-014. Holds no password and is not exposed to users.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A first-time visitor can register and reach the signed-in landing page in under
  1 minute.
- **SC-002**: A returning user can log in in under 15 seconds.
- **SC-003**: 100% of the username and password rules (length, characters, case-insensitive
  uniqueness, reserved names, weak passwords, password equal to username, confirmation mismatch)
  are covered by automated tests, and every rule rejects invalid input with a message naming the
  problem.
- **SC-004**: In automated tests, a session that has been logged out, timed out, replaced by a
  password change, or belonged to a deleted account is refused in 100% of attempts, including
  after an application restart.
- **SC-005**: In automated tests, the sixth failed login within 15 minutes for one username from
  one client is refused in 100% of attempts, while the same username from a different client and
  other usernames from the throttled client (below 20 failures) can still log in.
- **SC-006**: When two attempts to claim the same username (in any letter case) run at the same
  time, exactly one succeeds in 100% of test runs.
- **SC-007**: A search of all log output produced by the full automated test suite finds zero
  occurrences of any test password, session identifier or anti-forgery token.
- **SC-008**: Automated accessibility checks report zero WCAG 2.2 AA violations on all six
  screens, and each screen can be completed using only the keyboard.
- **SC-009**: After account deletion, the deleted credentials fail to log in, no session of the
  user remains, and the username can be registered again, in 100% of test runs; an interrupted
  deletion leaves the account fully intact.
- **SC-010**: State-changing requests without a valid anti-forgery token are refused with no
  change in 100% of tested cases.

## Assumptions

- **Throttling values**: 5 failures per username and client and 20 failures per client, each in
  a 15-minute window with a 15-minute block, are reasonable defaults for a personal recipe app.
  They are configuration settings, so they can be changed without code changes. "Client" means
  the network address the request comes from.
- **Password change keeps the user signed in**: the current device gets a new session and all
  other sessions end. This meets ADR-0006 ("all of the user's sessions" are invalidated), because
  the session that existed before the change no longer works.
- **Username change needs no password**: the user is already signed in; the change is not
  destructive and does not affect sign-in security. Old usernames become available to others
  immediately; links to recipes stay valid because they use stable recipe identifiers (BR-02,
  FR-PRF-04).
- **No re-authentication for viewing settings**: only password change and account deletion ask
  for the current password.
- **Registration is not separately rate-limited** in the MVP; the requirements ask for rate
  limiting on login only (NFR-SEC-05). This can be added later if abuse appears.
- **Maximum password length of 128 characters** guards against denial of service through very
  long passwords while allowing passphrases.
- **Local development** uses plain HTTP on the same origin through the frontend dev-server proxy.
  The cookie's secure-only setting is on by default everywhere, including local development,
  because current Chrome, Edge and Firefox accept secure cookies on `localhost`. It can be
  switched off only through local configuration, for a browser that rejects it. Automated
  tests switch it off because they use plain HTTP clients.
- **Role data**: the account stores a role so that authorization can check it, but this feature
  only creates and uses `USER`. Adding `ADMIN` is part of the admin feature.
- **Landing page**: the minimal signed-in landing page is temporary and will be replaced by
  My Recipes when that feature adds full navigation.
- **Recording decisions**: the owner chose the OD-04 and OD-05 answers on 2026-12-10. They are
  recorded as resolved in requirements §10 with the owner's approval.
- **Choosing the weak-password list**: the specific public list and the check of its license are
  done during planning; if no suitably licensed list of that size exists, the owner is asked
  before anything else is chosen.
