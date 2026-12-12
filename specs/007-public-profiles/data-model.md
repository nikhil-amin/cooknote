# Data Model: Public User Profiles

No new tables or columns. A profile is derived from `user_account` (feature 002) and `recipe`
(features 003 to 005) at read time (spec Key Entities, research R5).

## Migration V9

`V9__recipe_owner_public_index.sql` adds one index (research R6):

| Index | Table | Columns | Predicate | Serves |
|---|---|---|---|---|
| `recipe_owner_public_published_idx` | `recipe` | `owner_id, published_at DESC, id DESC` | `visibility = 'PUBLIC'` | Profile recipe list (order and keyset cursor) and the published-recipe count |

Existing indexes used unchanged: `user_account_username_lower_uq` (002) for the case-insensitive
username lookup.

## Derived views

### ProfileSummary

| Field | Source | Rule |
|---|---|---|
| `username` | `user_account.username` | As stored (letter case as the user typed it) |
| `publishedRecipeCount` | `count(*)` of `recipe` rows with `owner_id = user.id AND visibility = 'PUBLIC'` | Read in the same statement as the user; private and deleted recipes never counted (FR-003) |

Found by `lower(username) = lower(:username) AND role = 'USER'` (research R3, R4). No row → 404
`PROFILE_NOT_FOUND`.

### ProfileRecipeCard

`recipe.dto.PublicRecipeSummary`, unchanged from 005: `id`, `name`, `classification`,
`totalMinutes`, `creatorUsername`. Only `visibility = 'PUBLIC'` rows of the user, ordered
`published_at DESC, id DESC`.

### ProfileRecipesQuery (validated request)

| Field | Rule | Error |
|---|---|---|
| `cursor` | Optional; a `KeysetCursor` (`published_at`, `id`) | 400 `VALIDATION_FAILED`, field `cursor` |
| `size` | Optional; default 20, 1 to 50 | 400 `VALIDATION_FAILED`, field `size` |

### Avatar (frontend only)

| Part | Rule |
|---|---|
| `character` | First character of the username, upper-cased |
| `colourPair` | Index `(sum of lowercase username's char codes) mod 3` into three Warm Cookbook pairs (research R9) |

## Invariants

- **I-1** (FR-003, FR-PRF-02): No profile response lists or counts a recipe whose `visibility` is not
  `PUBLIC` at the moment of the statement. Enforced by the `WHERE` clause of both queries.
- **I-2** (FR-006): No profile response contains `user_account.id`, `role`, `created_at`, `version` or
  any recipe field outside `PublicRecipeSummary`. Enforced by the DTO shapes.
- **I-3** (FR-007, FR-012): A deleted account, an unknown username, a reserved name and a malformed
  value that reaches the application give 404 bodies with the same members and the same `status`,
  `code`, `title` and `detail`. Only `instance` differs: it echoes the request path, which the caller
  already knows, so it reveals nothing.

## State changes that affect a profile

No new transactions. Existing operations change what the next read returns:

| Operation (feature) | Effect on the next profile read |
|---|---|
| Make public (005) | Recipe listed first (newest `published_at`), count + 1 |
| Make private (005, 006) | Recipe not listed, count − 1 |
| Delete recipe (004) | Recipe not listed, count − 1 if it was public |
| Change username (002) | Profile found only under the new name; cards carry the new name |
| Delete account (002, cascades 004–006) | Profile not found |
