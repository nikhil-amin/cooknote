# ADR-0006: Server-side session authentication

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Username/password authentication only. Password change and account deletion must
invalidate active sessions. The SPA is served from the same origin as the API in local
development (Vite proxy).

## Decision

- Server-side sessions with a secure, HttpOnly, SameSite cookie as the only credential
  held by the browser.
- CSRF protection enabled for state-changing requests, using a token the SPA reads and
  echoes in a request header.
- Session fixation protection on login; session invalidation on logout, password change
  and account deletion (all of the user's sessions for the latter two).
- Spring Security for authentication and authorization; **Spring Session JDBC** is
  evaluated during the authentication feature plan as the session store, mainly for
  finding and invalidating all sessions of a user and surviving restarts.
  *Note (2026-12-10):* evaluated and adopted in the authentication feature plan, with the
  project owner's approval. Session tables are created by a Flyway migration. The session
  principal name is the immutable internal user ID. A user's sessions are deleted in the same
  database transaction as a password change or account deletion. See
  `specs/002-accounts-auth/research.md` (R2, R3).
- Passwords hashed with a modern adaptive algorithm via Spring Security's password
  encoder.
- Login rate limiting and brute-force protection.

## Consequences

- No tokens in browser storage; no signing-key management; immediate revocation.
- Requires CSRF handling in the frontend API client.
- Timeout values are open decision OD-04.
  *Note (2026-12-10):* OD-04 resolved by the project owner: idle timeout 24 hours, absolute
  timeout 14 days, both configurable. See requirements §10 and
  `specs/002-accounts-auth/spec.md` (FR-019). The decision in this ADR is unchanged.

## Alternatives considered

- JWT access/refresh tokens: harder revocation and more moving parts, with no benefit for
  a same-origin SPA.
