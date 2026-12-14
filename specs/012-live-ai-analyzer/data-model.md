# Data Model: Live Recipe Analysis with Claude Haiku 5.5

Feature `012-live-ai-analyzer` · Phase 1 · migration **`V13__live_ai_analyzer.sql`**

## New table `analysis_usage`

One row per analysis attempt that reached an analyzer (fake or live). It is append-mostly: a row is
inserted at claim time and updated once when its attempt ends. It holds **no recipe text and no AI
output** (FR-016, NFR-SEC-08). Separate from `analysis_attempt`, because attempts are deleted with
their submission while budget and daily counts must survive (research R7).

| Column | Type | Null | Rule |
|---|---|---|---|
| `id` | `bigint` identity | no | Primary key |
| `user_id` | `uuid` | yes | Owner of the entry. FK `user_account(id)` **ON DELETE SET NULL** |
| `submission_id` | `uuid` | yes | With `attempt_no`: composite FK `analysis_attempt(submission_id, attempt_no)` **ON DELETE SET NULL** |
| `attempt_no` | `integer` | yes | Attempt number within the submission; `NULL` once the attempt is gone |
| `trigger` | `varchar(20)` | no | `SUBMISSION`, `OWNER_RETRY`, `RECOVERY`, `ADMIN_RETRY` |
| `counts_toward_daily_limit` | `boolean` | no | `true` only for `SUBMISSION` and `OWNER_RETRY` (FR-011) |
| `started_at` | `timestamptz` | no | Claim time; drives the 24 h window and the month |
| `finished_at` | `timestamptz` | yes | Set when the attempt ends |
| `model` | `varchar(100)` | no | `claude-haiku-5-5`, or `fake` |
| `prompt_version` | `varchar(50)` | no | `recipe-analysis-v1`, or `fake` |
| `input_tokens` | `integer` | no | ≥ 0; 0 until finished |
| `output_tokens` | `integer` | no | ≥ 0; 0 until finished |
| `usage_estimated` | `boolean` | no | `true` when the provider's figures were not available (timeout, research R6) |
| `input_price_per_mtok` | `numeric(10,4)` | no | Price in force at claim time (0 for fake) |
| `output_price_per_mtok` | `numeric(10,4)` | no | Price in force at claim time (0 for fake) |
| `estimated_cost_usd` | `numeric(12,6)` | no | ≥ 0; computed when finished (research R9); 0 until then |

Constraints:
- `UNIQUE (submission_id, attempt_no)`. Rows whose submission is gone have both columns `NULL`;
  PostgreSQL treats those NULLs as distinct.
- `CHECK (trigger IN (...))`.
- `CHECK (counts_toward_daily_limit = (trigger IN ('SUBMISSION','OWNER_RETRY')))`.
- `CHECK (input_tokens >= 0 AND output_tokens >= 0 AND estimated_cost_usd >= 0)`.
- `CHECK ((submission_id IS NULL) = (attempt_no IS NULL))`.

The composite FK (`MATCH SIMPLE`) clears both columns together when the attempt is deleted, which
happens by cascade whenever its submission goes. The attempt row is always inserted before its
usage row, in the same claim transaction.

Indexes:
- `analysis_usage_daily_idx ON (user_id, started_at) WHERE counts_toward_daily_limit`: the daily
  count and the "retry after" time (research R8, R18).
- `analysis_usage_started_idx ON (started_at)`: the monthly sum and the dashboard (R8, R14).

Deletion:
- **Recipe or entry deleted**: the attempts go (as today); usage rows stay with `submission_id` and
  `attempt_no` cleared.
- **Account deleted**: usage rows stay with `user_id` cleared. They then hold only times, model
  names and numbers, no personal data (ADR-0011 holds).

## Changed: failure categories

`FailureCategory` gains three values. The `CHECK` constraints `submission_failure_category_ck` and
`analysis_attempt_category_ck` are dropped and recreated with them.

| Category | Set by | User kind (`failure.kind`) | Counts toward entry retry limit |
|---|---|---|---|
| `REFUSED` | Provider stop reason `refusal` (R4) | `ANALYSIS_FAILED` | as any failure |
| `BUDGET_REACHED` | Claim gate (R8) | `ANALYSER_UNAVAILABLE` | **no** (retry given back) |
| `DAILY_LIMIT_REACHED` | Claim gate (R8) | **`DAILY_LIMIT_REACHED`** (new kind) | **no** (retry given back) |

`FailureCategory.UserKind` gains `DAILY_LIMIT_REACHED`. Existing categories are unchanged.

Attempts blocked by a limit get an `analysis_attempt` row:
- outcome `FAILED`, with that category and detail "monthly budget reached" or "daily limit
  reached";
- `started_at = finished_at` (claim time);
- the owner's cooldown is not restarted: `submission.last_failed_at` keeps an earlier failure's
  time, or is set to claim time minus the cooldown when the entry never failed (a `FAILED` row
  needs the column, V4 check);
- **no** `analysis_usage` row, so they appear in the admin attempt history but cost nothing and
  count toward nothing.

## Changed: `AnalyzerResult` (non-persistent, analyzer contract)

Both result types carry an optional `Usage`:

```text
Usage(model, promptVersion, inputTokens, outputTokens, estimated)
RawOutput(body, @Nullable Usage usage)
ProviderFailure(category, detail, @Nullable Usage usage)
```

`RecipeAnalyzer` gains `AnalyzerInfo info()` (`model`, `promptVersion`). The worker uses it to
create the usage row at claim time and for estimates when no answer arrives. The fake returns
`Usage("fake", "fake", 0, 0, false)`. See [contracts/analyzer-contract.md](contracts/analyzer-contract.md).

## Unchanged

- `submission`: no new columns. The texts, `version`, the guard trigger and the per-field length
  checks stay. The 12,000 total is checked in code only, never as a database constraint, so
  legacy rows stay valid (research R10).
- `analysis_attempt`: no new columns. Usage is read through `analysis_usage (submission_id,
  attempt_no)`.

## Derived values (queries, not stored)

| Value | Definition |
|---|---|
| Month spend | `SUM(estimated_cost_usd)` where `started_at >= date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC'` |
| Budget reached | Month spend ≥ `COOKNOTE_AI_MONTHLY_BUDGET_USD` |
| Live attempts this month | `count(*)` of the month's rows with `model <> 'fake'` |
| User's daily count | `count(*)` where `user_id = :u AND counts_toward_daily_limit AND started_at > now - 24h` |
| Daily retry time | `min(started_at) + 24h` over the same rows, when the count ≥ limit |

## State transitions (additions to ADR-0007)

```text
PENDING_ANALYSIS --claim, budget reached-----------> FAILED (BUDGET_REACHED, no analyzer call)
PENDING_ANALYSIS --claim, owner over daily limit---> FAILED (DAILY_LIMIT_REACHED, no analyzer call)
PENDING_ANALYSIS --claim, allowed------------------> PROCESSING (usage row inserted)
PROCESSING ------- analyzer result ----------------> SAVED / FAILED (usage row finished)
FAILED ----------- owner retry, budget reached ----> refused 503 ANALYSIS_PAUSED, no change
FAILED ----------- owner retry, over daily limit --> refused 429 DAILY_ANALYSIS_LIMIT_REACHED, no change
FAILED ----------- admin retry, budget reached ----> refused 503 ANALYSIS_PAUSED, no change
```

Editing a `FAILED` entry (which starts analysis, 010 FR-014) is never refused for limits; the claim
gate decides.
