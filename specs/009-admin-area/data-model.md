# Data Model: Admin Area

**Feature**: [spec.md](spec.md) | **Research**: [research.md](research.md) | **Date**: 2026-12-13

One migration, `V11__admin.sql`. No existing migration is edited (Constitution VI).

## Changes to existing tables

### `user_account`

| Change | Detail | Source |
|---|---|---|
| Role check widened | `user_account_role_ck CHECK (role IN ('USER', 'ADMIN'))` (drop and re-create) | FR-001, V2 comment |

No new column. `role` stays `updatable = false` in the entity, and no statement changes it, so an
account's role never changes after creation (FR-001). New factory `UserAccount.newAdmin(...)`, used
only by the bootstrap (R12).

### `submission`

| Change | Detail | Source |
|---|---|---|
| Trigger check widened | `submission_next_trigger_ck CHECK (next_attempt_trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY', 'ADMIN_RETRY'))` | FR-015, R5 |
| New index | `submission_status_changed_idx ON submission (status, status_changed_at DESC, id DESC)` | FR-011, R8, NFR-PERF-02 |

`next_attempt_triggered_by` holds the administrator's account ID for `ADMIN_RETRY`, and keeps it
when an interrupted administrator attempt is recovered (`RECOVERY`); an owner's chain recovers with
`NULL` as before. `retry_count` counts owner retries only and is not changed by an admin retry.
`last_failed_at` (the start of the owner's cooldown) is left unchanged when an attempt an
administrator started fails, so an admin retry never restarts the owner's cooldown (FR-016).

### `analysis_attempt`

| Change | Detail | Source |
|---|---|---|
| Trigger check widened | `analysis_attempt_trigger_ck CHECK (trigger IN ('SUBMISSION', 'OWNER_RETRY', 'RECOVERY', 'ADMIN_RETRY'))` | FR-013, FR-SUB-07 |

`triggered_by` is the administrator's account ID for `ADMIN_RETRY` (copied from the submission when
the attempt is claimed, as today).

## New table `audit_entry`

Append-only record of administrator actions (FR-018–FR-020, R11).

| Column | Type | Null | Rule |
|---|---|---|---|
| `id` | `uuid` | no | Primary key, application-assigned |
| `occurred_at` | `timestamptz` | no | From the application `Clock` |
| `actor_kind` | `varchar(16)` | no | `ADMIN` or `BOOTSTRAP` |
| `actor_id` | `uuid` | yes | The administrator's account ID; `NULL` for `BOOTSTRAP`. **No foreign key** |
| `action` | `varchar(32)` | no | `ADMIN_CREATED`, `SIGN_IN`, `SIGN_OUT`, `PASSWORD_CHANGED`, `SUBMISSION_VIEWED`, `RETRY_REQUESTED` |
| `target_type` | `varchar(16)` | yes | `SUBMISSION` or `ACCOUNT` |
| `target_id` | `uuid` | yes | The target's ID. **No foreign key**, so it outlives the target |
| `outcome` | `varchar(16)` | no | `SUCCESS` or `REFUSED` |
| `reason` | `varchar(40)` | yes | The error code of a refusal, e.g. `SUBMISSION_STATUS_CONFLICT` |

Constraints:

- `audit_entry_actor_ck`: `(actor_kind = 'ADMIN') = (actor_id IS NOT NULL)`.
- `audit_entry_target_ck`: `(target_type IS NULL) = (target_id IS NULL)`.
- `audit_entry_reason_ck`: `(outcome = 'REFUSED') = (reason IS NOT NULL)`.
- `audit_entry_reason_format_ck`: `reason ~ '^[A-Z_]{1,40}$'` (an error code, never free text).
- Check constraints listing the allowed values of `actor_kind`, `action`, `target_type`, `outcome`.

Index: `audit_entry_occurred_idx ON audit_entry (occurred_at DESC)` for the operator's queries.

Append-only: trigger `audit_entry_append_only` (`BEFORE UPDATE OR DELETE ... FOR EACH ROW`) raises
`audit_entry is append-only`. Integration tests reset the table with `TRUNCATE`.

### Which actions produce which entries

| Action | `actor_kind` | `target` | `outcome` / `reason` | Written |
|---|---|---|---|---|
| Bootstrap creates the first administrator | `BOOTSTRAP` | `ACCOUNT`, new admin ID | `SUCCESS` | Same transaction as the insert |
| Administrator signs in | `ADMIN` | — | `SUCCESS` | Own transaction, before the session is created |
| Administrator signs out | `ADMIN` | — | `SUCCESS` | Own transaction, before the session ends |
| Administrator changes password | `ADMIN` | — | `SUCCESS`, or `REFUSED` with `CURRENT_PASSWORD_INCORRECT` / `VALIDATION_FAILED` | Same transaction / own transaction for refusals |
| Administrator opens a submission's details | `ADMIN` | `SUBMISSION` | `SUCCESS`, or `REFUSED` with `SUBMISSION_NOT_FOUND` | Same transaction as the read / own transaction for refusals |
| Administrator retries a submission | `ADMIN` | `SUBMISSION` | `SUCCESS` (accepted or already queued), or `REFUSED` with `SUBMISSION_STATUS_CONFLICT`, `SUBMISSION_NOT_FOUND`, `ADMIN_RETRY_THROTTLED` | Same transaction as the update / own transaction for refusals |

Listing submissions and reading the dashboard are not audited (spec Assumptions). Failed sign-ins
are not audited: before success nothing may reveal that the account is an administrator (FR-006);
they are still logged by `SecurityEventLog`.

## Non-persistent models

| Model | Fields | Notes |
|---|---|---|
| `AdminDashboard` | `totalUsers`, `totalRecipes`, `pendingSubmissions`, `failedSubmissions` | Computed per request (R9) |
| `AdminSubmissionSummary` | `id`, `status`, `ownerUsername`, `submittedAt`, `statusChangedAt`, `attemptCount`, `textPreview` | One list row (R8) |
| `AdminSubmissionDetail` | `id`, `status`, `ownerUsername`, `submittedAt`, `statusChangedAt`, `originalText`, `attempts[]` | Never `draft` or recipe data (FR-014) |
| `AdminAttempt` | `number`, `trigger`, `triggeredByUsername` (admin retries only), `startedAt`, `finishedAt`, `outcome`, `failureCategory`, `failureDetail` | (R10) |
| `AccountPrincipal` | unchanged (`id`, `role`) | Already carries the role into the session |
| `AccountResponse` | `username`, **`role`** | R3 |

## State transitions

Submission states are unchanged (FR-SUB-01, ADR-0007). One new transition source:

| From | To | Trigger | Condition |
|---|---|---|---|
| `FAILED` | `PENDING_ANALYSIS` | Administrator retry (`ADMIN_RETRY`) | Status is `FAILED`; no cooldown or owner limit; `retry_count` unchanged |

All other transitions (claim, complete, recovery, owner retry, save) are as in feature 003.

## Invariants

1. Only the bootstrap inserts an `ADMIN` row; no statement updates `role` (FR-001).
2. No admin query reads `submission.draft`, `recipe*` content or `recipe_photo`; every admin
   submission query has `status <> 'SAVED'` semantics through an explicit status list (FR-012,
   FR-014, R7).
3. An admin retry never changes `retry_count`, `owner_id`, `original_text` or `draft` (FR-016,
   BR-07; the existing immutability trigger still guards the text and owner).
4. Every successful admin action commits together with its audit entry; a refused one leaves an
   entry and no change (FR-020).
5. Audit rows are never updated or deleted, and hold no text other than error codes (FR-019).
6. Deleting a submission, recipe or account deletes nothing in `audit_entry` (no foreign keys).
