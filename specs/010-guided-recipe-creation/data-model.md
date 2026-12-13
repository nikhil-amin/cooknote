# Data Model: Guided Recipe Creation with Background AI Review

**Feature**: [spec.md](spec.md) | **Research**: [research.md](research.md) | **Migration**: `V12__guided_recipe_creation.sql`

## Changes to `submission` (the spec's "entry")

| Column | Change | Type | Rules |
|---|---|---|---|
| `original_text` | **renamed** to `method_text` | `text NOT NULL` | 1–10,000 code points (existing check, renamed) |
| `title` | **new** | `varchar(200)` | 1–200, not blank; NULL only on rows created before V12 |
| `ingredients_text` | **new** | `text` | 1–5,000, not blank; NULL only on rows created before V12 |
| `version` | **new** | `integer NOT NULL DEFAULT 0` | +1 on every owner edit (R2) |
| `planned_recipe_id` | **new** | `uuid NOT NULL UNIQUE` | Generated at creation. The saved recipe gets this ID. It is also the photo folder (R4) |
| `draft` | **dropped** | | The analysis output is used directly at completion (R3) |
| `status` | check narrowed | | `PENDING_ANALYSIS`, `PROCESSING`, `FAILED`, `SAVED` |

**New checks**:
- `submission_title_ingredients_ck`: `(title IS NULL) = (ingredients_text IS NULL)`
- `submission_title_length_ck`: `title IS NULL OR char_length(title) BETWEEN 1 AND 200`
- `submission_ingredients_length_ck`: `ingredients_text IS NULL OR char_length(ingredients_text)
  BETWEEN 1 AND 5000`

**Dropped**: `submission_draft_ck`.

**Trigger `submission_guard_columns`** (replaces `submission_immutable_columns`) refuses an update
that:
- changes `owner_id` or `planned_recipe_id`; or
- changes `title`, `ingredients_text` or `method_text` while `OLD.status` is not
  `PENDING_ANALYSIS` or `FAILED`.

**Indexes**: unchanged. `submission_owner_open_idx (owner_id, created_at DESC) WHERE status <>
'SAVED'` serves the In review group. The `UNIQUE` on `planned_recipe_id` adds its own index.

## New table `submission_photo` (owned by the `photo` package)

| Column | Type | Rules |
|---|---|---|
| `submission_id` | `uuid` PK | FK → `submission(id) ON DELETE CASCADE` |
| `id` | `uuid NOT NULL UNIQUE` | Photo ID; names the files and the image address |
| `width` | `integer NOT NULL` | 1–1,600 (display version) |
| `height` | `integer NOT NULL` | 1–1,600 |
| `created_at` | `timestamptz NOT NULL` | |

The files are at `{owner_id}/{submission.planned_recipe_id}/{id}-{display|thumbnail}.webp`, the
feature 008 layout. On success the row is copied to `recipe_photo` with the same `id`, `width`,
`height` and `created_at`, and deleted, in the completion transaction. No file moves.

## Unchanged tables

- **`analysis_attempt`**: an edit that re-queues a failed entry is recorded as trigger
  `OWNER_RETRY`.
- **`recipe`, `recipe_ingredient`, `recipe_step`, `recipe_photo`**: a recipe's `id` now equals its
  source submission's `planned_recipe_id`. `recipe.source_submission_id` stays `UNIQUE NOT NULL`.

## State transitions (ADR-0007 as amended)

```text
 create ─► PENDING_ANALYSIS ──claim──► PROCESSING ──valid & recipe saved──► SAVED (terminal)
            ▲  │ edit (stays)             │   │
            │  │ delete ─► (gone)         │   └─ failure / invalid / rule violation ─► FAILED
            │  └──────── lease expired (recovery) ◄──┘                                   │
            └──── retry (owner: cooldown + limit; admin) or edit (owner: limit only) ────┘
                                                              FAILED ── delete ─► (gone)
```

| From | To | By | Condition |
|---|---|---|---|
| — | `PENDING_ANALYSIS` | owner create | Valid texts and photo |
| `PENDING_ANALYSIS` | `PENDING_ANALYSIS` | owner edit | `version` matches |
| `PENDING_ANALYSIS` | `PROCESSING` | poller claim | `SKIP LOCKED` |
| `PROCESSING` | `SAVED` | worker | Fence matches; content passes `RecipeContentRules` (SAVE); recipe inserted |
| `PROCESSING` | `FAILED` | worker or recovery | Any failure, including `RULE_VIOLATION` at save |
| `PROCESSING` | `PENDING_ANALYSIS` | recovery | Lease expired, below the recovery limit |
| `FAILED` | `PENDING_ANALYSIS` | owner retry | Cooldown passed, `retry_count < max` |
| `FAILED` | `PENDING_ANALYSIS` | owner edit | `version` matches, `retry_count < max` (+1) |
| `FAILED` | `PENDING_ANALYSIS` | admin retry | None (009) |
| `PENDING_ANALYSIS` or `FAILED` | deleted | owner delete | Confirmed in the UI |
| `SAVED` | deleted | recipe deletion | Existing `RecipeDeleted` handling |

## Non-persistent models

- **`EntryTexts`** (`title`, `ingredients`, `method`): checked by `EntryRules`. Each is required
  and not blank, within its length (code points), with no U+0000 and no lone surrogates. Used by
  create and edit.
- **`Draft`**: as in feature 003, without `notes`.
- **`AnalysisRequest`**: `(title?, ingredients?, method, attemptNumber)`.

## Invariants

1. A `SAVED` submission has exactly one recipe, whose `id = planned_recipe_id`. No other state has a
   recipe.
2. A recipe created by analysis is `PRIVATE` with no `published_at` at the moment of creation.
3. A submission's texts never change while it is `PROCESSING` or `SAVED` (database trigger).
4. At most one photo per submission and per recipe. A photo ID is in at most one of
   `submission_photo` and `recipe_photo`.
5. Every photo file under `{owner}/{folder}/{photo}` belongs to a row in one of the two photo tables,
   or is removed by the sweeper after the grace period.
6. A result from an attempt other than the current `attempt_count` changes nothing.

## Migration `V12` outline (order matters)

1. `ALTER TABLE submission RENAME COLUMN original_text TO method_text`. The length check is renamed
   with it.
2. Add `title`, `ingredients_text`, `version`, `planned_recipe_id`. Backfill `planned_recipe_id`
   from `recipe.id` for `SAVED` rows and `gen_random_uuid()` for the rest. Then set `NOT NULL`, and
   add `UNIQUE` and the new checks.
3. Convert `ANALYSIS_READY` rows (research R10):
   - with at least one draft ingredient: insert `recipe`, `recipe_ingredient`, `recipe_step`, then
     set `SAVED`;
   - otherwise: set `FAILED`, `last_failed_at = now()`, `last_failure_category = 'RULE_VIOLATION'`.
4. Drop `submission_draft_ck` and the `draft` column. Replace `submission_status_ck` with the four
   statuses.
5. Drop the old trigger and function; create `submission_guard_columns`.
6. Create `submission_photo`.
