# ADR-0004: Local development with Docker Compose PostgreSQL

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Development and testing happen locally; cloud infrastructure is out of scope. PostgreSQL
is the database, and integration tests require a real PostgreSQL (partial-match search and
locking semantics are database-specific).

## Decision

- Docker Desktop is the local container runtime.
- A Docker Compose file at the repository root runs PostgreSQL for local development.
- Integration tests use Testcontainers with the same PostgreSQL major version.
- Database schema is managed exclusively by Flyway migrations.
- Configuration comes from environment variables, with a committed example file that
  documents every setting using placeholder values. Real values live in an ignored
  local file.
- Photos are stored on the local filesystem behind a storage abstraction.
- No cloud services, managed databases or hosted dependencies.
  *Note (2026-12-13):* one exception, accepted by the project owner in
  [ADR-0017](0017-live-ai-analyzer-claude-haiku.md): the Anthropic API, used only when the live
  recipe analyzer is switched on (`COOKNOTE_ANALYZER=claude`). With the default fake analyzer the
  application still runs fully locally. The decision in this ADR is otherwise unchanged.
  *Note (2026-12-14, feature 014):* the fake analyzer is removed
  ([ADR-0019](0019-remove-fake-analyzer.md)). With no analyzer configured the application runs
  fully locally and recipes wait for analysis; a model on this machine analyses them offline.

## Consequences

- Docker Desktop must be installed and running for local runs and integration tests.
- An in-memory database (H2) is not used, avoiding dialect drift.

## Alternatives considered

- Native PostgreSQL install: works for running, but Testcontainers still needs Docker.
- H2: rejected; diverges from PostgreSQL behaviour.
