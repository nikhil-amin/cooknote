# Contract change: Admin API (feature 010)

Amends `specs/009-admin-area/contracts/admin-api.md`. Access rules, auditing, the throttle and
paging are unchanged.

## `GET /api/v1/admin/submissions`

- `status`: one of `PENDING_ANALYSIS`, `PROCESSING` or `FAILED`. `ANALYSIS_READY` is no longer a
  status, so it answers 400 `VALIDATION_FAILED` (field `status`, code `INVALID`), as `SAVED` does.
- Items: `textPreview` is replaced by `title`. That is the entry's title, or for an entry created
  before feature 010 the first 120 code points of its method with `…` when cut.

## `GET /api/v1/admin/submissions/{id}`

`originalText` is replaced by three members:

```json
{ "title": "Paneer masala", "ingredients": "200 g paneer\n2 onions…", "method": "Heat the oil…" }
```

`title` and `ingredients` are `null` only for entries created before feature 010. The details still
never contain a photo, draft or recipe member. Saved entries stay invisible (404).

## `POST /api/v1/admin/submissions/{id}/retry`

Unchanged. The 409 `SUBMISSION_STATUS_CONFLICT` case (formerly `ANALYSIS_READY`) can no longer
happen. When the analysis succeeds, the owner's recipe is saved privately (FR-SUB-08 as amended).
The administrator sees only that the entry has left the unfinished lists.

## `GET /api/v1/admin/dashboard`

Unchanged. "Pending" is `PENDING_ANALYSIS` + `PROCESSING`; "failed" is `FAILED`.
