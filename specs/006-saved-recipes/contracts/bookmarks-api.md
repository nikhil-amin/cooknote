# Contract: Bookmarks API (Saved recipes)

These endpoints are new and are under `/api/v1/bookmarks`.

- **Signed in only.** No `SecurityConfig` change: everything outside the permitted list already
  requires a session (`anyRequest().authenticated()`). Without a session: 401
  `NOT_AUTHENTICATED`.
- **CSRF**: `PUT` and `DELETE` need the `X-XSRF-TOKEN` header, as every other unsafe call; without it
  403.
- **The caller's own bookmarks only.** No endpoint takes a user ID; every statement filters by the
  session's internal user ID (FR-004, FR-015).
- **Responses** have `Cache-Control: no-store` and use RFC 9457 problem details with a `code`
  (ADR-0014).
- `{recipeId}` is a UUID. A malformed one is answered as an unknown recipe (404
  `RECIPE_NOT_FOUND`) on `PUT`, as `saved: false` on `GET`, and as 204 on `DELETE`.

## `PUT /api/v1/bookmarks/{recipeId}` — save

No body. Idempotent (research R3).

| Situation | Status | Body |
|---|---|---|
| Recipe public, owned by someone else, not yet saved | 200 | Bookmark state, `savedAt` = now |
| Already saved | 200 | Bookmark state with the original `savedAt` |
| Unknown, malformed, private or deleted recipe | 404 | `RECIPE_NOT_FOUND` |
| The caller's own recipe (public or private) | 409 | `BOOKMARK_OWN_RECIPE`, "You can't save your own recipe." |

```json
{ "recipeId": "0b9e…", "saved": true, "savedAt": "2026-12-11T10:15:30.123456Z" }
```

## `DELETE /api/v1/bookmarks/{recipeId}` — remove

No body. Always 204, whether or not the caller had saved the recipe, and whatever the recipe's
visibility (research R9). Only the caller's bookmark is affected.

## `GET /api/v1/bookmarks/{recipeId}` — saved state

200 with the bookmark state. When the caller has not saved the recipe, or it is unknown, private or
deleted: `{ "recipeId": "…", "saved": false, "savedAt": null }` (research R8).

## `GET /api/v1/bookmarks` — the Saved list

Query parameters (all optional):

| Parameter | Values | Default | Errors (400 `VALIDATION_FAILED`, `errors[].field`) |
|---|---|---|---|
| `cursor` | A `nextCursor` from an earlier page | first page | `cursor`: `INVALID` |
| `size` | 1–50 | 20 | `size`: `OUT_OF_RANGE` |

- **Contents**: the caller's bookmarks whose recipe is public at the time of the request; never a
  private or deleted recipe (FR-006).
- **Order**: saved time descending, then recipe ID descending. No sort, search or filter parameters
  (spec Q2).
- **Paging** (research R6): `nextCursor` for the next page, or `null`. A bookmark kept during paging
  appears exactly once; one removed during paging does not appear on later pages.
- **Items**: the Explore card shape (`PublicRecipeSummary`, 005
  [public-recipes-api.md](../../005-publishing-explore/contracts/public-recipes-api.md)) with the
  recipe's current values.

```json
{
  "items": [
    {
      "id": "0b9e…",
      "name": "Paneer Butter Masala",
      "classification": "VEG",
      "totalMinutes": 45,
      "creatorUsername": "asha_cooks"
    }
  ],
  "nextCursor": "MTc2NTQ0…"
}
```

Never present: owner ID, `version`, `createdAt`, `updatedAt`, submission data, other users'
bookmarks, save counts.

## Changed behaviour of existing endpoints

| Endpoint | Change |
|---|---|
| `PUT /api/v1/recipes/{id}/visibility` with `PRIVATE` (005) | When the recipe was public, every bookmark to it is deleted in the same transaction (FR-011). Response unchanged |
| `PUT /api/v1/recipes/{id}/visibility` with `PUBLIC` | Unchanged; earlier bookmarks are not restored |
| `DELETE /api/v1/recipes/{id}` (004) | Bookmarks to the recipe are deleted by cascade in the same transaction (FR-012). Response unchanged |
| `POST /api/v1/account/deletion` (002) | The user's bookmarks and all bookmarks to the user's recipes are deleted by cascade (FR-013). Response unchanged |

## Error codes added by this feature

| Code | Status | When |
|---|---|---|
| `BOOKMARK_OWN_RECIPE` | 409 | Saving one's own recipe |

## Log events (`cooknote.bookmark`, INFO, IDs only)

`BOOKMARK_SAVED`, `BOOKMARK_ALREADY_SAVED`, `BOOKMARK_REFUSED_OWN_RECIPE`,
`BOOKMARK_REFUSED_NOT_FOUND`, `BOOKMARK_REMOVED`, `BOOKMARK_REMOVE_NOTHING` with `recipeId` and
`userId`; `BOOKMARKS_REMOVED_RECIPE_PRIVATE` with `recipeId`, `userId` (the owner) and `count`.
