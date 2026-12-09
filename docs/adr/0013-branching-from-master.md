# ADR-0013: Feature branches from master

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** Project owner
- **Supersedes:** [ADR-0008](0008-branching-strategy.md)

## Context

ADR-0008 used `feature/mvp` as a long-lived integration branch. Before feature work began,
the owner chose to merge `feature/mvp` into `master` and work directly against the default
branch, avoiding a second long-lived branch.

## Decision

- `master` is the only long-lived branch.
- Each numbered Spec Kit feature gets its own branch created from an up-to-date `master`
  (for example `001-project-foundation`).
- Every change reaches `master` through a pull request, including documentation and
  governance changes.
- Pull requests are merged only after owner review. Nothing is merged automatically.
- `feature/mvp` is retired after it is merged into `master`.

## Consequences

- Before creating a feature branch, `master` must be checked out and pulled.
- Each feature PR is reviewed against `master`, keeping the history linear and simple.
