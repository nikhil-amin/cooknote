# Data Model: Recipe Management

**Feature**: `004-recipe-management` | **Spec**: [spec.md](spec.md) | **Research**: [research.md](research.md)

This feature adds **no tables and no columns**. It reads, updates and deletes the tables that
feature 003 created ([003 data-model.md](../003-ai-recipe-creation/data-model.md)). It adds one
migration that changes indexes only.

## recipe (existing, V5)

| Column | Type | Notes for this feature |
|---|---|---|
| `id` | uuid PK | Stable; used in `/recipes/:id` (BR-02). Never changes |
| `owner_id` | uuid NOT NULL → `user_account` ON DELETE CASCADE | Every statement filters on it (R7). Never changes |
| `source_submission_id` | uuid NOT NULL UNIQUE → `submission` (NO ACTION) | Never changes on edit. Its submission is deleted with the recipe (R6) |
| `name` | varchar(200) NOT NULL, not blank | Editable; searched and sorted case-insensitively |
| `classification` | varchar(10) `VEG`/`NON_VEG` | Editable; filtered |
| `prep_minutes`, `cook_minutes` | integer NULL, 0–10,080 | Editable; NULL = "Not specified". Total is derived (R8) |
| `servings` | varchar(100) NULL | Editable |
| `created_at` | timestamptz NOT NULL | Never changes; sorts `newest`/`oldest` |
| `updated_at` | timestamptz NOT NULL | Set from the `Clock` on every successful edit; sort `updated` |
| `version` | bigint NOT NULL | Optimistic lock (R5); sent to and returned by the API |

## recipe_ingredient, recipe_step (existing, V5)

Unchanged. An edit replaces each list completely. The `position` order column is rewritten from
0, so the order shown is the order saved. Rows go with their recipe (`ON DELETE CASCADE`, and
JPA removes element-collection rows on delete).

## submission, analysis_attempt (existing, V4)

Unchanged. When a recipe is deleted, its source submission row is deleted in the same
transaction (R6), and its `analysis_attempt` rows cascade. A `SAVED` submission has no other
way out. Account deletion is unchanged: every row still cascades from `user_account` (003
FR-029).

## Migration V6__recipe_list_indexes.sql

```sql
DROP INDEX recipe_owner_idx;
CREATE INDEX recipe_owner_updated_idx ON recipe (owner_id, updated_at DESC, id DESC);
CREATE INDEX recipe_owner_created_idx ON recipe (owner_id, created_at, id);
CREATE INDEX recipe_owner_name_idx    ON recipe (owner_id, lower(name), created_at, id);
```

Each index leads with `owner_id`, so each one also serves ownership lookups and the cascade from
`user_account` that `recipe_owner_idx` served. Each matches one sort order in research R2. No
trigram index (R4).

## Operations and their transactions

| Operation | Transaction | Guards |
|---|---|---|
| List | Read-only | `owner_id` filter; whitelisted `ORDER BY`; `LIMIT size+1` |
| Details | Read-only | `id` and `owner_id` |
| Edit | One read-write transaction | `id` and `owner_id`; request `version` = current version; `@Version` on flush; `RecipeContentRules` (SAVE mode) |
| Delete | One read-write transaction | `SELECT … FOR UPDATE` on `id` and `owner_id`; delete recipe (children) → flush → `RecipeDeleted` → delete submission (`id` and `owner_id`; attempts cascade) |

## Non-persistent models

- **`RecipeListQuery`** (record): `ownerId`, `q` (stripped; null when empty), `classification`
  (`VEG`, `NON_VEG` or null for all), `sort` (`RecipeSort`), `page` (≥ 0), `size` (1–50).
- **`RecipeSort`** (enum): `UPDATED` (default), `NEWEST`, `OLDEST`, `NAME`. Each holds its SQL
  `ORDER BY` clause and its API value (`updated`, `newest`, `oldest`, `name`).
- **`RecipeDeleted`** (record, Spring application event): `recipeId`, `ownerId`,
  `sourceSubmissionId`. It is published inside the delete transaction (R6).
- **`RecipeContent`** (existing record, 003): the edit body without `version`; validated and
  normalised by `RecipeContentRules`.
