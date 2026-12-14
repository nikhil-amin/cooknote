# Data Model: Remove the Fake Analyzer

No schema change and no migration.

## Analyzer configuration (read at startup, not stored)

| Value of `COOKNOTE_ANALYZER` | Spring AI selector | State |
|---|---|---|
| empty or unset (new default), `none` | `none` | **not configured** |
| `fake` (removed) | `none` | not configured, plus a startup warning |
| `openai`, `anthropic`, `claude`, other provider ID | that ID | configured, as feature 013 |

## Submission states (unchanged)

`PENDING_ANALYSIS → PROCESSING → SAVED | FAILED`, with `FAILED → PENDING_ANALYSIS` by retry or edit.

While **not configured**:

| Transition | Behaviour |
|---|---|
| new entry → `PENDING_ANALYSIS` | as today |
| `PENDING_ANALYSIS → PROCESSING` | never happens: nothing is claimed |
| `PROCESSING` (expired lease) → `PENDING_ANALYSIS` | always; never `FAILED`/`INTERRUPTED` |
| `FAILED → PENDING_ANALYSIS` by **edit** | as today |
| `FAILED → PENDING_ANALYSIS` by **owner or admin retry** | refused (503 `ANALYSIS_NOT_CONFIGURED`), entry and retry count unchanged |
| edit or delete of `PENDING_ANALYSIS` / `FAILED` | as today |

## Analysis attempt and usage (unchanged)

None are created while not configured. Rows from before this feature with provider `fake` stay
valid: they cost 0, count toward the monthly spend as 0, and are excluded from the dashboard's live
attempts as today.
