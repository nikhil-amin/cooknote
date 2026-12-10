---

description: "Task list for feature 002-accounts-auth"
---

# Tasks: Accounts and Authentication

**Input**: Design documents from `specs/002-accounts-auth/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III). Within each story, test tasks come first and must
fail before the implementation tasks that make them pass. Integration tests (`*IT.java`) run
against Testcontainers PostgreSQL through `PostgresTestcontainer`. They never use an in-memory
database.

**Organization**: Tasks are grouped by user story (spec US1–US5), so each story can be
implemented and tested on its own once the foundation is in place.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: User story the task belongs to (US1–US5)
- Paths are relative to the repository root. Backend Java root:
  `backend/src/main/java/com/nikhilamin/cooknote/` (written `…/` below). Backend test root:
  `backend/src/test/java/com/nikhilamin/cooknote/` (written `test…/`).

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Dependencies, resources and configuration that every later task needs.

- [X] T001 Add the backend dependencies to `backend/pom.xml`:
  - `spring-boot-starter-security`, `spring-boot-starter-session-jdbc` and
    `spring-boot-starter-data-jpa` (Boot-managed versions);
  - `org.bouncycastle:bcprov-jdk18on` 1.87 as a `<properties>` version;
  - `spring-boot-starter-security-test` with test scope.

  Add a one-line comment for each that cites research R1, R2, R5 and R9. Run
  `.\mvnw -q dependency:resolve` in `backend/`.
- [X] T002 [P] Add `react-router` ~8.5 (dependency) and `@axe-core/playwright` ~4.14
  (devDependency) to `frontend/package.json` with `npm install`, and commit the updated
  `frontend/package-lock.json`. Justified in research R16 and R17.
- [X] T003 [P] Download SecLists `Passwords/Common-Credentials/10k-most-common.txt` verbatim
  to `backend/src/main/resources/account/weak-passwords.txt`. Create
  `backend/src/main/resources/account/weak-passwords.LICENSE.txt` with the MIT license text,
  the copyright line "Copyright (c) 2018 Daniel Miessler", the source URL and the retrieval
  date (research R6).
- [X] T004 [P] Add the seven settings from
  [contracts/configuration.md](contracts/configuration.md) to `.env.example`, each with a
  comment and its default value. Add the same seven rows to the table in
  `specs/001-project-foundation/contracts/configuration.md`.
- [X] T005 Configure `backend/src/main/resources/application.yaml`:
  - `server.servlet.session.timeout: ${COOKNOTE_SESSION_IDLE_TIMEOUT:24h}`.
  - `server.servlet.session.cookie`: `name: COOKNOTE_SESSION`, `http-only: true`,
    `same-site: strict`, `secure: ${COOKNOTE_SESSION_COOKIE_SECURE:true}`.
  - `spring.session.jdbc.initialize-schema: never`.
  - `spring.jpa.hibernate.ddl-auto: validate` and `spring.jpa.open-in-view: false`.
  - `cooknote.session.absolute-timeout: ${COOKNOTE_SESSION_ABSOLUTE_TIMEOUT:14d}`.
  - `cooknote.login-throttle.*` bound to the four `COOKNOTE_LOGIN_*` settings.

  In `backend/src/test/resources/application-test.yaml`, set
  `server.servlet.session.cookie.secure: false`.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Schema, entity, security filter chain, error format, shared policies, test
helpers and frontend plumbing that every story uses.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation (write first; they must fail)

- [X] T006 [P] Update `test…/shared/config/FlywayMigrationIT.java` to assert:
  - the schema version is `3`;
  - tables `user_account`, `spring_session` and `spring_session_attributes` exist;
  - the unique index `user_account_username_lower_uq` exists;
  - inserting `Cook_Book` and then `cook_book` fails;
  - a username of `a b` and a role of `ADMIN` are rejected by the check constraints.

  Constraints are per data-model.md `UserAccount.username` and `UserAccount.role`.
- [X] T007 [P] Create `test…/account/UsernamePolicyTest.java`:
  - 3 and 30 characters accepted; 2 and 31 rejected;
  - space, hyphen, accented letter and Cyrillic `а` rejected;
  - every reserved name from research R7 rejected in lower, upper and mixed case;
  - leading or trailing spaces rejected, not trimmed.
- [X] T008 [P] Create `test…/account/PasswordPolicyTest.java`:
  - 7 characters rejected `PASSWORD_TOO_SHORT`; 8 accepted;
  - 128 accepted; 129 rejected `PASSWORD_TOO_LONG`, with length counted in code points
    (include an emoji case);
  - an all-lowercase non-listed password accepted;
  - a listed password in any case rejected `PASSWORD_TOO_COMMON`;
  - username equal ignoring case rejected `PASSWORD_MATCHES_USERNAME`;
  - an unchanged password rejected `PASSWORD_UNCHANGED`;
  - spaces kept exactly as typed.
- [X] T009 [P] Create `test…/account/WeakPasswordListTest.java`: loads the bundled resource,
  has more than 10,000 entries, matches case-insensitively, and does not contain a random
  20-character string.
- [X] T010 [P] Create `test…/shared/security/SessionPropertiesTest.java`: valid defaults
  bind; an absolute timeout shorter than the idle timeout fails binding with a message naming
  both settings.
- [X] T011 [P] Create `test…/account/AccountSessionsIT.java`. Seed three `spring_session` rows
  for user A and one for user B, then check:
  - `deleteAllExcept(A, currentSessionId)` leaves only A's current row and B's row;
  - `deleteAll(A)` leaves only B's row;
  - both join the caller's transaction: a rollback restores the rows.
- [X] T012 [P] Extend `test…/shared/web/ApiErrorsTest.java`:
  - a `ValidationFailedException` with two field errors gives 400 `VALIDATION_FAILED` with an
    `errors` array of `{field, code, message}`;
  - a missing required JSON field gives `REQUIRED`;
  - `UsernameUnavailableException` gives 409 `USERNAME_UNAVAILABLE` with `field: "username"`.

  Formats per [contracts/accounts-api.md](contracts/accounts-api.md).
- [X] T013 [P] Create `test…/shared/security/SecurityFilterChainIT.java`:
  - `GET /api/v1/status` and `GET /api/v1/session` are public;
  - `GET /api/v1/account` without a session gives 401 problem JSON with code
    `NOT_AUTHENTICATED`;
  - `POST /api/v1/session` without a CSRF token gives 403 problem JSON with code
    `CSRF_TOKEN_INVALID`;
  - `GET /api/v1/session` sets the `XSRF-TOKEN` cookie and returns `{"authenticated": false}`.

### Implementation for the foundation

- [X] T014 Create `backend/src/main/resources/db/migration/V2__user_account.sql` implementing
  data-model.md `UserAccount.id`, `UserAccount.username`, `UserAccount.password_hash`,
  `UserAccount.role`, `UserAccount.created_at` and `UserAccount.version`, plus the index
  `user_account_username_lower_uq` on `lower(username)`.
- [X] T015 Create `backend/src/main/resources/db/migration/V3__spring_session.sql` as a
  verbatim copy of `org/springframework/session/jdbc/schema-postgresql.sql` from
  `spring-session-jdbc` 4.2.0, with a header comment naming the source (data-model.md,
  Migrations).
- [X] T016 [P] Create the JPA entity `…/account/UserAccount.java`, mapping data-model.md
  `UserAccount.id` (application-assigned `UUID`, no generator), `UserAccount.username`,
  `UserAccount.password_hash`, `UserAccount.role`, `UserAccount.created_at` and
  `UserAccount.version` (`@Version`). Add a factory `newUser(username, passwordHash, Instant)`
  that sets role `USER`. No public setters except `rename` and `changePasswordHash`.
- [X] T017 [P] Create `…/account/UserAccountRepository.java` with:
  - `findByUsernameIgnoreCase`, as `@Query` on `lower(u.username) = lower(:username)` so the
    `lower()` index is used;
  - `existsByUsernameIgnoreCase`;
  - `findByIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)`).
- [X] T018 [P] Create `…/account/UsernamePolicy.java` (pattern and reserved set from
  research R7, returning a list of `FieldError`). Run it against T007.
- [X] T019 [P] Create `…/account/WeakPasswordList.java`, which loads
  `account/weak-passwords.txt` once into an immutable lowercase `Set`, and
  `…/account/PasswordPolicy.java` (rules from data-model.md Validation, using `FieldError`
  codes from the API contract). Run them against T008 and T009.
- [X] T020 [P] Create `…/account/AccountPrincipal.java`: a `Serializable` record
  `(UUID id, String role)` implementing `UserDetails`, whose `getUsername()` returns
  `id.toString()`, with a fixed `serialVersionUID`. Create
  `…/account/AccountUserDetailsService.java`, which loads by username ignoring case and
  returns a principal carrying the stored hash for verification (data-model.md
  Non-persistent models).
- [X] T021 [P] Create `…/shared/security/SessionProperties.java` (`@ConfigurationProperties`
  `cooknote.session`, validated as T010 requires; the idle value comes from
  `server.servlet.session.timeout`). Create `…/account/LoginThrottleProperties.java`
  (`cooknote.login-throttle`, all values positive).
- [X] T022 [P] Create `…/account/AccountSessions.java`, which uses `JdbcClient` with
  `deleteAll(UUID userId)` and `deleteAllExcept(UUID userId, String currentSessionId)` against
  `spring_session.principal_name` and `session_id` (research R3). Run it against T011.
- [X] T023 [P] Create `…/account/SecurityEventLog.java`: logger `cooknote.security`, method
  `record(event, outcome, @Nullable UUID userId)`, and the event and outcome enums from
  [contracts/accounts-api.md](contracts/accounts-api.md). No other parameters are possible,
  so a username or secret cannot be passed.
- [X] T024 Create `…/account/AccountErrors.java`, with exceptions `ValidationFailedException`
  (a list of `FieldError`), `UsernameUnavailableException`,
  `CurrentPasswordIncorrectException`, `InvalidCredentialsException`,
  `LoginThrottledException(retryAfterSeconds)`, `AlreadyAuthenticatedException` and
  `AccountChangedConcurrentlyException`. Extend `…/shared/web/ApiExceptionHandler.java` to:
  - map each exception to its status and `code` from the API contract;
  - map `MethodArgumentNotValidException` on account DTOs to `VALIDATION_FAILED`, with
    `REQUIRED` for missing or blank fields. Malformed JSON (`HttpMessageNotReadableException`)
    keeps the existing framework 400 from the 001 error-format contract;
  - map `ObjectOptimisticLockingFailureException` to 409 `ACCOUNT_CHANGED_CONCURRENTLY`;
  - add a `Retry-After` header for `LOGIN_THROTTLED`.

  Run it against T012.
- [X] T025 [P] Create `…/shared/security/ProblemDetailAuthenticationEntryPoint.java` (401
  `NOT_AUTHENTICATED`) and `…/shared/security/ProblemDetailAccessDeniedHandler.java`
  (`CsrfException` gives 403 `CSRF_TOKEN_INVALID`). Both write `application/problem+json`
  with `type`, `title`, `status`, `detail`, `instance` and `code`, matching the
  `ApiExceptionHandler` format.
- [X] T026 Create `…/shared/security/SecurityConfig.java` with:
  - a `SecurityFilterChain` for `/api/**`:
    - `csrf.spa()`;
    - `permitAll` for `GET /api/v1/status`, `GET /api/v1/session`, `POST /api/v1/session`,
      `POST /api/v1/accounts`, `/v3/api-docs/**` and `/swagger-ui/**`;
    - everything else `authenticated()`;
    - the T025 handlers;
    - form login, HTTP basic and the default logout disabled;
  - a `DelegatingPasswordEncoder` with id `argon2` and
    `Argon2PasswordEncoder(16, 32, 1, 19456, 2)` (research R5);
  - an `AuthenticationManager` (a `DaoAuthenticationProvider` with
    `AccountUserDetailsService`);
  - a `SecurityContextRepository` bean (`HttpSessionSecurityContextRepository`);
  - a `SessionAuthenticationStrategy` bean (a composite of
    `ChangeSessionIdAuthenticationStrategy` and `CsrfAuthenticationStrategy`).

  Run it against T013 (with T027).
- [X] T027 Create `…/account/SessionSignIn.java`, a shared helper used by registration and
  login. It:
  1. builds the authenticated token for an `AccountPrincipal`;
  2. applies the `SessionAuthenticationStrategy`, giving a new session ID and CSRF token
     (FR-018);
  3. saves the `SecurityContext` through the repository;
  4. sets the session attribute `cooknote.authenticatedAt` from the injected `Clock`
     (data-model.md session attributes).

  Create `…/account/SessionController.java` with `GET /api/v1/session`, which returns
  `{authenticated, account?}`, loads the deferred CSRF token so the `XSRF-TOKEN` cookie is
  always issued, and sends `Cache-Control: no-store`. Create the DTO records in
  `…/account/dto/`, starting with `SessionResponse` and `AccountResponse`.
- [X] T028 [P] Create the test helper `test…/account/ApiClient.java`, a plain-HTTP client that:
  - stores cookies itself (it does not rely on `CookieManager`, because of the `Secure` flag);
  - fetches the CSRF token through `GET /api/v1/session` and sends `X-XSRF-TOKEN` on
    state-changing calls;
  - exposes the current `COOKNOTE_SESSION` value;
  - has helpers `register`, `login`, `logout` and `get`/`post`/`put`.

  Create `test…/MutableTestClock.java`, a `@TestConfiguration` that provides a `@Primary`
  `Clock` that can be moved forward. Add a static accessor to `test…/PostgresTestcontainer.java`
  that returns the shared container's JDBC URL, username and password, for tests that start
  an application context themselves (T046).
- [X] T029 [P] Extend `frontend/src/api/client.ts` with `postJson`, `putJson` and
  `deleteJson`. They read the `XSRF-TOKEN` cookie, send `X-XSRF-TOKEN` and `Content-Type`,
  and never throw (same result shape as `getJson`). Add an `errors?: FieldProblem[]` and
  `retryAfterSeconds?` to `ProblemDetail`. When a state-changing call gets 403
  `CSRF_TOKEN_INVALID`, the client:
  1. refreshes the token once with `GET /api/v1/session`;
  2. does **not** resend the request;
  3. returns the 403 result so the screen shows "Something went wrong. Please try again."
     (ui-screens.md error table; spec edge case).

  Create `frontend/src/api/client.test.ts` covering the header, the problem parsing,
  `unreachable`, and the CSRF refresh: exactly one refresh call and no resend.
- [X] T030 [P] Create the form components in `frontend/src/components/forms/`, per
  [contracts/ui-screens.md](contracts/ui-screens.md) Shared components:
  - `TextField.tsx`, with label, hint, error, `aria-describedby` and `aria-invalid`;
  - `PasswordField.tsx`, hidden by default, with a toggle button that has `aria-pressed` and
    the labels "Show password" / "Hide password", keeps the value, and is at least 44 px;
  - `FormErrorSummary.tsx`, which focuses itself and links to the fields;
  - `SubmitButton.tsx`, disabled with a busy label while a request is in progress;
  - `forms.css`, using the Warm Cookbook tokens.

  Add tests in `PasswordField.test.tsx`, `TextField.test.tsx` and `FormErrorSummary.test.tsx`.
- [X] T031 [P] Create the auth state in `frontend/src/auth/`:
  - `AuthProvider.tsx` and `useAuth.ts`: calls `GET /api/v1/session` on load and exposes
    `status`, `username`, `signedIn(username)` and `signedOut(reason?)`. A 401 while signed in
    leads to `/login?ended=1&returnTo=…`.
  - `RequireAuth.tsx` and `RequireAnonymous.tsx`.
  - `returnTo.ts`, which allows only the routes in ui-screens.md.

  Add tests: `RequireAuth.test.tsx` (anonymous redirect with `returnTo`; signed-in user
  leaves `/login`) and `returnTo.test.ts` (rejects `//evil.com`, `https://…` and unknown
  paths).
- [X] T032 Rewrite `frontend/src/App.tsx` and `frontend/src/main.tsx` to use `BrowserRouter`
  and `AuthProvider`, with the routes from ui-screens.md:
  - `StatusPage` at `/status`;
  - a `NotFoundPage` (`frontend/src/features/common/NotFoundPage.tsx`);
  - placeholder elements for the story screens;
  - a shared `usePageTitleAndFocus(title)` hook in `frontend/src/components/usePageTitle.ts`.

  Change `frontend/e2e/status.spec.ts` to `page.goto('/status')`.
- [X] T033 Create `frontend/src/features/account/AccountSettingsPage.tsx` as the shell used by
  US3–US5: an `<h1>` "Account settings", the current username, links to Change password and
  Delete account, and a back link to `/`. Wire it at `/account` behind `RequireAuth`.

**Checkpoint**: run `.\mvnw verify` (T006–T013 pass) and `npm test` / `npm run lint`.
User stories can now start.

---

## Phase 3: User Story 1 - Register an account (Priority: P1) 🎯 MVP

**Goal**: A visitor creates a `USER` account, sees the no-recovery notice, and lands signed in
on the landing page.

**Independent Test**: On an empty database, register through `/register` and see "Signed in as
{username}". Each invalid input is rejected with a field message (spec US1 scenarios 1–8).

### Tests for User Story 1 (write first; they must fail)

- [X] T034 [P] [US1] Create `test…/account/RegistrationIT.java` covering:
  - 201 with `AccountResponse`, where the stored row has role `USER` and a `{argon2}` hash
    (data-model.md `UserAccount.role`, `UserAccount.password_hash`);
  - an extra `"role":"ADMIN"` field is ignored;
  - after registration `GET /api/v1/account` returns 200, and the session ID differs from any
    pre-registration session (FR-018);
  - `Cook_Book` then `cook_book` gives 409 `USERNAME_UNAVAILABLE`;
  - a reserved `Admin` gives 409;
  - every rule violation gives 400 with the right field codes, including
    `PASSWORD_CONFIRMATION_MISMATCH`;
  - a registration while signed in gives 403 `ALREADY_AUTHENTICATED`;
  - two parallel registrations of `Same_Name` and `same_name` give exactly one 201 (SC-006).
- [X] T035 [P] [US1] Create `test…/account/AccountServiceRegisterTest.java` (Mockito): the
  policies are called, a unique-index violation is translated to
  `UsernameUnavailableException`, the role is always `USER`, and a `REGISTER` event is
  recorded with the user ID on success and without one on rejection.
- [X] T036 [P] [US1] Create `frontend/src/features/auth/RegistrationPage.test.tsx` covering:
  - the no-recovery notice is rendered above the fields (FR-002);
  - every password field has show/hide;
  - field errors from `VALIDATION_FAILED` appear on the right fields, with the summary
    focused;
  - `USERNAME_UNAVAILABLE` is shown on the username field;
  - success calls `signedIn` and navigates to `/`;
  - submit is disabled while busy;
  - after a network failure the inputs are kept and the passwords cleared.
- [X] T037 [P] [US1] Create `frontend/src/features/account/LandingPage.test.tsx`: shows
  "Signed in as {username}" and a link to Account settings.

### Implementation for User Story 1

- [X] T038 [US1] Create `…/account/AccountService.java` with `register(username, password,
  confirmation)`, a single transaction that:
  1. runs `UsernamePolicy` and `PasswordPolicy`, collecting every field error;
  2. checks reserved and existing names (409);
  3. hashes the password;
  4. saves with `saveAndFlush`, catching the `user_account_username_lower_uq` violation as
     `UsernameUnavailableException`;
  5. records the `REGISTER` event.

  Implements data-model.md `UserAccount.username`, `UserAccount.password_hash` and
  `UserAccount.role`. Run it against T035.
- [X] T039 [US1] Create `…/account/dto/RegistrationRequest.java` (password fields masked in
  `toString`). Create `…/account/RegistrationController.java` with `POST /api/v1/accounts`,
  which:
  - refuses an authenticated caller;
  - calls `AccountService.register`, then `SessionSignIn`;
  - returns 201 `AccountResponse` with `Cache-Control: no-store`.

  Add `GET /api/v1/account` in a new `…/account/AccountController.java`; the service reads
  the username by the principal's ID. Run it against T034.
- [X] T040 [P] [US1] Create `frontend/src/features/account/accountApi.ts`, with typed calls
  `register` and `getAccount` and a mapping from problem details to field errors and form
  messages (ui-screens.md error-code table).
- [X] T041 [US1] Create `frontend/src/features/auth/RegistrationPage.tsx` per ui-screens.md
  Registration (notice, fields, hints, link to Login) and
  `frontend/src/features/account/LandingPage.tsx` (greeting and Account settings link; logout
  is added in US2). Wire `/register` (`RequireAnonymous`) and `/` (`RequireAuth`) in
  `frontend/src/App.tsx`. Run them against T036 and T037.

**Checkpoint**: registration works end to end. `RegistrationIT` and the component tests pass.

---

## Phase 4: User Story 2 - Log in and log out (Priority: P1)

**Goal**: Log in (username matched ignoring case), log out, throttle brute force, and enforce
the idle and absolute timeouts.

**Independent Test**: With an existing account, log in, see the landing page, log out, and
confirm protected screens require login. Exceed 5 failures and confirm the 6th attempt is
refused (spec US2 scenarios 1–8).

### Tests for User Story 2 (write first; they must fail)

- [X] T042 [P] [US2] Create `test…/account/LoginThrottleTest.java` using `MutableTestClock`:
  - the 6th attempt for (`user`, `ip1`) is blocked and reports `retryAfterSeconds`;
  - `ip2` with the same user is still allowed;
  - 20 failures from `ip1` across usernames block a new username;
  - the block lifts after 15 minutes;
  - success clears the (username, client) record;
  - the username key ignores case;
  - old records are pruned.
- [X] T043 [P] [US2] Create `test…/shared/security/AbsoluteSessionTimeoutFilterTest.java`: a
  session with `authenticatedAt` older than the absolute timeout is invalidated and the
  context cleared, with a `SESSION_ABSOLUTE_TIMEOUT` event; a younger session and a session
  without the attribute are untouched.
- [X] T044 [P] [US2] Create `test…/account/LoginLogoutIT.java` covering:
  - login as `cook_book` for the stored `Cook_Book` returns `Cook_Book`;
  - the session ID changes at login;
  - a wrong password and an unknown username give the same 401 `INVALID_CREDENTIALS` body;
  - logout gives 204 and the old cookie then gets 401 on `GET /api/v1/account`;
  - a second logout gives 204;
  - logout without a CSRF token gives 403.
- [X] T045 [P] [US2] Create `test…/account/LoginThrottleIT.java`: 5 wrong passwords, then the
  correct one, gives 429 `LOGIN_THROTTLED` with `Retry-After` (SC-005). Throttle settings are
  set low per class through `@TestPropertySource` where useful.
- [X] T046 [P] [US2] Create `test…/account/SessionLifecycleIT.java` covering:
  - absolute timeout: advance `MutableTestClock` past 14 days, and the next request gets 401;
  - idle timeout: with `server.servlet.session.timeout=2s` in a nested test class, the session
    is refused after waiting more than 2 s;
  - restart survival (FR-021): start the app with `SpringApplicationBuilder` against the
    shared container (connection details from the `PostgresTestcontainer` accessor added in
    T028), with the `test` profile and a random port; log in, close the context, start a new one, and the same cookie still
    returns 200. A session logged out before the restart stays refused.
- [X] T047 [P] [US2] Create `frontend/src/features/auth/LoginPage.test.tsx`:
  - success navigates to `returnTo` or `/`;
  - `INVALID_CREDENTIALS` shows a form message and clears the password;
  - `LOGIN_THROTTLED` shows the wait in minutes;
  - the `?ended=1` notice and the deletion notice are shown.

  Extend `LandingPage.test.tsx`: logout calls `DELETE /api/v1/session` and navigates to
  `/login`.

### Implementation for User Story 2

- [X] T048 [US2] Create `…/account/LoginThrottle.java` (research R13; `Clock`-based; two
  `ConcurrentHashMap`s; prune on write). Run it against T042.
- [X] T049 [US2] Add `POST /api/v1/session` and `DELETE /api/v1/session` to
  `…/account/SessionController.java`, with `…/account/dto/LoginRequest.java` (password
  masked). Login:
  1. checks the throttle with `getRemoteAddr()`;
  2. calls `AuthenticationManager.authenticate`;
  3. on `BadCredentialsException` records the failure and throws
     `InvalidCredentialsException`;
  4. on success clears the record, calls `SessionSignIn` and returns `AccountResponse`.

  Logout uses `SecurityContextLogoutHandler` and returns 204. Record the `LOGIN` and `LOGOUT`
  events. Run it against T044 and T045.
- [X] T050 [US2] Create `…/shared/security/AbsoluteSessionTimeoutFilter.java` (a
  `OncePerRequestFilter` using `Clock` and `SessionProperties`) and register it in
  `…/shared/security/SecurityConfig.java` before authorization. Run it against T043 and T046.
- [X] T051 [P] [US2] Add `login` and `logout` to `frontend/src/features/account/accountApi.ts`.
- [X] T052 [US2] Create `frontend/src/features/auth/LoginPage.tsx` per ui-screens.md Login,
  wired at `/login` (`RequireAnonymous`). Add the "Log out" button to
  `frontend/src/features/account/LandingPage.tsx`. Run them against T047.

**Checkpoint**: US1 and US2 together form the MVP: register, log in, log out, throttling and
timeouts.

---

## Phase 5: User Story 3 - Change password (Priority: P2)

**Goal**: Change the password with the current one; other sessions end, and the current
device stays signed in with a new session.

**Independent Test**: Sign in on two clients, change the password on one, and confirm the
other is signed out, the old password fails and the new one works (spec US3 scenarios 1–5).

### Tests for User Story 3 (write first; they must fail)

- [X] T053 [P] [US3] Create `test…/account/PasswordChangeIT.java` with two `ApiClient`s for the
  same user, covering:
  - a successful change gives 204, client B then gets 401, and client A still gets 200 with a
    new session ID;
  - login with the old password gives 401 and with the new password gives 200;
  - a wrong current password gives 400 `CURRENT_PASSWORD_INCORRECT`, and both sessions are
    still valid;
  - a reused password gives 400 `PASSWORD_UNCHANGED`;
  - a weak password, or one equal to the username, gives 400;
  - the stored hash changes only on success (data-model.md `UserAccount.password_hash`).
- [X] T054 [P] [US3] Create `test…/account/AccountServicePasswordTest.java` (Mockito): the row
  is locked with `findByIdForUpdate`, the current password is verified before the policy runs,
  `AccountSessions.deleteAllExcept` is called with the current session ID, and the
  `PASSWORD_CHANGE` events are recorded.
- [X] T055 [P] [US3] Create `frontend/src/features/account/ChangePasswordPage.test.tsx`:
  three password fields with show/hide; `CURRENT_PASSWORD_INCORRECT` shown on the current
  field; success shows the confirmation "Password changed. Other devices have been signed
  out."; Cancel goes to `/account`.

### Implementation for User Story 3

- [X] T056 [US3] Add `changePassword(userId, currentSessionId, current, new, confirmation)` to
  `…/account/AccountService.java`. In one transaction it:
  1. locks the row with `findByIdForUpdate`;
  2. verifies the current password;
  3. applies `PasswordPolicy`, including the unchanged check;
  4. updates `UserAccount.password_hash` (data-model.md);
  5. calls `AccountSessions.deleteAllExcept`.

  Run it against T054.
- [X] T057 [US3] Add `PUT /api/v1/account/password` to `…/account/AccountController.java`,
  with `…/account/dto/PasswordChangeRequest.java` (masked). After the service commits, call
  `request.changeSessionId()` and regenerate the CSRF token. The `authenticatedAt` attribute
  is kept. Return 204. Run it against T053.
- [X] T058 [US3] Add `changePassword` to `frontend/src/features/account/accountApi.ts` and
  create `frontend/src/features/account/ChangePasswordPage.tsx` per ui-screens.md, wired at
  `/account/password` (`RequireAuth`). Run it against T055.

**Checkpoint**: US3 is independently verified by `PasswordChangeIT`.

---

## Phase 6: User Story 4 - Change username (Priority: P2)

**Goal**: Check availability and rename; the internal ID, the sessions and the ownership are
unchanged.

**Independent Test**: Rename, log out, log in with the new name, and confirm the old name
fails to log in and can be registered by someone else (spec US4 scenarios 1–6).

### Tests for User Story 4 (write first; they must fail)

- [X] T059 [P] [US4] Create `test…/account/UsernameChangeIT.java` covering:
  - the availability endpoint reports free, taken (in any case), reserved, invalid, and the
    caller's own name in another case as available;
  - a rename gives 200 with the new name, data-model.md `UserAccount.id` unchanged, and the
    current session still valid;
  - a case-only change of the caller's own name is accepted;
  - a name taken by another account in another case gives 409;
  - after a rename, login with the old name gives 401 and the old name can be registered;
  - two users renaming to `Same_Name` and `same_name` in parallel gives exactly one success
    (SC-006);
  - after one warm-up call, an availability check responds within 300 ms (plan Performance
    Goals).
- [X] T060 [P] [US4] Create `frontend/src/features/account/AccountSettingsPage.test.tsx`:
  - "Check availability" announces the result in the polite live region;
  - save success shows "Username changed to {name}" and updates `useAuth().username`;
  - `USERNAME_UNAVAILABLE` and `ACCOUNT_CHANGED_CONCURRENTLY` messages are shown;
  - links to Change password and Delete account are present.

### Implementation for User Story 4

- [X] T061 [US4] Add `checkAvailability(userId, candidate)` and `rename(userId, newUsername)`
  to `…/account/AccountService.java`:
  - run the policy first;
  - availability ignores the caller's own row;
  - rename uses `saveAndFlush`, translating a unique violation to
    `UsernameUnavailableException` and an optimistic-lock failure to
    `AccountChangedConcurrentlyException`;
  - record the `USERNAME_CHANGE` events.

  Covers data-model.md `UserAccount.username` and `UserAccount.version`.
- [X] T062 [US4] Add `GET /api/v1/account/username-availability` and
  `PUT /api/v1/account/username` to `…/account/AccountController.java`, with DTOs
  `UsernameChangeRequest` and `UsernameAvailabilityResponse` in `…/account/dto/`. Run them
  against T059.
- [X] T063 [US4] Add `checkUsername` and `changeUsername` to
  `frontend/src/features/account/accountApi.ts`, and add the username section to
  `frontend/src/features/account/AccountSettingsPage.tsx` per ui-screens.md. Run it against
  T060.

**Checkpoint**: US4 is independently verified by `UsernameChangeIT`.

---

## Phase 7: User Story 5 - Delete account permanently (Priority: P2)

**Goal**: After a warning and password re-entry, remove the account and all its sessions in
one transaction.

**Independent Test**: Sign in on two clients, delete from one, and confirm both are signed
out, the credentials fail and the username is free (spec US5 scenarios 1–5).

### Tests for User Story 5 (write first; they must fail)

- [X] T064 [P] [US5] Create `test…/account/AccountDeletionIT.java` covering:
  - with two clients, a deletion gives 204, both clients then get 401, the `user_account` row
    is gone, the user has no `spring_session` rows, login gives 401 `INVALID_CREDENTIALS`, and
    the username can be registered again;
  - a wrong password gives 400 `CURRENT_PASSWORD_INCORRECT` and nothing changes;
  - **atomicity** (SC-009): with `@MockitoSpyBean AccountSessions` whose `deleteAll` first
    calls the real method (`doAnswer`: `callRealMethod()`) and then throws a
    `RuntimeException`, the response is 500 and the account and all of its sessions still
    exist. This proves the session delete is rolled back with the transaction. Spying on
    `AccountSessions` avoids spying on a Spring Data repository proxy.
- [X] T065 [P] [US5] Create `frontend/src/features/account/DeleteAccountPage.test.tsx`:
  - the warning text is rendered before the password field (FR-016);
  - the destructive button has a text label, not colour alone;
  - a wrong password shows a message;
  - success calls `signedOut('deleted')` and navigates to `/login` with the deletion notice;
  - Cancel goes to `/account`.

### Implementation for User Story 5

- [X] T066 [US5] Add `delete(userId, password)` to `…/account/AccountService.java`. In one
  transaction it:
  1. locks the row with `findByIdForUpdate`;
  2. verifies the password;
  3. calls `AccountSessions.deleteAll(userId)`;
  4. deletes the `UserAccount` row (data-model.md `UserAccount.id`);
  5. records the `ACCOUNT_DELETE` events.

  Add a code comment noting that later features' `ON DELETE CASCADE` foreign keys extend this
  transaction (ADR-0011).
- [X] T067 [US5] Add `POST /api/v1/account/deletion` to `…/account/AccountController.java`,
  with `…/account/dto/AccountDeletionRequest.java` (masked). After commit, invalidate the HTTP
  session, clear the `SecurityContext`, and expire the `COOKNOTE_SESSION` cookie. Return 204.
  Run it against T064.
- [X] T068 [US5] Add `deleteAccount` to `frontend/src/features/account/accountApi.ts` and
  create `frontend/src/features/account/DeleteAccountPage.tsx` per ui-screens.md, wired at
  `/account/delete` (`RequireAuth`). Run it against T065.

**Checkpoint**: all five stories work independently.

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Cross-story guarantees (CSRF, logging, accessibility), end-to-end journeys,
documentation, and the full validation run.

- [X] T069 [P] Create `test…/shared/security/CsrfIT.java`: for every state-changing endpoint
  in the API contract, a missing token and a wrong token each give 403
  `CSRF_TOKEN_INVALID`, and the database and session state are unchanged (SC-010).
- [X] T070 [P] Create `test…/shared/security/SensitiveLoggingIT.java`
  (`OutputCaptureExtension`). Run register, failed and successful login, rename, password
  change and deletion with known unique values, then assert that the captured output contains
  none of the passwords, session cookie values, CSRF token values, or the username typed in a
  failed login, and that it does contain `cooknote.security` event lines (SC-007, FR-027).
- [X] T071 [P] Update `test…/shared/web/ApiDocsIT.java` to assert that the OpenAPI document
  lists all nine endpoints from the API contract. Add `@Operation` summaries in the three
  controllers if needed.
- [X] T072 [P] Extend `…/shared/config/StartupDiagnostics.java` to log
  `Session timeouts: idle {idle}, absolute {absolute}`, and update
  `test…/shared/config/StartupDiagnosticsTest.java` to match.
- [X] T073 [P] Create `frontend/e2e/account-journey.spec.ts`, using unique usernames per run.
  The journey: register → landing → logout → login → rename → change password (a second
  browser context is sent to `/login?ended=1`) → delete → register the same username again.
  It also asserts:
  - after logout, the browser's Back action shows `/login` and no protected content (spec US2
    scenario 3);
  - after login, `localStorage` and `sessionStorage` are empty (FR-016);
  - opening `/register` through to the landing page takes under 60 s, and login under 15 s
    (SC-001, SC-002).
- [X] T074 [P] Create `frontend/e2e/keyboard.spec.ts`: register, open Account settings, change
  the password and log out using only the keyboard, asserting visible focus on each step
  (SC-008).
- [X] T075 [P] Create `frontend/e2e/accessibility.spec.ts`: run `AxeBuilder` with the tags
  `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`, `wcag22aa` on `/login`, `/register`, `/`,
  `/account`, `/account/password` and `/account/delete`, including a state with errors
  shown. Expect zero violations (SC-008).
  - Run every scan at two viewports, mobile 390×844 and desktop 1280×800. At each, assert
    there is no horizontal scrolling and the primary action is visible (FR-031).
  - On each screen, assert that every button and link used as a control has a bounding box of
    at least 44×44 CSS px (FR-032). Axe only checks the WCAG 24 px minimum.
- [X] T076 [P] Update `README.md` with the sign-in flow, the new settings, the
  `COOKNOTE_SESSION_COOKIE_SECURE` note for Safari, and the status page at `/status`. Update
  the CLAUDE.md "Current state" section with the accounts feature, `/api/v1/session`,
  `/api/v1/account*` and Spring Session JDBC.
- [X] T077 Run `.\mvnw spotless:apply` then `.\mvnw verify` in `backend/`, and `npm run format`,
  `npm run lint`, `npm test` and `npm run build` in `frontend/`. Fix any failures and report
  the results verbatim.
- [X] T078 Run [quickstart.md](quickstart.md) sections 2–4 against the running app, including
  `npm run test:e2e`, and record the outcome.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: no dependencies. T005 depends on T001 only for the property names.
- **Foundational (Phase 2)**: depends on Setup. It blocks all stories.
  - Within it:
    - T014 and T015 come before T006, T011 and T013 can pass;
    - T016 and T017 come before T020;
    - T024 and T025 come before T026, which comes before T027;
    - T029 and T031 come before T032, which comes before T033.
- **US1 (Phase 3)** and **US2 (Phase 4)**: depend on the foundation only. They can run in
  parallel, but both edit `LandingPage.tsx` and `accountApi.ts`, so coordinate those or run
  them sequentially.
- **US3, US4 and US5 (Phases 5–7)**: depend on the foundation. Their tests create accounts and
  sessions through `ApiClient`, which needs the US1 registration and US2 login endpoints. Do
  US1 and US2 first. After that, US3, US4 and US5 are independent of each other, though all
  three edit `AccountService.java`, `AccountController.java` and `accountApi.ts`.
- **Polish (Phase 8)**: after all stories.

### Within Each User Story

Tests (must fail) → service → controller and DTOs → frontend API → screen → story checkpoint.

### Parallel Opportunities

- Setup: T002, T003 and T004 in parallel with T001.
- Foundation tests: T006–T013 all [P].
- Foundation implementation: T016–T023, T025 and T028–T031 [P].
- Each story's test tasks are [P] with each other.
- Polish: T069–T076 [P].

---

## Parallel Example: User Story 1

```text
Task: "T034 RegistrationIT in backend/src/test/java/com/nikhilamin/cooknote/account/RegistrationIT.java"
Task: "T035 AccountServiceRegisterTest in backend/src/test/java/com/nikhilamin/cooknote/account/AccountServiceRegisterTest.java"
Task: "T036 RegistrationPage.test.tsx in frontend/src/features/auth/"
Task: "T037 LandingPage.test.tsx in frontend/src/features/account/"
```

## Parallel Example: User Story 2

```text
Task: "T042 LoginThrottleTest"   Task: "T043 AbsoluteSessionTimeoutFilterTest"
Task: "T044 LoginLogoutIT"       Task: "T045 LoginThrottleIT"
Task: "T046 SessionLifecycleIT"  Task: "T047 LoginPage.test.tsx"
```

---

## Implementation Strategy

### MVP First (US1 + US2)

1. Phase 1 Setup, then Phase 2 Foundation. Checkpoint: `mvnw verify` and `npm test` green.
2. Phase 3 (US1 Register). Validate independently.
3. Phase 4 (US2 Log in and log out). **STOP and validate**: register, log in, log out,
   throttle and timeouts. That is the MVP.

### Incremental Delivery

4. US3 Change password → US4 Change username → US5 Delete account, with each story's IT and
   component tests green before the next.
5. Phase 8: CSRF, logging and docs tests, end-to-end and axe, docs, and the full validation
   run.

---

## Notes

- Traceability: each story's tests cite the spec scenarios and SC IDs. Constrained fields cite
  data-model.md `UserAccount.*`.
- No task creates tables or columns for recipes, photos, submissions, bookmarks or admin
  (Constitution II).
- Never log or return passwords, hashes, session IDs or CSRF tokens. T070 enforces this.
- Commit only when the owner asks (CLAUDE.md).
