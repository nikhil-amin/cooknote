# Contract: Recipes API changes (owner endpoints)

This contract extends the [004 recipes API](../../004-recipe-management/contracts/recipes-api.md).
Its common rules are unchanged: a session is required, the `X-XSRF-TOKEN` header goes on every
`PUT` and `DELETE`, errors are RFC 9457 problem details with a `code`, every response has
`Cache-Control: no-store`, and a foreign, unknown or malformed ID is **404 `RECIPE_NOT_FOUND`**.

## `RecipeResponse` (changed)

There are two new members. Every other member is unchanged.

```json
{
  "id": "0b9e…",
  "name": "Paneer Butter Masala",
  "…": "…",
  "updatedAt": "2026-12-10T09:20:11Z",
  "version": 3,
  "visibility": "PUBLIC",
  "publishedAt": "2026-12-11T08:00:00Z"
}
```

| Member | Values |
|---|---|
| `visibility` | `PRIVATE` or `PUBLIC` |
| `publishedAt` | Time the recipe last became Public; `null` while `PRIVATE` |

It is returned by `GET` and `PUT /api/v1/recipes/{id}`. Save Recipe (003) and its response are
unchanged; the recipe it creates is `PRIVATE` with `publishedAt: null`.

## `RecipeSummary` in `GET /api/v1/recipes` (changed)

It gains `visibility` (`PRIVATE` or `PUBLIC`) for the My Recipes label (FR-007). The query
parameters and order are unchanged.

## `PUT /api/v1/recipes/{id}` (unchanged contract, clarified)

An edit never changes `visibility` or `publishedAt`. Members with those names in the body are
ignored, like any other unknown member. A visibility change does not change `version`, so an edit
loaded before a visibility change still saves (FR-004).

## `PUT /api/v1/recipes/{id}/visibility` — Make public / Make private (new)

```json
{ "visibility": "PUBLIC" }
```

| Status | Code | When |
|---|---|---|
| 200 | — | `RecipeVisibilityResponse` (below); the visibility is now the requested one |
| 400 | `VALIDATION_FAILED` | `visibility`: `REQUIRED` (missing or null) or `INVALID` (any other value). Nothing changed |
| 404 | `RECIPE_NOT_FOUND` | Unknown, not owned, malformed ID, or deleted |
| 401 / 403 | `NOT_AUTHENTICATED` / `CSRF_TOKEN_INVALID` | As in 002 |

```json
{ "id": "0b9e…", "visibility": "PUBLIC", "publishedAt": "2026-12-11T08:00:00Z" }
```

- **`PRIVATE` → `PUBLIC`**: `publishedAt` is set to the current time.
- **`PUBLIC` → `PRIVATE`**: `publishedAt` becomes `null`. From the moment this response is sent,
  the public endpoints answer 404 and Explore leaves the recipe out (FR-006).
- **Same visibility as now**: 200 with the current values. Nothing changes, and an existing
  `publishedAt` is kept (FR-003).
- **Unchanged**: `version`, `updatedAt` and the content (FR-004).
- **Concurrency**: the operation runs in one transaction under a row lock (research R3,
  ADR-0011).

## Events logged

On the `cooknote.recipe` logger, `event=… recipeId=… userId=…`, the new events are:

- `RECIPE_PUBLISHED`;
- `RECIPE_MADE_PRIVATE`;
- `RECIPE_VISIBILITY_UNCHANGED`.

No recipe content and no search text is logged (FR-023).

## OpenAPI

The new operation appears under the tag "Recipes" (`ApiDocsIT`).
