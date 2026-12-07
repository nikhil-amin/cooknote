# ADR-0010: CI/CD deferred; license required before public release

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Decision

**CI/CD** is deferred. The repository stays CI-ready:

- All builds and tests run through committed, non-interactive commands (Maven Wrapper,
  npm scripts) with no reliance on IDE state or globally installed tools beyond the
  pinned JDK, Node and Docker.
- Tests do not depend on network access other than Docker for Testcontainers.
- No secrets are required to build or test.

**License:** none is selected. Choosing a license is a required decision before any public
release. No license file is added until the owner decides.

## Consequences

- Without a license, default copyright applies.
- Adding a CI workflow later should require no build changes.
