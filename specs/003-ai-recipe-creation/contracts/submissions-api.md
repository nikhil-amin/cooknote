# Contract: Submissions API

> **Superseded in part by feature 010** — see the
> [010 contract](../../010-guided-recipe-creation/contracts/submissions-api.md). Submissions take a title, ingredients and method, can be edited and deleted while unfinished, and are saved as a private recipe automatically; the save endpoint and the draft are gone.

All paths are under `/api/v1`. Common rules from
[002 accounts-api contract](../../002-accounts-auth/contracts/accounts-api.md#common-rules)
apply unchanged: session cookie, `X-XSRF-TOKEN` on every `POST`, 401 `NOT_AUTHENTICATED`, 403
`CSRF_TOKEN_INVALID`, RFC 9457 problem details with a `code` (ADR-0014), and
`Cache-Control: no-store` on every response.

Every endpoint requires a signed-in user and acts only on that user's submissions. A
submission that does not exist and one owned by another user both answer **404
`SUBMISSION_NOT_FOUND`** (FR-026, SC-008). A malformed ID (not a UUID) also answers 404.

## Shared response: `SubmissionResponse`

```json
{
  "id": "6f1c…",
  "status": "FAILED",
  "originalText": "I take two onions and three tomatoes…",
  "submittedAt": "2026-12-10T09:15:02Z",
  "statusChangedAt": "2026-12-10T09:15:04Z",
  "failure": { "kind": "ANALYSIS_FAILED" },
  "retry": {
    "allowed": false,
    "availableInSeconds": 38,
    "retriesUsed": 1,
    "maxRetries": 5
  },
  "draft": null,
  "recipeId": null
}
```

| Member | Present | Meaning |
|---|---|---|
| `status` | always | One of the five statuses (FR-005) |
| `originalText` | always | Exactly as stored (FR-003, FR-014) |
| `failure` | `FAILED` only | `kind`: `ANALYSIS_FAILED` (output rejected or malformed) or `ANALYSER_UNAVAILABLE` (timeout, rate limit, provider error, interrupted). Never the technical category or detail (FR-014) |
| `retry` | `FAILED` only | `allowed`: retry possible now. `availableInSeconds`: seconds until allowed (0 when allowed; `null` when the limit is reached). `retriesUsed` / `maxRetries`: owner retries (FR-016, FR-017) |
| `draft` | `ANALYSIS_READY` only | `Draft` object, see [analyzer-contract.md](analyzer-contract.md#output-schema) |
| `recipeId` | `SAVED` only | ID of the saved recipe |

Absent members are sent as `null`.

## `POST /api/v1/submissions` — Analyse Recipe

Body: `{ "text": "…" }`. The text is stored exactly as sent.

| Status | Code | When |
|---|---|---|
| 201 | — | `SubmissionResponse` with `PENDING_ANALYSIS`; `Location: /api/v1/submissions/{id}` |
| 400 | `VALIDATION_FAILED` | `text` field: `REQUIRED` (missing or only whitespace), `TEXT_TOO_LONG` (> 10,000 code points), `TEXT_INVALID` (contains U+0000) |

## `GET /api/v1/submissions?page=0&size=20`

The caller's submissions in `PENDING_ANALYSIS`, `PROCESSING`, `FAILED` and `ANALYSIS_READY`,
newest first (FR-020). `size` 1–50, default 20; `page` ≥ 0, default 0. Out-of-range values
answer 400 `VALIDATION_FAILED`.

```json
{
  "items": [
    {
      "id": "6f1c…",
      "status": "PROCESSING",
      "submittedAt": "2026-12-10T09:15:02Z",
      "textPreview": "I take two onions and three tomatoes, chop them finely. Heat some oil, add mustard seeds and curry leaves. Then add…"
    }
  ],
  "page": 0,
  "size": 20,
  "hasMore": false
}
```

`textPreview` is the first 120 code points of the original text, with `…` appended when cut.

## `GET /api/v1/submissions/{id}`

| Status | Code | When |
|---|---|---|
| 200 | — | `SubmissionResponse`, any status |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown or not owned |

This is the endpoint the screens poll (research R13).

## `POST /api/v1/submissions/{id}/retry` — Retry Analysis

No body.

| Status | Code | When |
|---|---|---|
| 202 | — | Retry accepted: `SubmissionResponse` with `PENDING_ANALYSIS` |
| 200 | — | The submission is already `PENDING_ANALYSIS` or `PROCESSING` (for example a simultaneous retry won): `SubmissionResponse` with the current state; nothing changed (FR-015) |
| 429 | `RETRY_NOT_YET_AVAILABLE` | Cooldown still running. `retryAfterSeconds` member and `Retry-After` header (FR-016) |
| 409 | `RETRY_LIMIT_REACHED` | `maxRetries` owner retries already used (FR-017) |
| 409 | `SUBMISSION_STATUS_CONFLICT` | `ANALYSIS_READY` or `SAVED`; `currentStatus` member gives the current status (`status` stays the HTTP status, RFC 9457) |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown or not owned |

Since feature 009 an administrator can also retry a failed submission
(`specs/009-admin-area/contracts/admin-api.md`). Such an attempt has the trigger `ADMIN_RETRY`. It
does not count towards the owner's retries or cooldown, and owner responses are unchanged.

## `POST /api/v1/submissions/{id}/recipe` — Save Recipe

Body (`RecipeContent`, the reviewed draft without notes):

```json
{
  "name": "Paneer curry",
  "classification": "VEG",
  "ingredients": [
    { "name": "onions", "quantity": "two", "unit": null },
    { "name": "oil", "quantity": "some", "unit": null }
  ],
  "steps": ["Chop the onions and tomatoes finely.", "Heat some oil…"],
  "prepMinutes": null,
  "cookMinutes": 20,
  "servings": "Serves 4"
}
```

Unknown members (including `notes`) are ignored. Strings are trimmed; an empty optional string
is stored as `null`.

| Status | Code | When |
|---|---|---|
| 201 | — | `{ "recipeId": "…", "submission": SubmissionResponse }` with status `SAVED`; `Location: /api/v1/recipes/{recipeId}` is **not** sent (no recipe endpoint yet) |
| 400 | `VALIDATION_FAILED` | Field errors below; nothing saved |
| 409 | `SUBMISSION_ALREADY_SAVED` | Already `SAVED`; `recipeId` member gives the existing recipe (spec US1 scenario 11) |
| 409 | `SUBMISSION_STATUS_CONFLICT` | `PENDING_ANALYSIS`, `PROCESSING` or `FAILED`; `currentStatus` member |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown or not owned |

**Save field errors** (`errors[].field` uses paths):

| Field | Codes |
|---|---|
| `name` | `REQUIRED`, `TOO_LONG` (> 200) |
| `classification` | `REQUIRED`, `INVALID` (not `VEG`/`NON_VEG`) |
| `ingredients` | `TOO_FEW` (0), `TOO_MANY` (> 100) |
| `ingredients[i].name` | `REQUIRED`, `TOO_LONG` (> 200) |
| `ingredients[i].quantity`, `ingredients[i].unit` | `TOO_LONG` (> 100) |
| `steps` | `TOO_FEW` (0), `TOO_MANY` (> 100) |
| `steps[i]` | `REQUIRED`, `TOO_LONG` (> 2,000) |
| `prepMinutes`, `cookMinutes` | `INVALID` (not a whole number), `OUT_OF_RANGE` (< 0 or > 10,080) |
| `servings` | `TOO_LONG` (> 100) |

Lengths count Unicode code points.

## Error codes added by this feature

| Code | Status | `detail` (shown to the user) |
|---|---|---|
| `SUBMISSION_NOT_FOUND` | 404 | "This submission could not be found." |
| `SUBMISSION_STATUS_CONFLICT` | 409 | "This submission has changed. Refresh to see its current state." |
| `RETRY_NOT_YET_AVAILABLE` | 429 | "You can retry in N seconds." |
| `RETRY_LIMIT_REACHED` | 409 | "This submission has reached its retry limit. Copy your text into a new recipe to try again." |
| `SUBMISSION_ALREADY_SAVED` | 409 | "This recipe has already been saved." |

## Events logged (logger `cooknote.submission`)

One INFO line per event: `event=… submissionId=… userId=… attempt=… category=…` (members
omitted when not applicable). Events: `SUBMITTED`, `ANALYSIS_STARTED`, `ANALYSIS_SUCCEEDED`,
`ANALYSIS_FAILED`, `ANALYSIS_INTERRUPTED`, `STALE_RESULT_DISCARDED`, `RETRY_REQUESTED`,
`RETRY_REFUSED`, `RECIPE_SAVED`. Submission text, draft and recipe contents are never logged
(FR-028).
