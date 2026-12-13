# Contract: Submissions API (feature 010)

This contract **supersedes** `specs/003-ai-recipe-creation/contracts/submissions-api.md`, and the
changes feature 008 made to it in `specs/008-recipe-photos/contracts/photos-api.md` (the save with a
photo). The common rules are unchanged:
- every path is under `/api/v1`, with the session cookie;
- every `POST`, `PUT` and `DELETE` needs `X-XSRF-TOKEN`;
- 401 `NOT_AUTHENTICATED` and 403 `CSRF_TOKEN_INVALID`;
- role `USER` is required (009);
- errors are RFC 9457 problem details with a `code` (ADR-0014);
- every response has `Cache-Control: no-store`.

Every endpoint acts on the caller's own submissions only. An unknown submission, another user's,
and a malformed ID all answer **404 `SUBMISSION_NOT_FOUND`**.

## Shared response: `SubmissionResponse`

```json
{
  "id": "6f1c…",
  "status": "FAILED",
  "title": "Paneer masala",
  "ingredients": "200 g paneer\n2 onions\n3 tomatoes\na little oil",
  "method": "Heat the oil, add mustard seeds…",
  "version": 3,
  "photo": { "width": 1600, "height": 1200,
             "thumbnailUrl": "/api/v1/photos/…/thumbnail", "displayUrl": "/api/v1/photos/…/display" },
  "submittedAt": "2026-12-13T09:15:02Z",
  "statusChangedAt": "2026-12-13T09:15:04Z",
  "editable": true,
  "lockReason": null,
  "failure": { "kind": "ANALYSIS_FAILED" },
  "retry": { "allowed": false, "availableInSeconds": 38, "retriesUsed": 1, "maxRetries": 5 },
  "recipeId": null
}
```

| Member | Present | Meaning |
|---|---|---|
| `status` | always | `PENDING_ANALYSIS`, `PROCESSING`, `FAILED` or `SAVED` |
| `title`, `ingredients` | always | Exactly as stored. `null` only for entries created before feature 010 |
| `method` | always | Exactly as stored |
| `version` | always | Must be sent back with an edit |
| `photo` | always | `RecipePhoto` (008 shape) or `null` |
| `editable` | always | `true` when an edit or delete would be accepted now |
| `lockReason` | always | `null` when editable; otherwise `ANALYSING` (`PROCESSING`), `RETRY_LIMIT_REACHED` (`FAILED` at the limit; delete still allowed) or `SAVED` |
| `failure` | `FAILED` only | `kind`: `ANALYSIS_FAILED` or `ANALYSER_UNAVAILABLE` (as in 003; a content rule failure at save is `ANALYSIS_FAILED`) |
| `retry` | `FAILED` only | As in 003 (cooldown and limit of the **Retry** action) |
| `recipeId` | `SAVED` only | The recipe created by analysis |

The `draft` member is removed.

## Entry fields (create and edit)

| Field | Rules | Codes |
|---|---|---|
| `title` | Required, not blank, ≤ 200 code points | `REQUIRED`, `TOO_LONG`, `TEXT_INVALID` |
| `ingredients` | Required, not blank, ≤ 5,000 | `REQUIRED`, `TOO_LONG`, `TEXT_INVALID` |
| `method` | Required, not blank, ≤ 10,000 | `REQUIRED`, `TOO_LONG`, `TEXT_INVALID` |

`TEXT_INVALID` is for U+0000 or a lone surrogate. Texts are stored exactly as sent, not trimmed.
All errors are reported together in one 400 `VALIDATION_FAILED` response.

## `POST /submissions` — Add recipe

There are two forms:
- `application/json`: `{ "title": "…", "ingredients": "…", "method": "…" }`
- `multipart/form-data`: part `entry` (`application/json`, the same body) and optional part `photo`
  (JPEG, PNG or WebP, ≤ 5 MB, ≤ 40 MP).

The texts are checked first, then the photo is checked and converted, outside any transaction.
Only when both pass are the entry and its photo stored, in one transaction, and the entry queued.

| Status | Code | When |
|---|---|---|
| 201 | — | `SubmissionResponse` with `PENDING_ANALYSIS`; `Location: /api/v1/submissions/{id}` |
| 400 | `VALIDATION_FAILED` | Entry field errors (also `entry` `REQUIRED` when the multipart part is missing) |
| 400/413/415/503 | `PHOTO_*` | As in 008. Nothing is stored |

## `GET /submissions?page=0&size=20` — In review group

The caller's `PENDING_ANALYSIS`, `PROCESSING` and `FAILED` entries, newest first. `size` is 1–50,
default 20; `page` is ≥ 0. Out-of-range values answer 400.

```json
{
  "items": [
    { "id": "6f1c…", "status": "PROCESSING", "title": "Paneer masala",
      "photo": { "thumbnailUrl": "…", "displayUrl": "…", "width": 1600, "height": 1200 },
      "submittedAt": "2026-12-13T09:15:02Z" }
  ],
  "page": 0, "size": 20, "hasMore": false
}
```

`title` is the entry's title. For an entry created before feature 010, it is the first 120 code
points of the method, with `…` when cut. `textPreview` is removed.

## `GET /submissions/{id}`

| Status | Code | When |
|---|---|---|
| 200 | — | `SubmissionResponse` in any status. Polled by the form page |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown or not owned |

## `PUT /submissions/{id}` — Save changes (new)

`multipart/form-data`:
- part `entry` (`application/json`): `{ "title", "ingredients", "method", "version", "removePhoto" }`.
  `removePhoto` is optional and defaults to `false`;
- optional part `photo`, which replaces the current photo.

Sending `photo` and `removePhoto: true` together is 400 (`removePhoto` `INVALID`). Field checks and
photo work happen before the transaction. The update is one conditional statement (research R2).

| Status | Code | When |
|---|---|---|
| 200 | — | `SubmissionResponse`. A `PENDING_ANALYSIS` entry stays `PENDING_ANALYSIS`; a `FAILED` one becomes `PENDING_ANALYSIS` and uses one retry, with no cooldown |
| 400 | `VALIDATION_FAILED` | Field errors; `version` `REQUIRED` |
| 400/413/415/503 | `PHOTO_*` | Nothing changed |
| 409 | `SUBMISSION_LOCKED` | The entry is `PROCESSING`; `currentStatus` member |
| 409 | `SUBMISSION_ALREADY_SAVED` | `recipeId` member |
| 409 | `RETRY_LIMIT_REACHED` | `FAILED` with no retries left |
| 409 | `SUBMISSION_VERSION_CONFLICT` | `version` is not the current one |
| 404 | `SUBMISSION_NOT_FOUND` | |

## `DELETE /submissions/{id}` — Delete (new)

| Status | Code | When |
|---|---|---|
| 204 | — | Entry, attempts and photo removed; photo files removed after commit |
| 409 | `SUBMISSION_LOCKED` | `PROCESSING` |
| 409 | `SUBMISSION_ALREADY_SAVED` | `recipeId` member. Delete the recipe instead |
| 404 | `SUBMISSION_NOT_FOUND` | |

## `POST /submissions/{id}/retry`

Unchanged from 003. In the 409 `SUBMISSION_STATUS_CONFLICT` case, `currentStatus` can only be
`SAVED` now.

## Removed

`POST /submissions/{id}/recipe`, in both the JSON and the multipart form. The route no longer exists
(404).

## Photos (change to `specs/008-recipe-photos/contracts/photos-api.md`)

`GET /photos/{photoId}/{display|thumbnail}` also serves the photo of an unfinished entry, to that
entry's owner only (`Cache-Control: private`). Anyone else, administrators included, gets the same
404 `PHOTO_NOT_FOUND` as for any refusal.

## Error codes added or changed by this feature

| Code | Status | `detail` |
|---|---|---|
| `SUBMISSION_LOCKED` | 409 | "The AI is reviewing this recipe right now. You can edit it once it is saved." |
| `SUBMISSION_VERSION_CONFLICT` | 409 | "This recipe was changed somewhere else. Reload to see the latest version." |
| `RETRY_LIMIT_REACHED` | 409 | "This recipe has reached its retry limit. You can delete it and add it again." (wording changed) |
| `SUBMISSION_ALREADY_SAVED` | 409 | "This recipe has already been saved." |

## Events logged (logger `cooknote.submission`)

Events: `SUBMITTED`, `ENTRY_EDITED`, `ENTRY_DELETED`, `ANALYSIS_STARTED`, `ANALYSIS_SUCCEEDED`,
`RECIPE_CREATED`, `ANALYSIS_FAILED`, `ANALYSIS_INTERRUPTED`, `STALE_RESULT_DISCARDED`,
`RETRY_REQUESTED`, `RETRY_REFUSED`, `ADMIN_RETRY_REQUESTED`. Each logs IDs, status, attempt number
and category only, never text.
