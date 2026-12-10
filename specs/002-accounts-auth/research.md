# Research: Accounts and Authentication

**Feature**: `002-accounts-auth` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

Each section records a decision, why it was made, and what else was considered. Versions were
checked against Maven Central and the npm registry on 2026-12-10.

## R1. Authentication framework

- **Decision**: Spring Security **7.2.0** via `spring-boot-starter-security` (managed by Spring
  Boot 4.2.0). Test support via `spring-boot-starter-security-test`.
- **Rationale**: Mandated by the constitution baseline and ADR-0006. It provides session
  fixation protection, CSRF, password encoders, the authentication manager and authorization.
  It was deliberately deferred to this feature by 001 research R12.
- **Alternatives considered**: Hand-written filters: more security-critical code to own,
  with no benefit.

## R2. Session store

- **Decision**: **Spring Session JDBC 4.2.0** (`spring-boot-starter-session-jdbc`) on the
  existing PostgreSQL database. The session tables are created by a Flyway migration copied from
  Spring Session's `schema-postgresql.sql` (`spring.session.jdbc.initialize-schema=never`).
  The session's principal name is the account's **internal ID** (UUID string), never the
  username.
- **Rationale**:
  - FR-021: sessions survive an application restart.
  - FR-020 and FR-023: all of one user's sessions can be found and removed by principal
    name, which the in-memory servlet session store cannot do.
  - ADR-0011: on account deletion, sessions are removed **in the same database transaction**
    as the account. This works only when sessions live in the same database.
  - Using the internal ID as the principal name keeps the session index valid after a
    username change (BR-01).
  - The schema comes from Flyway because Constitution VI allows schema changes only through
    versioned migrations.
- **Alternatives considered**:
  - In-memory container sessions: lost on restart (fails FR-021), and there is no way to list
    a user's sessions.
  - Redis: a new infrastructure component with no other use (Principle II).
- **ADR impact**: ADR-0006 said Spring Session JDBC would be "evaluated during the
  authentication feature plan". This plan adopts it. A dated note recording the outcome is
  proposed for ADR-0006 (see plan, Owner decisions).

## R3. Removing sessions atomically with account changes

- **Decision**: A small `AccountSessions` component deletes rows from `spring_session` with
  plain SQL inside the caller's transaction:
  - **Account deletion**: delete every session of the user.
  - **Password change**: delete every session except the current one.

  The current session is then given a new ID (`HttpServletRequest.changeSessionId()`) on
  password change, or invalidated on deletion, after the transaction commits.
- **Rationale**: `FindByIndexNameSessionRepository.deleteById` runs in Spring Session's own
  transaction, so it cannot be atomic with the account delete that BR-06 and ADR-0011 require.
  The `spring_session` table is created by our own migration (R2), so depending on its two
  columns (`principal_name`, `session_id`) is a controlled coupling, and integration tests
  cover it.
- **Alternatives considered**:
  - A foreign key from `spring_session.principal_name` to `user_account`: it is a text column
    shared with anonymous sessions, and it would mean changing a library-owned table.
  - Deleting through the repository API after commit: if that step failed, a deleted
    account's sessions would still be usable.

## R4. Absolute session timeout

- **Decision**:
  - **Idle timeout**: 24 h, from `server.servlet.session.timeout`. Spring Session applies it
    as the maximum inactive interval, and its cleanup job deletes expired rows.
  - **Absolute timeout**: 14 days, enforced by `AbsoluteSessionTimeoutFilter`. It runs right
    after the session filter and invalidates any session whose `cooknote.authenticatedAt`
    attribute is older than 14 days. That attribute is set at login and registration and kept
    when a password change gives the session a new ID.
  - Both values are environment settings.
- **Rationale**: Neither Spring Security nor Spring Session has an absolute timeout. The
  timeout is measured from sign-in, as the spec requires, not from when an anonymous session
  was created.
- **Alternatives considered**: Using the session creation time: wrong if a session existed
  before login.

## R5. Password hashing

- **Decision**: **Argon2id** via Spring Security's `Argon2PasswordEncoder`, set to the OWASP
  minimum: memory 19 MiB, 2 iterations, parallelism 1, 16-byte salt, 32-byte hash.
  - It is wrapped in a `DelegatingPasswordEncoder` with id `argon2`, so stored hashes carry an
    `{argon2}` prefix and can be upgraded later.
  - It needs BouncyCastle `bcprov-jdk18on` **1.87**.
- **Rationale**:
  - NFR-SEC-01 asks for a modern adaptive hash. Argon2id is OWASP's first recommendation.
  - BCrypt, Spring's default, refuses passwords longer than 72 bytes. The spec allows
    128 characters (FR-010), which can be up to 512 bytes in UTF-8.
  - Argon2 has no such limit.
- **Alternatives considered**:
  - BCrypt with a lower maximum length: would change an approved spec value.
  - BCrypt with pre-hashing: non-standard and easy to get wrong.
  - PBKDF2: no extra dependency, but weaker against GPU attacks and not named by NFR-SEC-01.
- **Dependency justification**: `bcprov-jdk18on` is the only new backend library not managed
  by Spring Boot. It is required by `Argon2PasswordEncoder` and nothing else.

## R6. Common-weak-password list (OD-05)

- **Decision**: SecLists `Passwords/Common-Credentials/10k-most-common.txt` (10,001 entries),
  MIT License, © Daniel Miessler.
  - Stored **verbatim** as `backend/src/main/resources/account/weak-passwords.txt`, with the
    license in `weak-passwords.LICENSE.txt`. Each file records its source URL and the date it
    was retrieved.
  - Loaded once at startup into an immutable lowercase set.
  - A password is rejected when its lowercase form is in the set.
- **Rationale**: Openly licensed for redistribution, offline, and the size the owner chose.
  Only about 2,100 of its entries are 8 characters or longer; shorter entries are already
  rejected by the length rule.
- **Alternatives considered**:
  - The online HaveIBeenPwned check (Spring Security `CompromisedPasswordChecker`): rejected
    by the owner (OD-05, local-first).
  - Larger lists: outside the owner's decision. They can be swapped in later as a resource
    file change.

## R7. Usernames: storage, uniqueness, reserved names

- **Decision**:
  - The username is stored as typed: `varchar(30)` with a check for the pattern
    `^[A-Za-z0-9_]{3,30}$`.
  - Uniqueness comes from a **unique index on `lower(username)`**. A violation of that index
    becomes `USERNAME_UNAVAILABLE` (409).
  - Reserved names are a constant set in `UsernamePolicy`, compared in lowercase, containing:
    `admin`, `administrator`, `api`, `support`, `root`, `cooknote`, `system`, `null`,
    `undefined`, `me`, `account`, `login`, `logout`, `register`, `settings`.
- **Rationale**:
  - The unique index is the only race-proof guarantee (SC-006). The availability check is
    advisory.
  - The pattern is ASCII-only, which rules out look-alike characters.
  - The extra reserved names prevent confusion with system words and routes. FR-AUTH-05 says
    "at least".
- **Alternatives considered**:
  - The `citext` extension: an extra database extension for one column.
  - A separate lowercase column: duplicates data.

## R8. Internal user identifier

- **Decision**: A `uuid` primary key, generated by the application (`UUID.randomUUID()`) when
  the account is created. It is never exposed in API responses in this feature.
- **Rationale**: It is immutable, never reused, and not derived from the username (FR-024,
  BR-01). UUIDs do not reveal how many accounts exist.
- **Alternatives considered**: `bigint` identity: works, but sequential IDs reveal the
  account count if exposed later.

## R9. Persistence technology

- **Decision**: Spring Data JPA (`spring-boot-starter-data-jpa`, Hibernate 7.4).
  - `spring.jpa.hibernate.ddl-auto=validate`.
  - `spring.jpa.open-in-view=false`.
  - The `UserAccount` entity has an optimistic-lock `version` column.
- **Rationale**:
  - JPA is the constitution's persistence baseline. 001 research R12 deferred it to the first
    entity, which this feature adds.
  - `validate` catches mismatches between the entities and the migrations.
  - The version column handles concurrent account updates explicitly (Constitution VI).
- **Alternatives considered**: Plain JDBC only: possible for one table, but it departs from
  the baseline that later features rely on.

## R10. Login, logout and registration endpoints

- **Decision**: JSON endpoints, not form login:
  - `POST /api/v1/session` logs in.
  - `DELETE /api/v1/session` logs out.
  - `POST /api/v1/accounts` registers and signs the new user in.

  The controllers call the `AuthenticationManager` (a `DaoAuthenticationProvider` with
  `AccountUserDetailsService`). The session authentication strategy combines
  `ChangeSessionIdAuthenticationStrategy` and `CsrfAuthenticationStrategy`, giving a new session
  ID and a new CSRF token at sign-in (FR-018). The `SecurityContext` is saved through
  `HttpSessionSecurityContextRepository`.
- **Rationale**:
  - Form login and its redirects do not fit a JSON SPA or the ADR-0014 error format.
  - `DaoAuthenticationProvider` hashes a dummy password for unknown usernames, so response
    time does not reveal whether a username exists (FR-015).
- **Alternatives considered**: `formLogin()` with custom handlers: more configuration to make
  it behave like an API, and registration still needs a custom endpoint.

## R11. CSRF for the SPA

- **Decision**: `http.csrf(csrf -> csrf.spa())`.
  - A cookie-based token (`XSRF-TOKEN`, readable by scripts) is echoed in the `X-XSRF-TOKEN`
    header by the frontend API client on every POST, PUT, PATCH or DELETE.
  - `GET /api/v1/session` always causes the token cookie to be issued, so the SPA has one
    before its first state-changing request.
  - A missing or invalid token returns 403 `CSRF_TOKEN_INVALID`.
- **Rationale**: Matches ADR-0006 (a token the SPA reads and echoes in a header). This is
  Spring Security's built-in SPA mode, so no custom code is needed.
- **Alternatives considered**: The synchronizer token in the session with a token endpoint:
  it needs an extra request, with no security gain for a same-origin SPA.

## R12. Session cookie attributes

- **Decision**:
  - Spring Session's default cookie name is changed to `COOKNOTE_SESSION`.
  - `HttpOnly`.
  - `SameSite=Strict`.
  - `Secure` is controlled by `COOKNOTE_SESSION_COOKIE_SECURE`, default `true`. The test
    profile sets `false`, because integration tests use plain HTTP clients.
- **Rationale**:
  - FR-016 requires that the cookie is not sent with cross-site requests. `Strict` is the
    literal fit, and it costs nothing for a same-origin SPA: only the HTML document request
    from a cross-site link goes without the cookie, and the HTML document needs none.
  - Chrome, Edge and Firefox accept `Secure` cookies on `http://localhost`, so local
    development keeps the secure default. A developer using Safari can set
    `COOKNOTE_SESSION_COOKIE_SECURE=false` locally, as documented in `.env.example`.
- **Alternatives considered**: `SameSite=Lax`: would still send the cookie on cross-site
  top-level navigation.

## R13. Login throttling (FR-014)

- **Decision**: An in-memory `LoginThrottle` with no new dependency. It uses an injected
  `Clock` and two maps of failure records:
  - Key **(lowercase username, client address)**: block after 5 failures within 15 minutes.
  - Key **client address**: block after 20 failures within 15 minutes.

  Behaviour:
  - Every attempt checks both keys **before** authentication. A blocked attempt returns 429
    `LOGIN_THROTTLED` with a `Retry-After` header and a `retryAfterSeconds` member, and does
    not check the password.
  - Failures are recorded for unknown usernames too.
  - A success clears the record for its (username, client) key.
  - Records older than their window are pruned whenever a failure is recorded, which bounds
    memory use.
  - The client address is `request.getRemoteAddr()`. `X-Forwarded-For` is not trusted,
    because no proxy is in scope (ADR-0010) and the header can be forged.
  - All four values are configurable.
- **Rationale**: The MVP runs as a single process. An in-memory throttle is the simplest thing
  that meets FR-014 and SC-005. Losing counters on restart is acceptable.
- **Alternatives considered**:
  - Bucket4j or Resilience4j: an extra library for two counters.
  - Database-backed counters: write load on every failed login, with no MVP benefit.
  - Locking the account: lets anyone lock any user out (spec edge case).
- **Known limitation**: Behind the Vite dev proxy every request comes from `127.0.0.1`, so
  in local development the per-client limit is shared by everyone. That is fine for a
  single-developer setup. A deployment ADR must revisit how the client address is determined.

## R14. Validation and error responses

- **Decision**:
  - Request DTOs (records) use Bean Validation only for shape: field present and string
    lengths within bounds.
  - Business rules (username pattern, reserved names, password rules) live in `UsernamePolicy`
    and `PasswordPolicy`, which return field errors.
  - All field problems are reported together as 400 `VALIDATION_FAILED` with an `errors`
    array of `{ field, code, message }` (the extension ADR-0014 anticipated).
  - Spring Security failures inside the filter chain are written in the same RFC 9457 format
    by `ProblemDetailAuthenticationEntryPoint` (401) and `ProblemDetailAccessDeniedHandler`
    (403).
- **Rationale**:
  - One error shape everywhere (ADR-0014).
  - The policies are plain classes, so they can be unit-tested and are shared by registration,
    username change and password change.
- **Contract**: [contracts/accounts-api.md](contracts/accounts-api.md).

## R15. Logging sensitive data (FR-027, SC-007)

- **Decision**:
  - A dedicated logger, `cooknote.security`, writes one INFO line per security event with
    `event`, `userId` (when known) and `outcome`.
  - Failed logins log neither the typed username nor the client address.
  - Request DTOs that hold passwords override `toString()` to mask them.
  - Spring Security, Spring Session and Hibernate SQL and bind logging stay at their default
    levels (no DEBUG or TRACE).
  - An integration test captures all log output while running the account flows with known
    test values, and asserts that no password, session ID or CSRF token appears.
- **Rationale**: Makes NFR-SEC-08 testable, not just a promise.

## R16. Frontend routing

- **Decision**: **react-router 8.5** (the `react-router` package, declarative `BrowserRouter`
  mode). Its peer dependency is `react >= 19.2.7`, which matches React 19.3. Routes:

  | Path | Screen | Access |
  |---|---|---|
  | `/` | Landing | signed-in |
  | `/login` | Login | anonymous only |
  | `/register` | Registration | anonymous only |
  | `/account` | Account settings | signed-in |
  | `/account/password` | Change password | signed-in |
  | `/account/delete` | Delete account | signed-in |
  | `/status` | System status (moved from `/`) | anyone |

- **Rationale**:
  - Six screens with redirects and return-to-after-login (FR-030) need a router. 001
    research R4 deferred it to this feature.
  - The status page moves to `/status` so the landing page can take `/`.
  - The return-to path is accepted only if it is a known internal route, which prevents open
    redirects.
- **Alternatives considered**:
  - A hand-written router: reinvents history handling and focus management badly.
  - TanStack Query: still deferred. Auth state is one small context, not a cache.

## R17. Accessibility testing (SC-008)

- **Decision**:
  - `@axe-core/playwright` **4.14** runs axe with the WCAG 2.0, 2.1 and 2.2 A/AA tags on all
    six screens in the end-to-end suite.
  - A keyboard-only end-to-end test completes registration, the account changes and logout.
  - Component tests check accessible names, `aria-describedby` error links and the show/hide
    toggle state.
- **Rationale**: SC-008 needs an automated WCAG check. Running it in the browser checks real
  colour contrast, which jsdom cannot do.
- **Alternatives considered**: `vitest-axe` in jsdom: cannot measure contrast. It would add a
  second axe integration for little gain.

## R18. Frontend auth state and API client

- **Decision**:
  - `AuthProvider` (React context) calls `GET /api/v1/session` on load. It exposes
    `status: 'loading' | 'signed-in' | 'signed-out'` and the current username.
  - `RequireAuth` and `RequireAnonymous` route wrappers handle the redirects.
  - `api/client.ts` gains `postJson`, `putJson` and `deleteJson`. They send the CSRF header
    read from the `XSRF-TOKEN` cookie and never throw, matching the existing `getJson`.
  - Any 401 while signed in switches to signed-out and sends the user to `/login` with a
    "Your session has ended" notice (spec edge case).
  - A 403 `CSRF_TOKEN_INVALID` refreshes the token once and shows "please try again". It
    does not retry automatically, so nothing is ever submitted twice.
- **Rationale**: Minimal shared state with no new library. The error-handling rules sit in
  one place.

## R19. Things deliberately not built

- Rate limiting on registration, password change or account deletion: not required by the
  spec (FR-014 covers login). The owner decided on 2026-12-10 not to build it.
- The `ADMIN` role, admin bootstrap and admin login (ADR-0012, OD-10): admin feature.
- Removing recipes, photos, submissions and bookmarks on deletion: added by the features
  that create those tables.
- Public profile pages (FR-PRF-*) and app navigation (FR-NAV-01/02): later features.
