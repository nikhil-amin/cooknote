# Contract: Public Recipes API (Explore and the public view)

These endpoints are new and are under `/api/v1/public/recipes`.

- **No session is needed.** `SecurityConfig` permits `GET /api/v1/public/**` for everyone
  (research R5). A signed-in caller gets exactly the same answer as an anonymous one.
- **Methods**: only `GET` is offered. Any other method is 405, or 401/403 under the normal rules.
  These calls never create a session.
- **Responses** have `Cache-Control: no-store` (FR-006) and use RFC 9457 problem details with a
  `code` (ADR-0014).
- **Only public recipes**: every response includes recipes whose visibility is `PUBLIC` at the
  time of the request, and nothing else.
- **Fields never present**: no response contains an owner ID, `version`, `createdAt`,
  `updatedAt`, source submission ID or submission text (FR-009, SC-006).

## `GET /api/v1/public/recipes` — Explore

Query parameters (all optional):

| Parameter | Values | Default | Errors (400 `VALIDATION_FAILED`, `errors[].field`) |
|---|---|---|---|
| `q` | Search text. Stripped; empty = no search | none | `q`: `TOO_LONG` (> 200 code points), `INVALID` (contains U+0000) |
| `classification` | `VEG`, `NON_VEG` | all | `classification`: `INVALID` |
| `cursor` | A `nextCursor` from an earlier page | first page | `cursor`: `INVALID` (not a cursor this server produced) |
| `size` | 1–50 | 20 | `size`: `OUT_OF_RANGE` |

- **Search**: a case-insensitive substring match on the name. Every character matches itself
  (`%` and `_` included), as in My Recipes (research R8).
- **Order**: `publishedAt` descending, then `id` descending (FR-013). There is no sort parameter.
- **Paging** (research R7): `nextCursor` is the cursor for the next page, or `null` when there
  are no more. A recipe that stays public during paging appears exactly once across the pages.
  A recipe that is made private during paging does not appear on later pages. A recipe published
  during paging appears after a reload.

```json
{
  "items": [
    {
      "id": "0b9e…",
      "name": "Paneer Butter Masala",
      "classification": "VEG",
      "totalMinutes": 30,
      "creatorUsername": "asha_cooks"
    }
  ],
  "nextCursor": "MTc2NTQ0…"
}
```

`totalMinutes` follows the 004 rule: the sum when both durations are set, otherwise `null`.
`creatorUsername` is the creator's current username (FR-PRF-04).

## `GET /api/v1/public/recipes/{id}` — Public recipe view

| Status | Code | When |
|---|---|---|
| 200 | — | `PublicRecipeResponse` |
| 404 | `RECIPE_NOT_FOUND` ("This recipe could not be found.") | Private, unknown, malformed or deleted. The same answer in every case, for every caller (research R9) |

```json
{
  "id": "0b9e…",
  "name": "Paneer Butter Masala",
  "classification": "VEG",
  "ingredients": [
    { "name": "paneer", "quantity": "200", "unit": "g" }
  ],
  "steps": ["Heat the butter.", "Add the paneer and cook for 10 minutes."],
  "prepMinutes": 10,
  "cookMinutes": 20,
  "totalMinutes": 30,
  "servings": "Serves 4",
  "creatorUsername": "asha_cooks",
  "publishedAt": "2026-12-11T08:00:00Z"
}
```

Absent optional values are `null`. Ingredients and steps are in saved order.

## Logging

Public reads are not logged. The search text is never logged (FR-023).

## OpenAPI

Both operations appear under the tag "Explore" and are documented as needing no authentication
(`ApiDocsIT`).
