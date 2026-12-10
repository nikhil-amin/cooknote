# Implementation Plan: Accounts and Authentication

**Branch**: `002-accounts-auth` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/002-accounts-auth/spec.md`

## Summary

Add username and password accounts to CookNote.

**Backend.** A new `account` capability with:
- registration, login and logout;
- username change with an availability check;
- password change;
- permanent account deletion.

How it is built:
- Spring Security handles authentication, through JSON endpoints under `/api/v1`.
- Sessions are server-side, stored in PostgreSQL through Spring Session JDBC, so they survive
  restarts and can be removed per user.
- CSRF uses Spring Security's SPA cookie-to-header mode.
- Passwords are hashed with Argon2id.
- An in-memory throttle protects login.
- Sessions are removed in the same database transaction as a password change or account
  deletion (ADR-0011).
- A filter enforces the 14-day absolute session timeout. Spring Session enforces the 24-hour
  idle timeout.

**Frontend.** React Router and six Warm Cookbook screens, with shared accessible form
components. The API client is extended for CSRF.

**Tests.** Unit, Testcontainers integration, component, end-to-end and axe accessibility
tests cover every success criterion.

Decisions are justified in [research.md](research.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged from 001.

**Primary Dependencies** (new in this feature; see research for justification):
- Backend:
  - `spring-boot-starter-security`: Spring Security 7.2.0 (R1).
  - `spring-boot-starter-session-jdbc`: Spring Session 4.2.0 (R2).
  - `spring-boot-starter-data-jpa`: Hibernate 7.4 (R9).
  - `org.bouncycastle:bcprov-jdk18on` 1.87, for Argon2 (R5).
  - Test only: `spring-boot-starter-security-test`.
- Frontend:
  - `react-router` 8.5 (R16).
  - Dev only: `@axe-core/playwright` 4.14 (R17).

**Storage**: PostgreSQL 18. New Flyway migrations `V2__user_account.sql` and
`V3__spring_session.sql` ([data-model.md](data-model.md)). Bundled resource
`weak-passwords.txt` (SecLists, MIT) (R6).

**Testing**:
- JUnit, Mockito, AssertJ, Spring Boot Test and Spring Security Test, with Testcontainers
  PostgreSQL for integration tests.
- Vitest with Testing Library for components.
- Playwright with axe for end-to-end tests.
- See [quickstart.md](quickstart.md) for the mapping to success criteria.

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and
mobile browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**:
- Login and registration respond in under 1 s locally. Argon2id at 19 MiB / 2 iterations
  takes about 50 ms.
- The username availability check responds in under 300 ms, using the `lower(username)`
  unique index.
- Supports SC-001 (registration under 1 minute) and SC-002 (login under 15 s) with large
  margin.

**Constraints**:
- No email and no recovery mechanism.
- No tables for later features.
- Nothing sensitive in logs.
- Same-origin SPA through the Vite proxy.
- No external services: the weak-password list is offline.

**Scale/Scope**: Local MVP, tens of accounts. About 25 backend classes, about 20 frontend
modules, 6 screens, 9 endpoints.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; single Maven module; capability packages; thin controllers; DTOs only | ✅ | ✅ New `account` capability package; `shared/security` for cross-cutting configuration; request and response records; the `UserAccount` entity is never serialized |
| II. Simplicity and scope | Traces to requirements; no exclusions; every dependency justified; no speculative code | ✅ | ✅ Each new dependency justified (R1, R2, R5, R9, R16, R17). Throttle is in memory with no library (R13). No recovery, no email. No tables or columns for recipes, bookmarks or admin. The `role` column allows only `USER` |
| III. Testing | Unit tests for rules and authorization; Testcontainers integration tests for persistence, transactions and API; component and end-to-end tests | ✅ | ✅ Every SC-001 to SC-010 mapped to tests in [quickstart.md](quickstart.md). The rollback test proves deletion atomicity. Real PostgreSQL only |
| IV. Security and privacy | Server-side sessions; HttpOnly, Secure, SameSite cookie; CSRF; invalidation on logout, password change and deletion; server-side authorization; no secrets or sensitive data in logs | ✅ | ✅ R2–R4, R10–R12, R15. Log-capture test (SC-007). No tokens in browser storage. Problem-detail entry point for 401 and 403 |
| V. Trustworthy AI | Not applicable | N/A | N/A |
| VI. Data integrity | Immutable internal IDs; Flyway only; atomic deletion with FKs; explicit concurrency | ✅ | ✅ UUID ID used as the session principal name. V2 and V3 migrations. Same-transaction session deletion (R3). Unique index on `lower(username)`, `FOR UPDATE`, `version` column |
| VII. Local-first | No cloud; pinned toolchain; non-interactive commands; config from env with example | ✅ | ✅ New settings documented in [contracts/configuration.md](contracts/configuration.md) and `.env.example`. No external password service |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ OD-04 and OD-05 resolved by the owner. Adopting Spring Session JDBC is recorded in an ADR-0006 note, approved by the owner |

**Result**: PASS. There are no violations, so Complexity Tracking is empty.

## Owner decisions at plan review (2026-12-10)

1. **ADR-0006 note: approved and added.** It records that Spring Session JDBC was evaluated
   and adopted. Argon2id and BouncyCastle need no new ADR, because NFR-SEC-01 already names
   Argon2.
2. **Re-authentication throttling: not built** (owner decision). Wrong current-password
   attempts on password change and account deletion are not throttled. FR-014 covers login
   only.
3. **Weak-list coverage: noted.** About 2,100 of the 10,001 list entries are 8 or more
   characters long; shorter entries are already rejected by the length rule. Swapping in a
   larger list later only means replacing a resource file.

## Project Structure

### Documentation (this feature)

```text
specs/002-accounts-auth/
├── spec.md
├── plan.md              # This file
├── research.md          # Phase 0: decisions R1–R19
├── data-model.md        # Phase 1: user_account, session tables, non-persistent models
├── quickstart.md        # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── accounts-api.md  # 9 endpoints, error codes, security events
│   ├── configuration.md # 7 new settings
│   └── ui-screens.md    # Routes, screens, components, error → UI behaviour
├── checklists/
│   └── requirements.md
└── tasks.md             # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
.env.example                                   # + session and throttle settings (commented)

backend/
├── pom.xml                                    # + security, session-jdbc, data-jpa, bcprov, security-test
└── src/
    ├── main/
    │   ├── java/com/nikhilamin/cooknote/
    │   │   ├── account/                                   # Capability: accounts and sessions
    │   │   │   ├── AccountController.java                 # /account, /account/username(-availability), /account/password, /account/deletion
    │   │   │   ├── RegistrationController.java            # POST /accounts
    │   │   │   ├── SessionController.java                 # GET/POST/DELETE /session
    │   │   │   ├── AccountService.java                    # register, rename, change password, delete (transactions)
    │   │   │   ├── UserAccount.java                       # JPA entity (id, username, passwordHash, role, createdAt, version)
    │   │   │   ├── UserAccountRepository.java             # findByUsernameIgnoreCase, findForUpdate
    │   │   │   ├── AccountSessions.java                   # SQL: delete user's sessions (all / all but current)
    │   │   │   ├── SessionSignIn.java                     # shared sign-in: new session ID, CSRF token, context, authenticatedAt
    │   │   │   ├── AccountPrincipal.java                  # Serializable (id, role); name = id
    │   │   │   ├── AccountUserDetailsService.java
    │   │   │   ├── UsernamePolicy.java                    # pattern + reserved names
    │   │   │   ├── PasswordPolicy.java                    # length, weak list, = username, unchanged
    │   │   │   ├── WeakPasswordList.java                  # loads resource once
    │   │   │   ├── LoginThrottle.java                     # in-memory, Clock-based
    │   │   │   ├── LoginThrottleProperties.java           # @ConfigurationProperties
    │   │   │   ├── SecurityEventLog.java                  # cooknote.security logger
    │   │   │   ├── AccountErrors.java                     # exceptions → codes (handled by ApiExceptionHandler)
    │   │   │   └── dto/                                   # request/response records (passwords masked in toString)
    │   │   └── shared/
    │   │       ├── security/SecurityConfig.java           # filter chain, csrf.spa(), encoders, auth manager
    │   │       ├── security/AbsoluteSessionTimeoutFilter.java
    │   │       ├── security/SessionProperties.java        # idle/absolute timeouts, cookie secure; validated
    │   │       ├── security/ProblemDetailAuthenticationEntryPoint.java   # 401 NOT_AUTHENTICATED
    │   │       ├── security/ProblemDetailAccessDeniedHandler.java        # 403 CSRF_TOKEN_INVALID (ALREADY_AUTHENTICATED comes from ApiExceptionHandler)
    │   │       ├── web/ApiExceptionHandler.java           # + VALIDATION_FAILED with errors[], account codes
    │   │       └── config/StartupDiagnostics.java         # + session timeouts line
    │   └── resources/
    │       ├── application.yaml                       # + session, jpa, throttle settings
    │       ├── account/weak-passwords.txt             # SecLists 10k-most-common (verbatim)
    │       ├── account/weak-passwords.LICENSE.txt     # MIT notice, source URL, retrieval date
    │       └── db/migration/V2__user_account.sql, V3__spring_session.sql
    └── test/
        ├── resources/application-test.yaml            # + cookie secure=false
        └── java/com/nikhilamin/cooknote/
            ├── PostgresTestcontainer.java              # + static accessor for connection details
            ├── MutableTestClock.java                   # @Primary Clock that tests move forward
            ├── account/UsernamePolicyTest.java, PasswordPolicyTest.java, WeakPasswordListTest.java
            ├── account/LoginThrottleTest.java, AccountServiceRegisterTest.java, AccountServicePasswordTest.java
            ├── account/AccountSessionsIT.java          # session deletes join the caller's transaction
            ├── account/RegistrationIT.java, LoginLogoutIT.java, LoginThrottleIT.java
            ├── account/UsernameChangeIT.java           # incl. concurrent claim (SC-006)
            ├── account/PasswordChangeIT.java           # two sessions (SC-004)
            ├── account/AccountDeletionIT.java          # incl. rollback on injected failure (SC-009)
            ├── account/SessionLifecycleIT.java         # absolute timeout, restart survival (FR-021)
            ├── account/ApiClient.java                  # test helper: cookies + CSRF over plain HTTP
            ├── shared/security/CsrfIT.java             # SC-010
            ├── shared/security/SensitiveLoggingIT.java # SC-007
            ├── shared/security/AbsoluteSessionTimeoutFilterTest.java
            ├── shared/security/SecurityFilterChainIT.java   # public vs protected, 401/403 problem JSON
            ├── shared/security/SessionPropertiesTest.java
            ├── shared/web/ApiErrorsTest.java, ApiDocsIT.java # updated
            ├── shared/config/StartupDiagnosticsTest.java     # updated: session timeouts line
            └── shared/config/FlywayMigrationIT.java    # updated: version 3

frontend/
├── package.json                               # + react-router, @axe-core/playwright (dev)
├── src/
│   ├── App.tsx                                # routes (contracts/ui-screens.md)
│   ├── api/client.ts (+ client.test.ts)       # + postJson/putJson/deleteJson with X-XSRF-TOKEN, CSRF refresh
│   ├── components/usePageTitle.ts             # document title + focus <h1> on navigation
│   ├── features/common/NotFoundPage.tsx
│   ├── auth/AuthProvider.tsx, useAuth.ts, RequireAuth.tsx, RequireAnonymous.tsx, returnTo.ts
│   ├── components/forms/TextField.tsx, PasswordField.tsx, FormErrorSummary.tsx, SubmitButton.tsx, forms.css
│   ├── features/auth/LoginPage.tsx, RegistrationPage.tsx (+ .test.tsx each)
│   ├── features/account/LandingPage.tsx, AccountSettingsPage.tsx, ChangePasswordPage.tsx, DeleteAccountPage.tsx (+ tests)
│   ├── features/account/accountApi.ts         # typed calls + error-code mapping
│   └── features/status/                       # unchanged, now routed at /status
└── e2e/
    ├── status.spec.ts                         # goto('/status')
    ├── account-journey.spec.ts                # full journey + second-context sign-out
    ├── keyboard.spec.ts                       # keyboard-only flow
    └── accessibility.spec.ts                  # axe on six screens

docs: README.md (sign-in steps, new settings), CLAUDE.md (current state), 001 configuration
contract (new rows). The ADR-0006 note was added at plan review.
```

**Structure Decision**:
- The monorepo layout from 001 is unchanged.
- Backend code for this feature lives in the new `account` capability package. Cross-cutting
  security configuration lives in `shared/security`, because later capabilities rely on the
  same filter chain.
- Frontend: a feature folder for each area (`features/auth`, `features/account`), shared
  form components in `components/forms`, and auth state in `auth/`.

## Complexity Tracking

No violations. The table is intentionally empty.
