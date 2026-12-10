# Data Model: AI Recipe Creation

**Feature**: `003-ai-recipe-creation` | **Spec**: [spec.md](spec.md) | **Research**: [research.md](research.md)

Two new Flyway migrations: `V4__submission.sql` (tables `submission` and `analysis_attempt`)
and `V5__recipe.sql` (tables `recipe`, `recipe_ingredient` and `recipe_step`). Applied
migrations V1–V3 are not touched. All timestamps are `timestamptz` and are written from the
application's `Clock` (so tests can move time). Every foreign key to `user_account` uses
`ON DELETE CASCADE`, so account deletion removes everything below in its existing transaction
(FR-029, ADR-0011).

```text
user_account 1 ──< submission 1 ──< analysis_attempt
     │                  │
     └──────────< recipe ┘ (source_submission_id, unique)
                    1 ──< recipe_ingredient
                    1 ──< recipe_step
```

## submission

The job row (ADR-0007): the user's original text plus the analysis state.

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `uuid` | no | PK, application-generated random UUID |
| `owner_id` | `uuid` | no | FK → `user_account(id)` `ON DELETE CASCADE` (BR-01). Immutable (trigger) |
| `original_text` | `text` | no | Exactly as submitted. `CHECK (char_length(original_text) BETWEEN 1 AND 10000)`. Immutable (trigger) (FR-003, BR-07) |
| `status` | `varchar(20)` | no | `CHECK` in `PENDING_ANALYSIS`, `PROCESSING`, `FAILED`, `ANALYSIS_READY`, `SAVED` |
| `created_at` | `timestamptz` | no | Submission time; list order |
| `status_changed_at` | `timestamptz` | no | Last transition |
| `attempt_count` | `integer` | no | Default 0. Number of the latest claimed attempt; the fencing token (research R4) |
| `retry_count` | `integer` | no | Default 0. Owner retries used (FR-017) |
| `recovery_count` | `integer` | no | Default 0. Automatic recoveries used (FR-019) |
| `next_attempt_trigger` | `varchar(20)` | no | `SUBMISSION`, `OWNER_RETRY` or `RECOVERY`; copied to the attempt at claim |
| `next_attempt_triggered_by` | `uuid` | yes | User who asked for the next attempt; `NULL` for `RECOVERY`. No FK (later: admin IDs, kept like audit IDs) |
| `lease_expires_at` | `timestamptz` | yes | Set at claim; `NULL` unless `PROCESSING` |
| `last_failed_at` | `timestamptz` | yes | When the latest failure was recorded; cooldown start (FR-016) |
| `last_failure_category` | `varchar(30)` | yes | Category of the latest failure; drives the user message |
| `draft` | `jsonb` | yes | Validated draft (research R6). Set on `ANALYSIS_READY`, kept on `SAVED` |

**Constraints**

- `CHECK (attempt_count >= 0 AND retry_count >= 0 AND recovery_count >= 0)`.
- `CHECK ((status = 'PROCESSING') = (lease_expires_at IS NOT NULL))`.
- `CHECK (status NOT IN ('ANALYSIS_READY', 'SAVED') OR draft IS NOT NULL)`.
- `CHECK (status <> 'FAILED' OR (last_failed_at IS NOT NULL AND last_failure_category IS NOT NULL))`.
- Trigger `submission_immutable_columns` (`BEFORE UPDATE`): raises an exception if
  `original_text` or `owner_id` changes (research R15).

**Indexes** (NFR-PERF-02)

- `submission_owner_open_idx` on `(owner_id, created_at DESC) WHERE status <> 'SAVED'`: the
  user's list (FR-020) and the cascade from `user_account`.
- `submission_owner_idx` on `(owner_id)`: ownership lookups and cascade for saved rows.
- `submission_pending_idx` on `(created_at) WHERE status = 'PENDING_ANALYSIS'`: claim.
- `submission_lease_idx` on `(lease_expires_at) WHERE status = 'PROCESSING'`: recovery.

### State transitions (FR-005, ADR-0007)

| From | To | Trigger | Statement guard | Side effects |
|---|---|---|---|---|
| — | `PENDING_ANALYSIS` | Owner submits | insert | `next_attempt_trigger = SUBMISSION`, triggered by owner |
| `PENDING_ANALYSIS` | `PROCESSING` | Poller claims | `status = PENDING_ANALYSIS`, `SKIP LOCKED` | `attempt_count + 1`, lease set, attempt row `IN_PROGRESS` |
| `PROCESSING` | `ANALYSIS_READY` | Valid output | `status = PROCESSING AND attempt_count = :n` | `draft` set, lease cleared, attempt `SUCCEEDED` |
| `PROCESSING` | `FAILED` | Any failure, timeout | same | `last_failed_at`, `last_failure_category`, lease cleared, attempt `FAILED` |
| `PROCESSING` | `PENDING_ANALYSIS` | Lease expired, `recovery_count < max` | `status = PROCESSING AND lease_expires_at < now` | `recovery_count + 1`, trigger `RECOVERY`, lease cleared, attempt `INTERRUPTED` |
| `PROCESSING` | `FAILED` | Lease expired, `recovery_count >= max` | same | `last_failed_at`, category `INTERRUPTED`, lease cleared, attempt `INTERRUPTED` |
| `FAILED` | `PENDING_ANALYSIS` | Owner retry | `owner_id = :me AND status = FAILED AND retry_count < max AND last_failed_at <= now - cooldown` | `retry_count + 1`, trigger `OWNER_RETRY` |
| `ANALYSIS_READY` | `SAVED` | Owner saves | `owner_id = :me AND status = ANALYSIS_READY` | recipe inserted in the same transaction |

`SAVED` is final. No other statement changes `status`. A transition unit test asserts this table
against a `SubmissionStatus.canTransitionTo` helper used by the service for error reporting.

## analysis_attempt

One run of the analyzer (FR-018).

| Column | Type | Null | Notes |
|---|---|---|---|
| `submission_id` | `uuid` | no | FK → `submission(id)` `ON DELETE CASCADE` |
| `attempt_no` | `integer` | no | 1, 2, 3 … within the submission; PK `(submission_id, attempt_no)` |
| `trigger` | `varchar(20)` | no | `SUBMISSION`, `OWNER_RETRY`, `RECOVERY` |
| `triggered_by` | `uuid` | yes | Owner's user ID for `SUBMISSION` / `OWNER_RETRY`; `NULL` for `RECOVERY` |
| `started_at` | `timestamptz` | no | Claim time |
| `finished_at` | `timestamptz` | yes | `NULL` while `IN_PROGRESS` |
| `outcome` | `varchar(20)` | no | `IN_PROGRESS`, `SUCCEEDED`, `FAILED`, `INTERRUPTED` |
| `failure_category` | `varchar(30)` | yes | Required when `FAILED` or `INTERRUPTED` |
| `failure_detail` | `varchar(1000)` | yes | Technical detail built from rule names and field paths only; never user text (research R7, R17) |

**Constraints**: `CHECK (outcome IN (…))`; `CHECK ((outcome = 'IN_PROGRESS') = (finished_at IS NULL))`;
`CHECK (outcome NOT IN ('FAILED','INTERRUPTED') OR failure_category IS NOT NULL)`.

**Failure categories** (`FailureCategory` enum, also allowed by a `CHECK`):
`EMPTY_RESPONSE`, `MALFORMED_OUTPUT`, `UNEXPECTED_FORMAT`, `SCHEMA_VIOLATION`,
`RULE_VIOLATION`, `PROVIDER_ERROR`, `RATE_LIMITED`, `TIMEOUT`, `INTERRUPTED`,
`UNEXPECTED_ERROR`. Users never see the category; the screen shows one friendly message for
"analysis failed" and a second variant for `TIMEOUT`/`RATE_LIMITED`/`PROVIDER_ERROR`/
`INTERRUPTED` ("The analyser was unavailable") — see [contracts/ui-screens.md](contracts/ui-screens.md).

## recipe

A saved recipe (requirements §5). Private by construction: there is no visibility column yet,
because nothing can publish (research R6, spec Assumptions). The publishing feature adds
`visibility` (default `PRIVATE`) and `published_at` in its own migration.

| Column | Type | Null | Notes |
|---|---|---|---|
| `id` | `uuid` | no | PK; stable identifier for future URLs (BR-02) |
| `owner_id` | `uuid` | no | FK → `user_account(id)` `ON DELETE CASCADE` |
| `source_submission_id` | `uuid` | no | FK → `submission(id)` (no action); **unique** — one recipe per submission (SC-004) |
| `name` | `varchar(200)` | no | `CHECK (btrim(name) <> '')` |
| `classification` | `varchar(10)` | no | `CHECK` in `VEG`, `NON_VEG` |
| `prep_minutes` | `integer` | yes | `CHECK BETWEEN 0 AND 10080`; `NULL` = not specified (BR-09) |
| `cook_minutes` | `integer` | yes | same |
| `servings` | `varchar(100)` | yes | Free text (OD-09) |
| `created_at` | `timestamptz` | no | |
| `updated_at` | `timestamptz` | no | Equal to `created_at` in this feature |
| `version` | `bigint` | no | Optimistic lock (ADR-0011), used by recipe editing in feature 004 |

Index: `recipe_owner_idx` on `(owner_id)`.

Total time is never stored (BR-09). Ambiguity notes are not stored on the recipe (spec
clarification, FR-022).

## recipe_ingredient

| Column | Type | Null | Notes |
|---|---|---|---|
| `recipe_id` | `uuid` | no | FK → `recipe(id)` `ON DELETE CASCADE` |
| `position` | `integer` | no | 0-based order; PK `(recipe_id, position)` |
| `name` | `varchar(200)` | no | Not blank |
| `quantity` | `varchar(100)` | yes | As written, e.g. `two`, `a little`, `1/2` (FR-AI-05) |
| `unit` | `varchar(100)` | yes | As written, e.g. `tbsp`, `cloves`, `lemon-sized` |

## recipe_step

| Column | Type | Null | Notes |
|---|---|---|---|
| `recipe_id` | `uuid` | no | FK → `recipe(id)` `ON DELETE CASCADE` |
| `position` | `integer` | no | 0-based; shown as number `position + 1`; PK `(recipe_id, position)` |
| `text` | `varchar(2000)` | no | Not blank |

Counts (1–100 ingredients, 1–100 steps) are enforced by the application (`RecipeContentRules`),
not the database.

## Non-persistent models

- **`Draft`** (record, `submission.analysis`): `name`, `classification`, `ingredients`
  (`name`, `quantity`, `unit`), `steps`, `prepMinutes`, `cookMinutes`, `servings`, `notes`.
  Same shape as the analyzer output ([contracts/analyzer-contract.md](contracts/analyzer-contract.md))
  and as stored in `submission.draft`.
- **`RecipeContent`** (record, `recipe`): the reviewed values sent on save — the `Draft` fields
  without `notes`.
- **`RecipeContentRules`** (`recipe`): the limits of spec FR-022, applied in two modes:
  `ANALYZER_OUTPUT` (zero ingredients allowed) and `SAVE` (at least one ingredient). Returns
  field errors with paths such as `ingredients[2].name`.
- **`AnalysisRequest`, `AnalyzerResult`, `FailureCategory`** (`submission.analysis`): research R5.
- **`SubmissionProperties`** (`@ConfigurationProperties("cooknote.analysis")`): retry cooldown,
  max retries, analysis timeout, lease, max recoveries, failure simulation, poller enabled
  (test-only). Validated at startup: durations positive, counts ≥ 0, lease > timeout.

## Account deletion

No code change to `AccountService.delete` is needed: deleting the `user_account` row cascades
to `submission` (and through it `analysis_attempt`) and to `recipe` (and through it
ingredients and steps) inside the existing transaction. `recipe.source_submission_id` uses
`NO ACTION`, which PostgreSQL checks at the end of the statement, after both cascades. An
analysis in flight for a deleted account finds zero rows to update and is discarded.
`AccountDeletionIT` is extended to prove this (SC-009).
