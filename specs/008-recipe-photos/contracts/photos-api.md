# Contract: Recipe Photos API

> **Superseded in part by feature 010** — see the
> [010 contract](../../010-guided-recipe-creation/contracts/submissions-api.md). A photo is chosen on Add Recipe and belongs to the entry until the recipe is saved; there is no multipart save request.

**Feature**: 008-recipe-photos | Base path `/api/v1` | Errors are RFC 9457 problem details with a
`code` member (ADR-0014). State-changing requests need the session cookie and the `X-XSRF-TOKEN`
header, as everywhere else.

## Accepted uploads (FR-006, FR-007)

| Rule | Value |
|---|---|
| Size | ≤ 5,242,880 bytes (5 MiB) |
| Declared type (`Content-Type` of the part) | `image/jpeg`, `image/png`, `image/webp` |
| Content | Must be the declared format, still (not animated), decodable |
| Pixel dimensions | Each side ≤ 12,000 px; width × height ≤ 40,000,000 |

## Error codes added by this feature

| Status | `code` | `detail` (shown to the user) |
|---|---|---|
| 413 | `PHOTO_TOO_LARGE` | "This photo is larger than 5 MB. Choose a smaller photo." |
| 415 | `PHOTO_UNSUPPORTED_TYPE` | "This file is not a supported photo. Use a JPEG, PNG or WebP image." |
| 400 | `PHOTO_INVALID_IMAGE` | "This photo could not be read. It may be damaged. Choose another photo." |
| 400 | `PHOTO_DIMENSIONS_TOO_LARGE` | "This photo's dimensions are too large. Choose a photo of at most 40 megapixels." |
| 404 | `PHOTO_NOT_FOUND` | "This photo could not be found." |
| 503 | `PHOTO_PROCESSING_BUSY` | "Too many photos are being processed right now. Try again in a moment." Nothing was stored; the same request may be sent again (research R14) |

Existing codes reused: `RECIPE_NOT_FOUND` (404), `VALIDATION_FAILED` (400), `NOT_AUTHENTICATED`
(401), `CSRF_TOKEN_INVALID` (403), and the submission save codes of feature 003.

## `RecipePhoto` object

```json
{
  "thumbnailUrl": "/api/v1/photos/6f1c…/thumbnail",
  "displayUrl": "/api/v1/photos/6f1c…/display",
  "width": 1600,
  "height": 1200
}
```

`width` and `height` are the display version's pixel size. The member is `null` when the recipe has
no photo.

## Changed responses (additive)

A `photo` member (`RecipePhoto | null`) is added to:

| Response | Endpoints |
|---|---|
| `RecipeResponse` | `GET`/`PUT /recipes/{id}` |
| `RecipeSummary` | `GET /recipes` (My Recipes) |
| `PublicRecipeSummary` | `GET /public/recipes` (Explore), `GET /bookmarks` (Saved), `GET /public/profiles/{username}/recipes` |
| `PublicRecipeResponse` | `GET /public/recipes/{id}` |

Paging, ordering, filters and every other member are unchanged.

---

## `POST /submissions/{id}/recipe` — save a draft, optionally with a photo (changed)

Existing endpoint (003 `contracts/submissions-api.md`). It now accepts two request formats:

| `Content-Type` | Body |
|---|---|
| `application/json` | Unchanged: the reviewed draft |
| `multipart/form-data` | Part `recipe` (`application/json`): the same draft body. Part `photo` (optional): the image file |

When a photo is sent, the submission is first checked to be the caller's and `ANALYSIS_READY`
(404 / 409 as below), so no image work is done for anyone else's or an unsavable submission
(FR-014). All or nothing (FR-002): the photo is then validated and processed. If it is rejected, the response
is the photo error, nothing is saved and the submission stays `ANALYSIS_READY`. Otherwise the recipe,
the submission's `SAVED` status and the photo are stored in one transaction.

| Status | Meaning |
|---|---|
| 201 | Saved, as today (`{ recipeId, submission }`); the recipe has the photo if one was sent |
| 400 / 413 / 415 / 503 | Photo error from the table above, or `VALIDATION_FAILED` for draft fields or a missing `recipe` part |
| 404, 409 | Unchanged submission errors (not found, not ready, already saved) |

---

## `PUT /recipes/{id}/photo` — add or replace the photo (new)

Owner only (FR-014). `multipart/form-data` with one part `photo`. Ownership is checked before the
upload is looked at: another user's or an unknown recipe is `RECIPE_NOT_FOUND` whatever was sent.

| Status | Body / meaning |
|---|---|
| 200 | `{ "photo": RecipePhoto, "updatedAt": "<instant>" }`. The previous photo, if any, stops being served immediately and its files are deleted after commit (FR-005) |
| 400 | `VALIDATION_FAILED` with field `photo` `REQUIRED` when the part is missing; `PHOTO_INVALID_IMAGE`; `PHOTO_DIMENSIONS_TOO_LARGE` |
| 413 / 415 | `PHOTO_TOO_LARGE` / `PHOTO_UNSUPPORTED_TYPE` |
| 503 | `PHOTO_PROCESSING_BUSY`: no image job slot became free within 30 s; the existing photo is unchanged |
| 404 | `RECIPE_NOT_FOUND`: unknown or malformed ID, or another user's recipe |

The recipe `version` is not sent and not changed; `updatedAt` changes (FR-004). Simultaneous calls
run one after the other; the last to finish wins (FR-005). `Cache-Control: no-store`.

## `DELETE /recipes/{id}/photo` — remove the photo (new)

Owner only. No body.

| Status | Meaning |
|---|---|
| 204 | The photo was removed (files deleted after commit, `updatedAt` set), or there was none (nothing changed) |
| 404 | `RECIPE_NOT_FOUND` |

---

## `GET /photos/{photoId}/{variant}` — the image (new)

Open to everyone; the session is used when present. `variant` is `display` or `thumbnail`.

| Caller | Recipe | Result |
|---|---|---|
| Anyone, signed in or not | `PUBLIC` | 200, `Cache-Control: private, max-age=300` |
| The recipe's owner | `PRIVATE` | 200, `Cache-Control: private, no-store` |
| Anyone else | `PRIVATE` | 404 `PHOTO_NOT_FOUND` |
| Anyone | Photo replaced, removed or deleted; unknown or malformed ID; unknown variant | 404 `PHOTO_NOT_FOUND` |

A 200 response is `Content-Type: image/webp` with `Content-Length` and
`X-Content-Type-Options: nosniff`, and no `ETag`, `Last-Modified`, `Set-Cookie` or metadata in the
image. All 404s are identical apart from the request path (FR-013, SC-005).

## Security configuration change

`GET /api/v1/photos/**` is added to the anonymous `permitAll` list. Every other new endpoint stays
behind `.anyRequest().authenticated()`, and its ownership check is in the service (BR-10).

## Configuration added (`.env.example`, 001 `contracts/configuration.md`)

| Setting | Required | Default | Secret | Read by | Meaning |
|---|---|---|---|---|---|
| `COOKNOTE_PHOTO_STORAGE_DIR` | no | `../data/photos` | no | backend | Folder for recipe photo files; relative to the backend's working directory (feature 008) |

Fixed values (not settings, Constitution II): 5 MiB per photo, 6 MiB per request, 12,000 px and
40 MP dimension limits, 2 concurrent image jobs with a wait of at most 30 s for a slot, a sweep every
hour with a 1-hour grace period.
