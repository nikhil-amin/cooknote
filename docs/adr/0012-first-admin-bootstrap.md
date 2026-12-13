# ADR-0012: Local first-admin bootstrap

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Public registration only creates `USER` accounts. The first `ADMIN` must be created
through a controlled process without committing credentials.

## Decision

An explicit, opt-in startup bootstrap:

1. Disabled by default. It runs only when `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true` is set.
2. Reads `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME` and `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD` from
   the environment (for local use, the git-ignored env file). These are never committed;
   the committed example file lists them with empty values.
3. If any `ADMIN` already exists, it does nothing and logs that bootstrap was skipped.
4. Otherwise it creates one account with the `ADMIN` role, applying the same username and
   password validation as registration. Invalid input stops startup with a clear error.
5. It runs in one transaction and is idempotent; concurrent starts cannot create two admins.
6. It logs the username and outcome only, never the password, and records an audit event.
7. After the first successful run the owner disables the flag and removes the password
   from the env file.

The local runbook documents these steps.

## Consequences

- No default or hard-coded admin credentials anywhere.
- Open questions for the admin feature, resolved by the project owner on 2026-12-13
  (`specs/009-admin-area/spec.md`, FR-006 and FR-007): an admin account is admin-only and
  never acts as a normal user (no recipes, submissions, bookmarks or public profile); and
  administrators use the standard login, redirected to `/admin` by role (OD-10).

## Alternatives considered

- Flyway seed migration: rejected; it would put a credential hash in source control.
- Admin registration endpoint guarded by a secret: rejected; extra attack surface.
- Manual SQL insert: error-prone and bypasses validation.
