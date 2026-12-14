# Contract change: Submissions API (feature 012)

Amends `specs/010-guided-recipe-creation/contracts/submissions-api.md`. Only the differences are
listed. Errors are RFC 9457 problem details (ADR-0014).

## New: `GET /api/v1/submissions/settings`

Signed-in, role `USER` (the same rule as every other `/submissions` endpoint). No CSRF token needed
(GET).

```json
{ "maxEntryCharacters": 12000, "aiProvider": "ANTHROPIC" }
```

| Member | Meaning |
|---|---|
| `maxEntryCharacters` | `COOKNOTE_ENTRY_MAX_CHARACTERS`: the most code points title + ingredients + method may have together |
| `aiProvider` | `"ANTHROPIC"` when `COOKNOTE_ANALYZER=claude`, otherwise `null`. The form shows the notice only when it is not `null` (FR-008) |

## Changed: entry rules on `POST /submissions` and `PUT /submissions/{id}`

In addition to the per-field rules, the three texts together must not exceed `maxEntryCharacters`
code points (FR-009). Otherwise the answer is 400 `VALIDATION_FAILED` with this error:

```json
{ "field": "entry", "code": "TOO_LONG", "message": "Use at most 12,000 characters in total (now 12,345)." }
```

Per-field errors and this one are reported together. Neither the daily limit nor the budget ever
refuses `POST` or `PUT`: the entry is stored and the analysis decides (spec Q1).

## Changed: `SubmissionResponse`

```json
"failure": { "kind": "DAILY_LIMIT_REACHED" },
"retry": { "allowed": false, "availableInSeconds": 5400, "blockedBy": "DAILY_LIMIT",
           "retriesUsed": 1, "maxRetries": 5 }
```

| Member | Change |
|---|---|
| `failure.kind` | Adds `DAILY_LIMIT_REACHED`. `BUDGET_REACHED` failures report `ANALYSER_UNAVAILABLE`; `REFUSED` reports `ANALYSIS_FAILED` |
| `retry.blockedBy` *(new)* | `null` when `allowed`; otherwise `BUDGET`, `DAILY_LIMIT`, `COOLDOWN` or `RETRY_LIMIT`, in that order of precedence (research R18) |
| `retry.availableInSeconds` | Seconds until the blocking reason ends: cooldown as before; `DAILY_LIMIT`, until the oldest counted attempt of the last 24 h is 24 h old; `BUDGET`, until 00:00 UTC on the 1st of next month (raising the budget can end it sooner); `null` for `RETRY_LIMIT` |

`retry` is still present for `FAILED` only. `retriesUsed` never counts an attempt stopped by a limit.

## Changed: `POST /submissions/{id}/retry`

Checked in this order, before anything changes. Each refusal records no attempt and uses no retry:

| Status | Code | When |
|---|---|---|
| 503 | `ANALYSIS_PAUSED` *(new)* | The month's budget is used up. Members `resumesAt` (ISO instant, 00:00 UTC on the 1st of next month); header `Retry-After` in seconds |
| 429 | `DAILY_ANALYSIS_LIMIT_REACHED` *(new)* | The owner has used `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER` attempts in the last 24 h. Members `availableAt` (ISO instant) and `retryAfterSeconds`; header `Retry-After` |
| 429 | `RETRY_NOT_YET_AVAILABLE` | Unchanged (cooldown) |
| 409 | `RETRY_LIMIT_REACHED` | Unchanged |

## Error codes added

| Code | Status | `detail` |
|---|---|---|
| `ANALYSIS_PAUSED` | 503 | "AI analysis is paused until 1 January. It may resume sooner if the budget is raised." (month name in English, from `resumesAt`) |
| `DAILY_ANALYSIS_LIMIT_REACHED` | 429 | "You have reached today's limit of 20 analyses. You can retry after 14:30 UTC." (the screen shows `availableAt` in local time instead) |

## Events logged (logger `cooknote.submission`)

New events: `ANALYSIS_BLOCKED_BUDGET`, `ANALYSIS_BLOCKED_DAILY_LIMIT`, `RETRY_REFUSED` (existing,
now also for the two new refusals). As before: IDs, status, attempt number and category only.
