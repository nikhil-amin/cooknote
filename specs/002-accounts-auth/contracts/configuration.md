# Contract: Configuration Additions

Extends [001 configuration contract](../../001-project-foundation/contracts/configuration.md).
Every setting below is added to `.env.example` (with a description) and to the 001 contract
table in the same change. None is secret, and none is required, because every setting has a
safe default.

| Setting | Default | Used by | Description | Source |
|---|---|---|---|---|
| `COOKNOTE_SESSION_IDLE_TIMEOUT` | `24h` | backend | A session ends after this much inactivity | FR-019, OD-04 |
| `COOKNOTE_SESSION_ABSOLUTE_TIMEOUT` | `14d` | backend | A session ends this long after sign-in, regardless of activity | FR-019, OD-04 |
| `COOKNOTE_SESSION_COOKIE_SECURE` | `true` | backend | Send the session cookie over HTTPS only. Chrome, Edge and Firefox accept it on `http://localhost`. Set `false` only for a local browser that rejects it | FR-016, R12 |
| `COOKNOTE_LOGIN_MAX_FAILURES_PER_USERNAME` | `5` | backend | Failed logins for one username from one client before blocking | FR-014 |
| `COOKNOTE_LOGIN_MAX_FAILURES_PER_CLIENT` | `20` | backend | Failed logins from one client across all usernames before blocking | FR-014 |
| `COOKNOTE_LOGIN_FAILURE_WINDOW` | `15m` | backend | Window in which failures are counted | FR-014 |
| `COOKNOTE_LOGIN_BLOCK_DURATION` | `15m` | backend | How long a blocked key is refused | FR-014 |

Durations use Spring Boot's duration format (`30s`, `15m`, `24h`, `14d`).

## Test profile

`application-test.yaml` sets the session cookie's `Secure` flag to `false` (integration tests use
plain HTTP). It keeps every other default. Tests that need a short timeout or a low throttle
limit override it per test class, or move a test `Clock` forward.

## Rules

- Startup fails with a clear message if a value is invalid: not a duration, not a positive
  number, or an absolute timeout shorter than the idle timeout.
- Values are never secret, but the startup diagnostics print only the session timeouts, not
  the throttle settings, to keep the output short.
