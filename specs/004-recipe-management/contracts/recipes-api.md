# Contract: Recipes API

All paths are under `/api/v1`. Common rules from the
[002 accounts-api contract](../../002-accounts-auth/contracts/accounts-api.md#common-rules)
apply unchanged:

- the session cookie;
- the `X-XSRF-TOKEN` header on every `PUT` and `DELETE`;
- 401 `NOT_AUTHENTICATED` and 403 `CSRF_TOKEN_INVALID`;
- RFC 9457 problem details with a `code` (ADR-0014);
- `Cache-Control: no-store` on every response.

Every endpoint requires a signed-in user and acts only on that user's recipes. A recipe that
does not exist, one owned by another user, and a malformed ID (not a UUID) all answer **404
`RECIPE_NOT_FOUND`** (FR-017, SC-007).

## `GET /api/v1/recipes` — My Recipes

Query parameters (all optional):

| Parameter | Values | Default | Errors (400 `VALIDATION_FAILED`, `errors[].field`) |
|---|---|---|---|
| `q` | Search text. Stripped; empty = no search | none | `q`: `TOO_LONG` (> 200 code points), `INVALID` (contains U+0000) |
| `classification` | `VEG`, `NON_VEG` | all | `classification`: `INVALID` |
| `sort` | `updated`, `newest`, `oldest`, `name` | `updated` | `sort`: `INVALID` |
| `page` | ≥ 0 | 0 | `page`: `OUT_OF_RANGE` |
| `size` | 1–50 | 20 | `size`: `OUT_OF_RANGE` |

The search is a case-insensitive substring match on the name, and every character matches
itself (research R3). The orders are given in research R2.

```json
{
  "items": [
    {
      "id": "0b9e…",
      "name": "Paneer Butter Masala",
      "classification": "VEG",
      "totalMinutes": 30,
      "updatedAt": "2026-12-10T09:20:11Z"
    }
  ],
  "page": 0,
  "size": 20,
  "hasMore": false
}
```

`totalMinutes` is `prepMinutes + cookMinutes` when both are set, otherwise `null` (research R8).

## Shared response: `RecipeResponse`

```json
{
  "id": "0b9e…",
  "name": "Paneer Butter Masala",
  "classification": "VEG",
  "ingredients": [
    { "name": "paneer", "quantity": "200", "unit": "g" },
    { "name": "salt", "quantity": "as required", "unit": null }
  ],
  "steps": ["Heat the butter.", "Add the paneer and cook for 10 minutes."],
  "prepMinutes": 10,
  "cookMinutes": 20,
  "totalMinutes": 30,
  "servings": "Serves 4",
  "createdAt": "2026-12-10T09:15:02Z",
  "updatedAt": "2026-12-10T09:20:11Z",
  "version": 3
}
```

Absent optional values are sent as `null`. Ingredients and steps are in saved order.

## `GET /api/v1/recipes/{id}` — Recipe details

| Status | Code | When |
|---|---|---|
| 200 | — | `RecipeResponse` |
| 404 | `RECIPE_NOT_FOUND` | Unknown, not owned, or malformed ID |

## `PUT /api/v1/recipes/{id}` — Edit recipe

The body is the 003 `RecipeContent` ([submissions-api.md, Save Recipe](../../003-ai-recipe-creation/contracts/submissions-api.md#post-apiv1submissionsidrecipe--save-recipe))
plus the `version` that was loaded:

```json
{
  "name": "Paneer Butter Masala",
  "classification": "VEG",
  "ingredients": [{ "name": "paneer", "quantity": "250", "unit": "g" }],
  "steps": ["Heat the butter.", "Add the paneer."],
  "prepMinutes": 10,
  "cookMinutes": null,
  "servings": null,
  "version": 3
}
```

Unknown members are ignored. Strings are trimmed, and an empty optional string is stored as
`null`, exactly as in Save Recipe.

| Status | Code | When |
|---|---|---|
| 200 | — | `RecipeResponse` with the new values, the new `updatedAt` and the new `version` |
| 400 | `VALIDATION_FAILED` | Field errors as in the 003 Save field errors table, plus `version`: `REQUIRED`. Nothing changed |
| 409 | `RECIPE_VERSION_CONFLICT` | `version` is not the current version, or a simultaneous edit won (research R5). Nothing changed |
| 404 | `RECIPE_NOT_FOUND` | Unknown, not owned, malformed ID, or deleted meanwhile |

When a request has both validation errors and a stale version, the conflict is reported first,
because the user must reload before fixing fields.

## `DELETE /api/v1/recipes/{id}` — Delete recipe

No body. In one transaction it deletes the recipe with its ingredients and steps, and its source
submission with that submission's analysis attempts (FR-015, research R6).

| Status | Code | When |
|---|---|---|
| 204 | — | Deleted |
| 404 | `RECIPE_NOT_FOUND` | Unknown, not owned, malformed ID, or already deleted (including the loser of a simultaneous delete) |

After a delete, `GET /api/v1/submissions/{sourceSubmissionId}` answers 404 `SUBMISSION_NOT_FOUND`.

## Error codes added by this feature

| Code | Status | `detail` (shown to the user) |
|---|---|---|
| `RECIPE_NOT_FOUND` | 404 | "This recipe could not be found." |
| `RECIPE_VERSION_CONFLICT` | 409 | "This recipe was changed somewhere else. Reload it to see the latest version." |

## Events logged

- Logger `cooknote.recipe`: one INFO line per event, `event=… recipeId=… userId=…`. Events:
  `RECIPE_UPDATED`, `RECIPE_UPDATE_CONFLICT`, `RECIPE_DELETED`.
- Logger `cooknote.submission` (existing) gains `SOURCE_SUBMISSION_DELETED` with
  `submissionId` and `userId`.
- Recipe names, contents and search text are never logged (FR-019).

## OpenAPI

The four operations appear in the generated OpenAPI document under the tag "Recipes"
(NFR-DEV-04); `ApiDocsIT` checks them.
