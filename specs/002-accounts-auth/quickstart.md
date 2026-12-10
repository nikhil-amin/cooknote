# Quickstart Validation: Accounts and Authentication

A guide to prove the feature works end to end. Run from the repository root in PowerShell
unless noted. Setup steps from [001 quickstart](../001-project-foundation/quickstart.md) still
apply; only the differences are listed here.

## Prerequisites

As in 001: JDK 25, Node.js 26, Docker Desktop running, and a root `.env` copied from
`.env.example`. The new settings in [contracts/configuration.md](contracts/configuration.md)
all have defaults, so no edit to `.env` is required.

```powershell
cd frontend; npm ci; npx playwright install chromium; cd ..
```

## 1. Automated tests

```powershell
cd backend; .\mvnw verify; cd ..
cd frontend; npm run lint; npm run format:check; npm test; npm run build; cd ..
```

Expected: all pass. Backend integration tests use Testcontainers, never the local database.
The suites cover the following:

| Area | Proves | Spec |
|---|---|---|
| Username and password policy unit tests | Every rule, reserved names in any case, the weak list, password = username, 128-character limit | SC-003 |
| Login throttle unit and integration tests | 6th failure for one username and client refused; other clients and usernames unaffected; 20-per-client limit | SC-005 |
| Session integration tests | Logout, absolute timeout (test clock), password change and deletion each make the old session unusable; a session survives an application restart and an invalidated one stays invalid | SC-004, FR-021 |
| Concurrency integration test | Two parallel claims to `Same_Name` / `same_name` → exactly one wins | SC-006 |
| Deletion integration test | Account and sessions are gone and the username is free; an injected failure after the session delete rolls back everything | SC-009 |
| CSRF integration test | Every state-changing endpoint refuses a missing or wrong token with no change | SC-010 |
| Log-capture integration test | No test password, session ID or CSRF token in captured logs | SC-007 |
| Flyway integration test | Schema at version 3; `ddl-auto=validate` passes | — |
| Component tests | Show/hide, field errors, availability check, redirects, no-recovery notice, deletion warning | FR-002, FR-012, FR-016, FR-030 |

## 2. Run the application

```powershell
docker compose up -d --wait
cd backend; .\mvnw spring-boot:run          # terminal 1
cd frontend; npm run dev                    # terminal 2
```

Expected backend log: schema version `3` and the session timeouts (`idle 24h, absolute 14d`).

## 3. End-to-end tests (app running)

```powershell
cd frontend; npm run test:e2e
```

Expected: these all pass.
- The status smoke test, now at `/status`.
- The account journey: register → landing → logout → login → change username → change password
  (a second browser context is signed out) → delete account → the username can be registered
  again.
- The keyboard-only journey.
- The axe WCAG 2.2 AA scan of all six screens, with zero violations (SC-008).

E2E tests use unique usernames per run, so the local database needs no reset.

## 4. Manual checks (optional)

1. Open `http://localhost:5173/account` while signed out: you are sent to Login, and back to
   Account settings after logging in.
2. In the browser developer tools, check the cookies: `COOKNOTE_SESSION` is `HttpOnly`,
   `Secure` and `SameSite=Strict`. `XSRF-TOKEN` is readable by scripts.
3. Enter a wrong password 5 times, then the right one: the 6th attempt is refused and the wait
   is stated.
4. Restart the backend while signed in: reloading the page keeps you signed in.
5. Search the backend console for the password you typed: no match.

## Validation record

2026-12-10, Windows 11, Chromium (Playwright):

- Section 1: backend `.\mvnw verify` passed: 137 unit tests and 69 integration tests, Spotless
  clean. Frontend: format check, lint, 78 component tests and build all passed.
- Section 2: the backend log shows `Schema version: 3` and
  `Session timeouts: idle 24h, absolute 14d`.
- Section 3: `npm run test:e2e` passed 7 of 7: status, account journey, keyboard, and axe at
  390×844 and 1280×800 (anonymous and signed-in screens).
- Section 4, scripted against the running app: `COOKNOTE_SESSION` is
  `Secure; HttpOnly; SameSite=Strict` and `XSRF-TOKEN` is not HttpOnly. After 5 wrong
  passwords, the 6th attempt gets 429 with "Try again in 15 minutes." The typed password does
  not appear in the backend console. Checks 1 and 4 are covered by `RequireAuth.test.tsx` and
  `SessionLifecycleIT`.
