# ADR-0007: Asynchronous AI processing with PostgreSQL-backed jobs

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Analysis can be slow or fail (timeouts, rate limits, invalid output). The user's original
text must never be lost, retries must be idempotent, and simultaneous retries must not run
twice. No external message broker is wanted for the MVP.

## Decision

The **submission row is the job**. An attempts table records each analysis attempt.
Analysis runs in-process, driven by a scheduled poller with bounded concurrency. The
frontend polls the submission's status.

### State model

```text
            submit                claim          valid output (recipe saved, private)
  (new) ──────────► PENDING_ANALYSIS ──────► PROCESSING ────────────────────────────────► SAVED
                        ▲    ▲                  │   │
                        │    └── lease expired ─┘   │ failure (any category)
                        │       (auto-recovery,     ▼
                        │        bounded)         FAILED
                        └──────── retry (owner after cooldown, or admin) ─┘
```

No other transitions are permitted. `SAVED` is terminal. Lease expiry beyond the recovery
limit moves the submission to `FAILED`.

*Amended 2026-12-13 (feature 010, approved by the project owner):* `ANALYSIS_READY` and the
owner's save step are removed. A valid result moves `PROCESSING → SAVED` and creates the private
recipe in the same transaction. The owner may edit the text (and photo) of a `PENDING_ANALYSIS`
or `FAILED` submission, and delete one in either status; neither is allowed while `PROCESSING`
or once `SAVED`. Saving an edit to a `FAILED` submission returns it to `PENDING_ANALYSIS` as an
owner retry without the cooldown (it counts toward the owner retry limit). See
`specs/010-guided-recipe-creation/spec.md`.

### Transaction boundaries

| Step | Transaction | Notes |
|---|---|---|
| Submit | Insert submission (original text, `PENDING_ANALYSIS`) | Committed before the API responds. Text is never updated by analysis; since feature 010 only the owner's Edit changes it. |
| Claim | Short transaction: select pending rows `FOR UPDATE SKIP LOCKED`, set `PROCESSING`, set lease expiry, increment attempt number, insert attempt row | Concurrent pollers never claim the same row. |
| Analyze | **No transaction held** | The analyzer call and validation run outside any database transaction. |
| Complete | Short transaction: conditional update `WHERE id = ? AND status = 'PROCESSING' AND attempt_no = ?` storing failure details (`FAILED`), or, since feature 010, setting `SAVED` and inserting the private recipe; finalize attempt row | The attempt number fences out stale workers: if zero rows update, the result is discarded. |
| Retry | Conditional update `WHERE id = ? AND status = 'FAILED'` (plus cooldown check for owners) setting `PENDING_ANALYSIS` and recording who triggered it | A second simultaneous retry updates zero rows and returns the current state; idempotent. Admin retries are audit-logged. |
| Save | *Removed by feature 010:* saving is part of Complete. | The attempt-number fence prevents double saves. |
| Edit (feature 010) | Conditional update `WHERE id = ? AND status IN ('PENDING_ANALYSIS','FAILED') AND version = ?` replacing the text; from `FAILED` it also sets `PENDING_ANALYSIS` like a retry | Zero rows means analysis started, the entry was saved, or the form was stale; the edit is refused. |
| Delete (feature 010) | Conditional delete `WHERE id = ? AND status IN ('PENDING_ANALYSIS','FAILED')` with its attempts; photo files removed after commit | Cannot race a running analysis. |

### Retry behaviour

- Analyzer failures move the submission to `FAILED` immediately with a recorded category
  and message; no automatic retry of analyzer failures in the MVP.
- Owners may retry after a configurable cooldown; administrators may retry without the
  cooldown. Cooldown and maximum attempts are open decision OD-03.
  *Note (2026-12-10):* OD-03 resolved by the project owner: a 60-second cooldown (counted
  from the latest failure) and at most 5 owner retries per submission, both configurable.
  Automatic recoveries and the first analysis do not count as retries. See requirements §10
  and `specs/003-ai-recipe-creation/spec.md` (FR-016, FR-017).
- Retry endpoints are rate-limited.

### Recovery

- Each claim sets a lease (configurable, longer than the analyzer timeout).
- A periodic recovery task finds `PROCESSING` rows whose lease has expired (process crash
  or hang), marks the attempt `INTERRUPTED`, and returns the submission to
  `PENDING_ANALYSIS`, up to a configurable number of automatic recoveries; beyond that it
  becomes `FAILED`.
- On startup the same recovery runs, so a restart never strands submissions.

### Polling

- The status endpoint returns status, attempt count, failure summary and, for owners, the
  next permitted retry time. The frontend polls with backoff while status is
  `PENDING_ANALYSIS` or `PROCESSING`.

## Consequences

- No broker to run; PostgreSQL provides locking and durability.
- Throughput is bounded by poller concurrency, which is ample for the MVP.
- Safe with multiple backend instances later because of `SKIP LOCKED` and fencing.
- Exact column names, intervals and limits are settled in the AI submission feature plan.
  *Note (2026-12-10):* settled in the AI recipe creation feature plan, approved by the project
  owner. Configurable: analysis timeout 30 s, lease 2 minutes (must exceed the timeout), 3
  automatic recoveries per submission. Constants: poller every 1 s, 2 analysis threads,
  recovery every 30 s. `attempt_count` on the submission is the fencing token. Column names
  are in `specs/003-ai-recipe-creation/data-model.md`; statements in `research.md` (R3, R4,
  R8). The decision in this ADR is unchanged.

## Alternatives considered

- Synchronous analysis in the request: simpler, but ties up requests and risks losing work
  on timeouts.
- Message broker (RabbitMQ, Kafka, SQS): rejected for the MVP; extra infrastructure.
- Spring Batch / Quartz / JobRunr: more machinery than a single-table job needs.
