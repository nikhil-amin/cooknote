# Data Model: Saved Recipes (Bookmarks)

Decisions are in [research.md](research.md) (R2–R6). Existing tables (`user_account`, `recipe`)
are unchanged.

## Migration V8: `bookmark`

`V8__bookmark.sql`:

| Column | Type | Null | Notes |
|---|---|---|---|
| `user_id` | `uuid` | no | The saving user (BR-01). FK → `user_account(id)` `ON DELETE CASCADE` |
| `recipe_id` | `uuid` | no | The saved recipe (BR-02). FK → `recipe(id)` `ON DELETE CASCADE` |
| `created_at` | `timestamptz` | no | Saved time, microsecond precision; the Saved order |

Constraints and indexes:

| Name | Definition | Serves |
|---|---|---|
| `bookmark_pkey` | `PRIMARY KEY (user_id, recipe_id)` | One bookmark per user and recipe (FR-002); idempotent save via `ON CONFLICT` |
| `bookmark_user_fk` | `user_id` → `user_account(id)` `ON DELETE CASCADE` | Saver's account deletion (FR-013) |
| `bookmark_recipe_fk` | `recipe_id` → `recipe(id)` `ON DELETE CASCADE` | Recipe deletion and creator's account deletion (FR-012, FR-013) |
| `bookmark_user_saved_idx` | `(user_id, created_at DESC, recipe_id DESC)` | Saved order and keyset paging (FR-006, FR-008, SC-002) |
| `bookmark_recipe_idx` | `(recipe_id)` | Make-private removal and the cascade from `recipe` (FR-011) |

Not stored, by design: any recipe field (FR-002), a surrogate ID, a "removed" flag (R2), save counts
(requirements §8).

Rules the database cannot express, enforced by the save transaction (R3):
- the recipe is `PUBLIC` when the bookmark is created;
- the recipe's owner is not the saving user.

## Invariants

1. **No bookmark to an unavailable recipe** (FR-014, BR-04): after any committed transaction, every
   `bookmark` row references a recipe with `visibility = 'PUBLIC'`. Held by: the save transaction's
   `FOR SHARE` check (R3), the make-private listener (R4), and the cascades (R5).
2. **No bookmark to one's own recipe** (FR-001): `bookmark.user_id <> recipe.owner_id`. Held by the
   save check. Ownership never changes (BR-01), so it cannot become false later.
3. **At most one bookmark per user and recipe** (FR-002): the primary key.

## Lifecycle of a bookmark

```text
                save (recipe PUBLIC, not own)
   (none) ───────────────────────────────────► SAVED
     ▲                                            │
     │  remove by its user              ──────────┤
     │  recipe made private (same tx)   ──────────┤
     │  recipe deleted (cascade)        ──────────┤
     │  creator's account deleted (cascade) ──────┤
     │  saver's account deleted (cascade)   ──────┘
     └────────────────────────────────────────────
```

A bookmark has no other state. It is never restored: a recipe made public again starts with no
bookmarks (spec US4 scenario 2).

## Transactions

| Operation | Transaction | Locks | Bookmark effect |
|---|---|---|---|
| Save (`PUT /bookmarks/{id}`) | New, in `BookmarkService` | `recipe` row `FOR SHARE` | Insert if absent |
| Remove (`DELETE /bookmarks/{id}`) | New | none beyond the delete | Delete the caller's row only |
| Make private (005, changed) | Existing `changeVisibility` transaction | `recipe` row `FOR NO KEY UPDATE` (existing) | `RecipeMadePrivate` → `BookmarkCleanup` deletes all rows for the recipe |
| Make public (005) | Existing | as above | None; no event |
| Delete recipe (004) | Existing | `recipe` row, then delete | Cascade |
| Delete account (002) | Existing | `user_account` row, then delete | Cascade (saver's rows, and rows to the user's recipes) |

## Read model: Saved page

Not stored. One statement (R6) returns, newest saved first, for the caller's bookmarks whose recipe
is public: recipe `id`, `name`, `classification`, total minutes (from `prep_minutes` and
`cook_minutes`, `Recipe.totalMinutes`), creator's current `username`, plus `created_at` for the next
cursor. Shape: `PublicRecipeSummary` (005). Page size 1–50, default 20.

## New event

`com.nikhilamin.cooknote.recipe.RecipeMadePrivate(UUID recipeId, UUID ownerId)`: published inside
the make-private transaction after the visibility update, only when the recipe was public. Synchronous
listeners run in that transaction.
