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
            submit                claim               valid output
  (new) ──────────► PENDING_ANALYSIS ──────► PROCESSING ──────────► ANALYSIS_READY ──save──► SAVED
                        ▲    ▲                  │   │
                        │    └── lease expired ─┘   │ failure (any category)
                        │       (auto-recovery,     ▼
                        │        bounded)         FAILED
                        └──────── retry (owner after cooldown, or admin) ─┘
```

No other transitions are permitted. `SAVED` is terminal. Lease expiry beyond the recovery
limit moves the submission to `FAILED`.

### Transaction boundaries

| Step | Transaction | Notes |
|---|---|---|
| Submit | Insert submission (original text, `PENDING_ANALYSIS`) | Committed before the API responds. Text is never updated afterwards. |
| Claim | Short transaction: select pending rows `FOR UPDATE SKIP LOCKED`, set `PROCESSING`, set lease expiry, increment attempt number, insert attempt row | Concurrent pollers never claim the same row. |
| Analyze | **No transaction held** | The analyzer call and validation run outside any database transaction. |
| Complete | Short transaction: conditional update `WHERE id = ? AND status = 'PROCESSING' AND attempt_no = ?` storing the validated draft (`ANALYSIS_READY`) or failure details (`FAILED`); finalize attempt row | The attempt number fences out stale workers: if zero rows update, the result is discarded. |
| Retry | Conditional update `WHERE id = ? AND status = 'FAILED'` (plus cooldown check for owners) setting `PENDING_ANALYSIS` and recording who triggered it | A second simultaneous retry updates zero rows and returns the current state; idempotent. Admin retries are audit-logged. |
| Save | One transaction: conditional update `ANALYSIS_READY → SAVED` and insert the recipe | Prevents double saves. |

### Retry behaviour

- Analyzer failures move the submission to `FAILED` immediately with a recorded category
  and message; no automatic retry of analyzer failures in the MVP.
- Owners may retry after a configurable cooldown; administrators may retry without the
  cooldown. Cooldown and maximum attempts are open decision OD-03.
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

## Alternatives considered

- Synchronous analysis in the request: simpler, but ties up requests and risks losing work
  on timeouts.
- Message broker (RabbitMQ, Kafka, SQS): rejected for the MVP; extra infrastructure.
- Spring Batch / Quartz / JobRunr: more machinery than a single-table job needs.
