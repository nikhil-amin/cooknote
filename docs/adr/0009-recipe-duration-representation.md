# ADR-0009: Recipe duration representation

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

The original document asked the AI to return "Not specified" for unknown times and to
estimate timings "when reasonably supported", while also forbidding invented times.

## Decision

- Preparation and cooking durations are stored as **nullable integer minutes** (≥ 0).
- `null` means unspecified. The UI renders it as "Not specified".
- Total time is derived (prep + cooking) only when both are present; it is not stored.
- Analyzers populate a duration only when the text explicitly states it. They never
  estimate or invent durations. The earlier "estimate when reasonably supported" rule is
  withdrawn.
- Marination, soaking and resting time are not counted as preparation time.

## Consequences

- Simple numeric filtering and sorting in future; no sentinel strings in the database.
- Recipes described without explicit times show "Not specified" until the user edits them.
