# Research: Saved Recipes (Bookmarks)

Decisions for [plan.md](plan.md). Each entry gives the decision, why, and what else was
considered. "Spec" means [spec.md](spec.md); "005 R*n*" means
[005 research](../005-publishing-explore/research.md).

## R1. Where the code lives

- **Decision**: A new capability package `com.nikhilamin.cooknote.bookmark`. It owns the `bookmark`
  table, the save/remove/list use cases, its controller, DTOs, errors and event log. Dependencies
  point one way: `bookmark` → `recipe` (the `RecipeMadePrivate` event and the `PublicRecipeSummary`
  DTO). `recipe` never refers to `bookmark`; it publishes events.
- **Rationale**: Constitution I (capability packages). A bookmark is a user's own thing with its own
  lifecycle and rules (only other users' public recipes, at most one per recipe), not a recipe
  property. Keeping `recipe` unaware of bookmarks avoids a package cycle, as `submission` already
  does with `RecipeDeleted` (ADR-0011 note).
- **Alternatives considered**: Inside `recipe`: `RecipeService` would gain a second owner concept
  (the saving user) and the package would keep growing with every recipe-related feature.

## R2. Storing bookmarks

- **Decision**: Migration `V8__bookmark.sql` creates `bookmark (user_id, recipe_id, created_at)`:
  - primary key `(user_id, recipe_id)`: at most one bookmark per user and recipe (FR-002), and the
    unique constraint ADR-0011 asks for;
  - `user_id` → `user_account(id)` and `recipe_id` → `recipe(id)`, both `ON DELETE CASCADE`
    (ADR-0011, BR-05, BR-06);
  - index `bookmark_user_saved_idx (user_id, created_at DESC, recipe_id DESC)` for the Saved order
    and keyset paging;
  - index `bookmark_recipe_idx (recipe_id)` for removing a recipe's bookmarks on make-private and
    for the cascade from `recipe`.

  No surrogate ID, no copy of any recipe field (FR-002), no visibility or "removed" flag.
- **Rationale**: The natural key is the business rule. Cascades make recipe deletion and account
  deletion remove bookmarks in the same statement as the parent row, whatever code path deletes it
  (FR-012–FR-014, Constitution VI).
- **Alternatives considered**: A `uuid` primary key plus a unique constraint: an extra column and
  index that nothing uses. Soft-deleting bookmarks to restore them on republish: rejected by the
  spec (US4 scenario 2) and by BR-04.

## R3. Saving: lock, check, insert

- **Decision**: `PUT /api/v1/bookmarks/{recipeId}`. One transaction (ADR-0011 "Create bookmark"):
  1. `SELECT owner_id, visibility FROM recipe WHERE id = :id FOR SHARE`.
  2. No row, or not `PUBLIC` → 404 `RECIPE_NOT_FOUND` (the same answer as an unknown ID, FR-001).
     `owner_id` is the caller → 409 `BOOKMARK_OWN_RECIPE`.
  3. `INSERT … ON CONFLICT (user_id, recipe_id) DO NOTHING`, then read the stored `created_at`.
     A repeat save returns the original saved time (FR-002, idempotent).
- **Rationale**: Make private locks the recipe row with `PESSIMISTIC_WRITE`, which Hibernate on
  PostgreSQL issues as `FOR NO KEY UPDATE`. `FOR SHARE` conflicts with it, so a save and a
  make-private on the same recipe are serialised: either the save commits first and make-private
  then deletes the new bookmark, or make-private commits first and the save sees `PRIVATE`. The
  foreign key's own `FOR KEY SHARE` would **not** conflict with `FOR NO KEY UPDATE`, so the explicit
  `FOR SHARE` is required. Deletion takes a full row lock and is serialised the same way (FR-014).
- **Alternatives considered**:
  - `POST /api/v1/bookmarks` with a body: a `PUT` on the bookmark's own address is naturally
    idempotent (spec edge case "Save pressed twice").
  - Rely on the foreign key and a later check: leaves a window where a bookmark to a private recipe
    exists after both transactions commit.
  - 403 or 422 for one's own recipe: the owner can see the recipe, so "not found" would be untrue;
    409 says the request conflicts with the recipe's state, and the code makes it explicit.

## R4. Removing bookmarks when a recipe is made private

- **Decision**: `recipe` publishes a new event `RecipeMadePrivate(recipeId, ownerId)` inside the
  make-private transaction, after the visibility update and only when the visibility actually
  changed. A synchronous listener `BookmarkCleanup` in `bookmark` runs
  `DELETE FROM bookmark WHERE recipe_id = :id` in that transaction and logs
  `BOOKMARKS_REMOVED_RECIPE_PRIVATE` with the recipe ID and count (FR-011, FR-017).
- **Rationale**: Same pattern as `RecipeDeleted` → `SourceSubmissionCleanup` (ADR-0011 note). A
  listener failure rolls the visibility change back, so BR-04 holds. 005 R4 deferred this event
  until a listener existed; this feature adds the listener.
- **Alternatives considered**: `RecipeService` deleting from `bookmark` directly: `recipe` would know
  the `bookmark` table. A database trigger on `recipe.visibility`: hides a business rule in SQL and
  is untested from Java.

## R5. Removing bookmarks on recipe and account deletion

- **Decision**: No code. The `ON DELETE CASCADE` foreign keys (R2) remove bookmarks when the recipe
  row is deleted (004's delete path) or the user row is deleted (002's account deletion, which
  cascades to the user's recipes and their bookmarks, and to the user's own bookmarks). The existing
  `RECIPE_DELETED` and `ACCOUNT_DELETE` log entries cover them; no count is logged (spec FR-017,
  amended at plan time, see plan "Owner decisions" item 2).
- **Rationale**: ADR-0011 prescribes cascades; they are atomic by construction and cover every
  deletion path. Counting would need the bookmark rows read before the parent is deleted, which
  means either `recipe`/`account` knowing the `bookmark` table or a new "about to delete" event, for
  a log line only.
- **Alternatives considered**: A pre-delete event per capability to count and delete bookmarks
  explicitly: more code, a new event in `account` (which publishes none today), and the cascade is
  still needed as the safety net.

## R6. Saved list query and paging

- **Decision**: `GET /api/v1/bookmarks?cursor=&size=`. One SQL statement:
  `bookmark b JOIN recipe r ON r.id = b.recipe_id AND r.visibility = 'PUBLIC' JOIN user_account u
  ON u.id = r.owner_id WHERE b.user_id = :user [AND (b.created_at, b.recipe_id) < (:t, :id)]
  ORDER BY b.created_at DESC, b.recipe_id DESC LIMIT :size + 1`.
  Keyset paging with an opaque cursor, as Explore (005 R7). Size 1–50, default 20.
  Items are `PublicRecipeSummary` (the Explore card shape), so the card shows the current name,
  classification, total time and username (FR-007).
- **Rationale**:
  - The `PUBLIC` join condition is a second guard for FR-006 / FR-014, at no cost.
  - Keyset paging keeps "no repeat, no skip" when the user removes cards between pages (spec edge
    case) and avoids deep `OFFSET`.
  - One statement, no N+1 (NFR-PERF-02); the username is read by join as in Explore (005 R6).
- **Alternatives considered**:
  - Page numbers like My Recipes: removing a card shifts later pages, so one recipe would be
    skipped.
  - Ask `recipe` for summaries by ID list: two round trips and the order must be re-applied in
    Java.

## R7. The cursor codec

- **Decision**: Move the `(Instant, UUID)` base64url codec from `recipe.ExploreCursor` to a shared
  `shared/web/KeysetCursor` record. `ExploreQuery` and the new `BookmarkListQuery` both use it; the
  wire format is unchanged, so Explore cursors already in clients keep working.
- **Rationale**: Two identical codecs would drift. The codec has no recipe knowledge, so it belongs
  in `shared/web` next to `FieldError`.
- **Alternatives considered**: A copy in `bookmark`: duplicated parsing and tests. `bookmark` using
  `recipe.ExploreCursor`: it is package-private, and making it public would export a recipe detail.

## R8. The saved state on a recipe

- **Decision**: `GET /api/v1/bookmarks/{recipeId}` (signed in) answers
  `{ "recipeId", "saved": true|false, "savedAt" }`. The public recipe endpoint is unchanged. For an
  unknown or private recipe it answers `saved: false`; since bookmarks to such recipes never exist,
  this reveals nothing.
- **Rationale**: The public API stays caller-independent and anonymous (005 R5: "everyone gets the
  same answer"), and `recipe` stays unaware of bookmarks. A signed-in non-owner already makes two
  requests for a shared link (005 decision 2); this adds one small request, in parallel.
- **Alternatives considered**: A `saved` field on `GET /api/v1/public/recipes/{id}` when a session
  exists: makes the public endpoint caller-dependent and couples `recipe` to `bookmark`. Loading the
  whole Saved list to find one recipe: unbounded.

## R9. Removing a bookmark

- **Decision**: `DELETE /api/v1/bookmarks/{recipeId}` → 204, whether or not a bookmark existed
  (FR-004, idempotent). It deletes only `WHERE user_id = :caller AND recipe_id = :id`, so no user can
  touch another's bookmark. The recipe's visibility is not checked: a user may always remove their
  own reference.
- **Rationale**: The spec edge cases ask for "succeeds without changing anything". Answering 404
  for a missing bookmark would make a double click show an error.
- **Alternatives considered**: 404 when nothing was removed: see above.

## R10. Errors and logging

- **Decision**:
  - Errors (ADR-0014): `RECIPE_NOT_FOUND` 404 (reused, for unknown, malformed, private or deleted
    recipes), `BOOKMARK_OWN_RECIPE` 409, `VALIDATION_FAILED` 400 for `cursor`/`size`. 401 and 403
    (CSRF) as everywhere.
  - A `BookmarkEventLog` on logger `cooknote.bookmark` takes an event, IDs and an optional count —
    never names or content (FR-017, SC-007). Events: `BOOKMARK_SAVED`, `BOOKMARK_ALREADY_SAVED`,
    `BOOKMARK_REFUSED_OWN_RECIPE`, `BOOKMARK_REFUSED_NOT_FOUND`, `BOOKMARK_REMOVED`,
    `BOOKMARK_REMOVE_NOTHING`, `BOOKMARKS_REMOVED_RECIPE_PRIVATE`.
- **Rationale**: Mirrors `RecipeEventLog` (005 R14). Reusing `RECIPE_NOT_FOUND` keeps the frontend's
  "no longer available" handling in one place.

## R11. Frontend structure

- **Decision**:
  - New `features/saved/`: `savedApi.ts`, `SavedPage.tsx` (route `/saved`, signed in),
    `SavedCard.tsx` (card plus Remove from Saved), `SaveRecipeButton.tsx` (the toggle on the public
    view, or the "Log in to save" link for anonymous visitors).
  - `PublicRecipeView` renders `SaveRecipeButton` and, when opened from Saved, a "Back to Saved"
    link instead of "Back to Explore". `RecipeUnavailable` offers the same way back (FR-010).
  - `useInfiniteScroll` moves from `features/explore` to `components/`, now shared by two screens.
  - `AppNav` gains Saved after Explore (FR-018); `safeReturnTo` allows `/saved`. `/recipes/:id` is
    already allowed, so `/login?returnTo=/recipes/<id>` works today (FR-005).
- **Rationale**: Same split as `features/explore`. The owner view never shows a Save control because
  `RecipePage` only renders `PublicRecipeView` for non-owners (FR-005).
- **Alternatives considered**: Putting Saved inside `features/explore`: different screen, different
  owner, different API.

## R12. Remove from a Saved card: list and focus

- **Decision**: On success the card is removed from the loaded list without reloading, the cursor is
  kept (keyset, so the next page is still right), an in-app status message is announced, and focus
  moves to the next card's link, else the previous card's, else the empty-state heading (spec US2
  scenario 2, FR-019). While the request runs, that card's button is disabled (FR-020).
- **Rationale**: Reloading would lose the user's scroll position and focus. Keyset paging makes local
  removal safe.

## R13. Save / Remove toggle on the public view

- **Decision**: No `aria-pressed`. A button labelled **Save** or **Remove from Saved**
  plus visible text "Saved" when saved, with the accessible name including the recipe name where
  needed. Before the saved state loads the button is disabled with "Checking…". On `RECIPE_NOT_FOUND`
  the view switches to `RecipeUnavailable`. On 401 the existing session-ended handling applies.
- **Rationale**: A label that changes is clearer to screen readers than a pressed state whose meaning
  depends on the label (FR-019, "saved state conveyed in words").
- **Alternatives considered**: A toggle with `aria-pressed` and a fixed "Save" label: the action of
  pressing it again ("unsave") is not obvious.

## R14. Testing approach

- **Decision**:
  - Unit: `BookmarkListQueryTest` (size and cursor validation), `KeysetCursorTest` (moved from
    `ExploreCursorTest`).
  - Testcontainers ITs: `BookmarkApiIT` (save/remove/state/list, idempotency, own/private/unknown,
    other user's bookmarks, CSRF, 401, field shape); `BookmarkListIT` (order, paging with removals
    between pages, private and deleted recipes never listed, live edits and username changes);
    `BookmarkConsistencyIT` (make-private, delete recipe, delete creator account, delete saver
    account remove exactly the right bookmarks; republish does not restore; parallel save vs
    make-private and save vs delete, 20 rounds, never a bookmark to a private or deleted recipe);
    `BookmarkPerformanceIT` (SC-002); extensions to `FlywayMigrationIT` (version 8),
    `SensitiveLoggingIT`, `ApiDocsIT`, `ExploreListIT` (cursor still valid).
  - Component tests for every new or changed component; e2e `saved-recipes.spec.ts` for journeys
    3–6; `accessibility.spec.ts` and `keyboard.spec.ts` extended (SC-008).
- **Rationale**: Constitution III; every SC is mapped in [quickstart.md](quickstart.md).

## R15. Dependencies and settings

- **Decision**: No new libraries, no new settings, no new PostgreSQL extension.
- **Rationale**: Everything needed (JDBC client, event publishing, `IntersectionObserver`) is
  already in use.
