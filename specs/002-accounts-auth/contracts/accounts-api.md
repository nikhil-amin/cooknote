# Contract: Accounts and Session API

All paths are under `/api/v1`. All bodies are JSON. Every error uses RFC 9457 problem details
([001 error-format contract](../../001-project-foundation/contracts/error-format.md), ADR-0014)
with a `code` member.

## Common rules

- **Authentication**: the `COOKNOTE_SESSION` cookie (HttpOnly, `SameSite=Strict`, `Secure` per
  configuration). No token is ever returned in a body.
- **CSRF**: every `POST`, `PUT`, `PATCH` and `DELETE` must send header `X-XSRF-TOKEN` equal to
  the `XSRF-TOKEN` cookie. Otherwise the server answers 403 `CSRF_TOKEN_INVALID` and changes
  nothing. `GET /api/v1/session` always issues the cookie.
- **Not signed in** on a protected endpoint: 401 `NOT_AUTHENTICATED`.
- **Caching**: account and session responses send `Cache-Control: no-store`.
- **Ownership**: account endpoints act only on the signed-in user. No endpoint accepts a user ID
  or a username identifying *whose* account to change (FR-025).

### Validation errors

400 `VALIDATION_FAILED`, with every field problem listed:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields need attention.",
  "instance": "/api/v1/accounts",
  "code": "VALIDATION_FAILED",
  "errors": [
    { "field": "password", "code": "PASSWORD_TOO_COMMON", "message": "This password is too common. Choose a less guessable one." }
  ]
}
```

**Field error codes**

| Code | Field(s) | Meaning |
|---|---|---|
| `REQUIRED` | any | Missing or blank |
| `USERNAME_INVALID` | `username` | Not 3–30 letters, digits or underscores |
| `PASSWORD_TOO_SHORT` | password fields | Fewer than 8 characters |
| `PASSWORD_TOO_LONG` | password fields | More than 128 characters |
| `PASSWORD_TOO_COMMON` | password fields | On the weak-password list |
| `PASSWORD_MATCHES_USERNAME` | password fields | Equal to the username, ignoring case |
| `PASSWORD_CONFIRMATION_MISMATCH` | confirmation fields | Does not equal its password |
| `PASSWORD_UNCHANGED` | `newPassword` | Equal to the current password |

A reserved or taken username is **not** a field error. It is 409 `USERNAME_UNAVAILABLE` with
`detail` "This username is not available." and `field: "username"`, so the screens show both
cases the same way (spec US1 scenarios 3–4).

## Shared response: `AccountResponse`

```json
{ "username": "Cook_Book", "role": "USER" }
```

The internal ID and the password hash are never returned. `role` is `USER` or `ADMIN` (added by
feature 009, which the client uses to send an administrator to their own area).

**Administrators** (009) are refused with 403 `ACCESS_DENIED` on username availability, username
change and account deletion. They may read their account and change their password.

---

## `GET /api/v1/session`

Current sign-in state. Public. Always issues the `XSRF-TOKEN` cookie.

| Status | Body |
|---|---|
| 200 | `{ "authenticated": true, "account": { "username": "Cook_Book", "role": "USER" } }` |
| 200 | `{ "authenticated": false }` |

## `POST /api/v1/session` (log in)

Public. Body: `{ "username": "cook_book", "password": "…" }`. The username is matched ignoring
case.

| Status | Code | When |
|---|---|---|
| 200 | — | Body `AccountResponse`. A new session ID and a new CSRF token are issued (FR-018) |
| 400 | `VALIDATION_FAILED` | Field missing or blank |
| 401 | `INVALID_CREDENTIALS` | Wrong password **or** unknown username; `detail` "The username or password is incorrect." (FR-015) |
| 429 | `LOGIN_THROTTLED` | Throttled (FR-014). `Retry-After` header and `retryAfterSeconds` member; `detail` states the wait. The password is not checked |

## `DELETE /api/v1/session` (log out)

Signed-in. Ends the current session only (FR-020). **204**. A request without a session also
returns 204 (logout is idempotent). The CSRF token is still required.

## `POST /api/v1/accounts` (register)

Public. Body: `{ "username", "password", "passwordConfirmation" }`. The role is always `USER`,
and no body field can change it (FR-003).

| Status | Code | When |
|---|---|---|
| 201 | — | Body `AccountResponse`; signed in with a new session (FR-004, FR-018) |
| 400 | `VALIDATION_FAILED` | Any username or password rule |
| 409 | `USERNAME_UNAVAILABLE` | Taken in any case, or reserved |
| 403 | `ALREADY_AUTHENTICATED` | Caller is already signed in |

## `GET /api/v1/account`

Signed-in. **200** `AccountResponse`.

## `GET /api/v1/account/username-availability?username={candidate}`

Signed-in. Advisory only; the change itself re-checks (FR-008).

| Status | Body |
|---|---|
| 200 | `{ "username": "New_Name", "available": true }` |
| 200 | `{ "username": "admin", "available": false, "reason": "UNAVAILABLE" }`, also used for taken names |
| 200 | `{ "username": "a b", "available": false, "reason": "USERNAME_INVALID" }` |

The caller's own current username, in any case, is reported as `available: true`.

## `PUT /api/v1/account/username`

Signed-in. Body: `{ "username": "New_Name" }`.

| Status | Code | When |
|---|---|---|
| 200 | — | Body `AccountResponse` with the new name. The ID is unchanged |
| 400 | `VALIDATION_FAILED` | `USERNAME_INVALID` |
| 409 | `USERNAME_UNAVAILABLE` | Taken by another account in any case, or reserved, including a race lost at commit |
| 409 | `ACCOUNT_CHANGED_CONCURRENTLY` | The account changed in parallel; retry |

## `PUT /api/v1/account/password`

Signed-in. Body: `{ "currentPassword", "newPassword", "newPasswordConfirmation" }`.

| Status | Code | When |
|---|---|---|
| 204 | — | Changed. Other sessions are removed, and the current session gets a new ID and CSRF token (FR-020) |
| 400 | `VALIDATION_FAILED` | New-password rules, mismatch, `PASSWORD_UNCHANGED` |
| 400 | `CURRENT_PASSWORD_INCORRECT` | Wrong current password; nothing changed |

## `POST /api/v1/account/deletion`

Signed-in. Body: `{ "password" }`. POST is used because the request carries a body and the
action is not idempotent from the client's view.

| Status | Code | When |
|---|---|---|
| 204 | — | Account and all its sessions removed in one transaction (FR-023). The current session is invalidated, so the response clears the cookie |
| 400 | `VALIDATION_FAILED` | Password missing |
| 400 | `CURRENT_PASSWORD_INCORRECT` | Wrong password; nothing deleted |

---

## Security events (logger `cooknote.security`)

Every event is logged as one line containing `event`, `outcome` and `userId` (when known). The
following never appear: passwords, hashes, session IDs, CSRF tokens, or the username typed in a
failed login (FR-027).

| Event | Outcomes |
|---|---|
| `REGISTER` | `SUCCESS`, `REJECTED` |
| `LOGIN` | `SUCCESS`, `FAILURE`, `THROTTLED` |
| `LOGOUT` | `SUCCESS` |
| `USERNAME_CHANGE` | `SUCCESS`, `REJECTED` |
| `PASSWORD_CHANGE` | `SUCCESS`, `REJECTED` |
| `ACCOUNT_DELETE` | `SUCCESS`, `REJECTED` |
| `SESSION_ABSOLUTE_TIMEOUT` | `EXPIRED` |
