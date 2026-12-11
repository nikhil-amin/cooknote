# Data Model: Publishing and Explore

The schema changes for [spec.md](spec.md) (Key Entities). Decisions are in
[research.md](research.md).

## recipe (existing, V5 and V6): two new columns

| Column | Type | Null | Rule |
|---|---|---|---|
| `visibility` | `varchar(10)` | no | `PRIVATE` (default) or `PUBLIC` (FR-001, BR-03) |
| `published_at` | `timestamptz` | yes | Set to the current time, truncated to microseconds, each time the recipe becomes Public; `NULL` while Private (FR-003) |

- **Constraints**:
  - `recipe_visibility_ck CHECK (visibility IN ('PRIVATE', 'PUBLIC'))`.
  - `recipe_published_at_ck CHECK ((visibility = 'PUBLIC') = (published_at IS NOT NULL))`.
- **Existing rows** become `PRIVATE` with `published_at NULL` through the column default
  (FR-001).
- **Not content**: neither column is part of `RecipeContent`. An edit (`PUT /recipes/{id}`)
  never writes them; the entity maps them with `updatable = false` (research R3). A visibility
  change never writes `version`, `updated_at` or any content column (FR-004).
- **Unchanged**: identifier, owner, source submission, content columns, `created_at`,
  `updated_at` and `version` keep their 004 meaning. Ingredients and steps (`recipe_ingredient`,
  `recipe_step`) are unchanged.

### State transitions

| From | Request | To | `published_at` | Logged event |
|---|---|---|---|---|
| `PRIVATE` | `PUBLIC` | `PUBLIC` | now | `RECIPE_PUBLISHED` |
| `PUBLIC` | `PRIVATE` | `PRIVATE` | `NULL` | `RECIPE_MADE_PRIVATE` |
| `PUBLIC` | `PUBLIC` | unchanged | unchanged | `RECIPE_VISIBILITY_UNCHANGED` |
| `PRIVATE` | `PRIVATE` | unchanged | unchanged (`NULL`) | `RECIPE_VISIBILITY_UNCHANGED` |

Only the owner can request a transition. A new recipe always starts `PRIVATE` (AI save, 003).

## user_account (existing, V2): read only

Public queries read only `username`, through a join on `recipe.owner_id` (research R6). Nothing
is written, and no other column leaves the database on the public path.

## Migration V7__recipe_visibility.sql

1. `ALTER TABLE recipe ADD COLUMN visibility varchar(10) NOT NULL DEFAULT 'PRIVATE'`,
   `ADD COLUMN published_at timestamptz`, and the two check constraints above.
2. `CREATE EXTENSION IF NOT EXISTS pg_trgm;` (research R8).
3. `CREATE INDEX recipe_public_published_idx ON recipe (published_at DESC, id DESC) WHERE
   visibility = 'PUBLIC';` This serves the Explore order and the keyset cursor.
4. `CREATE INDEX recipe_public_name_trgm_idx ON recipe USING gin (lower(name) gin_trgm_ops) WHERE
   visibility = 'PUBLIC';` This serves the Explore name search.

The 004 owner indexes stay; My Recipes queries are unchanged apart from reading `visibility`.

## Operations and their transactions

| Operation | Transaction | Concurrency |
|---|---|---|
| Change visibility | One transaction: `SELECT … FOR UPDATE` on the owner's row (404 otherwise); if the visibility differs, one SQL `UPDATE` of `visibility` and `published_at` (ADR-0011 "Make private") | The row lock orders it with deletes and other visibility changes. It does not touch `version`, so concurrent edits are unaffected (R3) |
| Edit (004, changed) | As in 004 | The Hibernate `UPDATE` no longer includes `visibility` and `published_at` (`updatable = false`), so an edit never reverts a visibility change |
| Delete (004) | Unchanged | Public or private alike; the recipe leaves Explore with its row |
| Account deletion (002/003) | Unchanged | Cascades remove the user's public recipes too |
| Explore page | Read-only, one statement | Keyset on `(published_at, id)`; a recipe made private between pages is not returned again, and none that stayed public is skipped (R7) |
| Public view | Read-only, one statement for the recipe and username, plus the two ordered collections | Filters on `visibility = 'PUBLIC'` in the same statement, so a committed make-private is never served afterwards (FR-006) |

## Non-persistent models

- **`RecipeVisibility`**: an enum, `PRIVATE` or `PUBLIC`; the API and database use the same
  words.
- **`ExploreQuery`**: the validated Explore request.
  - `q`: optional; stripped; at most 200 code points; no U+0000. Escaped into a `LIKE` pattern
    (R8).
  - `classification`: optional, `VEG` or `NON_VEG`.
  - `cursor`: optional, an `ExploreCursor`.
  - `size`: 1–50, default 20.
  - `toString()` omits `q`.
- **`ExploreCursor`**: `(publishedAt, id)`, encoded as base64url of `<epoch micros>.<uuid>`.
  Decoding rejects anything else with a field error on `cursor`.
- **Public recipe view**: the content, total time (derived, BR-09), the creator's current
  username and `publishedAt`. It never includes the owner ID, `version`, `createdAt`,
  `updatedAt`, or the source submission (FR-009).
