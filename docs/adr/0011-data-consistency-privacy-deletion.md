# ADR-0011: Data consistency for privacy changes, deletion and bookmarks

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

Business rules BR-04 to BR-06 require privacy changes, recipe deletion and account
deletion to remove bookmarks atomically, and photos to be deleted with their recipes.
The database is transactional; the photo filesystem is not.

## Decision

### Referential integrity

- `bookmark.recipe_id` → `recipe.id` with `ON DELETE CASCADE`.
- `bookmark.user_id`, `recipe.owner_id`, `submission.owner_id` → `user.id` with
  `ON DELETE CASCADE`.
- Unique constraint on `(bookmark.user_id, bookmark.recipe_id)`.

### Make private (BR-04)

One transaction:
1. Lock the recipe row (`SELECT … FOR UPDATE`) and verify ownership.
2. Set visibility `PRIVATE` and clear the published timestamp.
3. Delete all bookmarks for the recipe.

### Create bookmark

One transaction that locks the recipe row in shared mode (`FOR SHARE`) and inserts only if
the recipe is `PUBLIC` and not owned by the bookmarking user. Because "make private" takes
an exclusive lock, a bookmark can never be created on a recipe that is concurrently being
made private.

### Delete recipe (BR-05)

1. One transaction: lock and verify ownership, delete the recipe (bookmarks cascade),
   publish an internal "photo removed" event.
2. After commit, delete the photo files. Failures are logged and left for the orphan sweep.

*Note (2026-12-10):* the recipe's source submission and that submission's analysis attempts are
deleted in the same transaction as the recipe (owner decision in
`specs/004-recipe-management/spec.md`, Clarifications). The recipe capability publishes a
`RecipeDeleted` event inside the transaction, after the recipe row is flushed; the submission
capability deletes the submission in a synchronous listener, and its attempts cascade. Later
features attach to the same event (photo files after commit). See
`specs/004-recipe-management/research.md` (R6). The rest of this decision is unchanged.

### Delete account (BR-06)

1. One transaction: verify password, delete the user row (recipes, submissions, attempts
   and bookmarks cascade, including other users' bookmarks to this user's recipes), and
   delete all of the user's sessions (in the same transaction when sessions are stored in
   JDBC).
2. After commit, delete the user's photo files.
3. Admin audit events keep the deleted user's ID only, never personal data.

### Photo storage consistency

- Uploads write the file first, then record it in the database. Replacing a photo
  updates the database first, then deletes the old file after commit.
- A periodic orphan sweep removes files with no database reference after a grace period.

### Concurrent edits

- Recipes carry an optimistic-locking version; a stale edit fails with a conflict rather
  than silently overwriting.

## Consequences

- No reader can see a private or deleted recipe in another user's Saved list.
- File deletion is eventually consistent; orphans are bounded and cleaned automatically.

## Alternatives considered

- Soft delete: rejected; the requirements demand permanent deletion.
- Deleting files inside the transaction: rejected; cannot be rolled back.
