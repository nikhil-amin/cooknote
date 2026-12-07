# ADR-0001: Documentation hierarchy

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Product requirements, engineering rules, deployment notes and AI-assistant prompts were
mixed in one Copilot-specific file (`.github/COOKNOTE_COPILOT_INSTRUCTIONS.md`). GitHub
Spec Kit now drives development and expects a constitution plus per-feature specs. Without
a defined hierarchy it was unclear which document governs.

## Decision

| Document | Governs | Changes |
|---|---|---|
| `.specify/memory/constitution.md` | Permanent engineering principles | Rarely; versioned amendments |
| `docs/product/requirements.md` | Product scope, functional requirements, business rules, NFRs, exclusions | Owner approval |
| `docs/adr/` | Architecture and technology decisions | New ADR per decision |
| `CLAUDE.md` | Repository-specific working instructions for AI assistants | As workflow evolves |
| `specs/###-feature/` | Individual implementation features | Per Spec Kit cycle |

Precedence when documents conflict: constitution → requirements → accepted ADRs →
feature specs → CLAUDE.md. A conflict is resolved by amending the higher document, not by
silently diverging in the lower one.

The Copilot instructions file is superseded and moved to `docs/product/requirements.md`
(git history preserved). Deployment-specific content is removed from MVP scope.

## Consequences

- Feature specs reference requirement IDs instead of restating requirements.
- Assistant-specific prompts no longer live in product documentation.

## Alternatives considered

- Keep the Copilot file as master: rejected; it is tool-specific and mixes concerns.
