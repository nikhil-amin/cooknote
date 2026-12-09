# ADR-0002: Monorepo layout and single backend module

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

React (frontend) and Java (backend) are mandatory, in one repository. The original plan
proposed four Maven modules (`cooknote-parent`, `-app`, `-rest`, `-web`). With a single
deployable, splitting REST from application code adds build complexity and creates a
dependency-direction problem (the runnable app must package the REST layer, which depends
on the app's services) without delivering isolation benefits.

## Decision

```text
cooknote/
├── backend/     # One Maven module: Spring Boot application (Java)
├── frontend/    # One npm project: React + TypeScript + Vite
├── docs/        # Product requirements and ADRs
├── specs/       # Spec Kit feature specifications
└── .specify/    # Spec Kit configuration
```

- The backend is **one** Maven module. Packages are organized by business capability
  (for example `account`, `submission`, `recipe`, `photo`, `explore`, `bookmark`,
  `admin`), each containing its own web, service and persistence code, plus a small
  shared package for cross-cutting concerns.
- The frontend is an independent npm project, not a Maven module.
- In local development the Vite dev server proxies API requests to the backend, giving a
  single browser origin.
- No monorepo orchestration tool (Nx, Turborepo, Gradle composite builds).

## Consequences

- Simple builds: `./mvnw` in `backend/`, `npm` in `frontend/`.
- Capability boundaries are enforced by convention and, if needed later, by architecture
  tests (ArchUnit or Spring Modulith) rather than Maven modules.
- Packaging the frontend into the backend artifact is deferred with deployment; the
  layout does not prevent it.
- Matches the "web application" layout Spec Kit templates already expect.

## Alternatives considered

- Four Maven modules: rejected (see context).
- Package-by-layer (`controller/`, `service/`, `repository/`): rejected; scatters each
  capability across the codebase.
