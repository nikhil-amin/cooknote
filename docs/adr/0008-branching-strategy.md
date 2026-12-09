# ADR-0008: Branching strategy

- **Status:** Superseded by [ADR-0013](0013-branching-from-master.md)
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Spec Kit creates numbered feature branches (`001-…`, `002-…`). Integration work for the
MVP happens on `feature/mvp`; `master` is the default branch.

## Decision

- `feature/mvp` is the MVP integration branch.
- Each numbered Spec Kit feature gets its own branch created from `feature/mvp`
  (for example `001-project-foundation`).
- Feature branches are merged into `feature/mvp` only after owner review. Nothing is merged
  automatically, by people or by AI assistants.
- Documentation and governance changes outside a numbered feature may be committed
  directly on `feature/mvp` after owner approval.
- `feature/mvp` is merged to `master` at a milestone chosen by the owner.

## Consequences

- Each feature is reviewable in isolation.
- Before creating a feature branch, `feature/mvp` must be checked out and up to date.
