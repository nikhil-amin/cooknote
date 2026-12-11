# Quickstart: Saved Recipes (Bookmarks)

This is how to prove the feature works. Commands are the ones in `CLAUDE.md`.

- API: [contracts/bookmarks-api.md](contracts/bookmarks-api.md).
- Screens: [contracts/ui-screens.md](contracts/ui-screens.md).
- Schema: [data-model.md](data-model.md).

## Prerequisites

- Docker Desktop running, then `docker compose up -d --wait` (root).
- A root `.env` created from `.env.example`. This feature adds **no new settings**.
- `npm ci` and `npx playwright install chromium` in `frontend/`, once.
- An existing local database migrates to version 8 on the next backend start (new empty `bookmark`
  table).

## Automated checks

| Directory | Command | Expect |
|---|---|---|
| `backend/` | `.\mvnw verify` | All unit tests and Testcontainers ITs pass, Spotless is clean, Flyway is at version 8 |
| `frontend/` | `npm run lint`, `npm run format:check`, `npm test`, `npm run build` | All pass |
| `frontend/` | `npm run test:e2e` (backend on 8080 and `npm run dev` running) | All specs pass, including `saved-recipes.spec.ts` |

## Success criteria ↔ tests

| SC | Test | What it proves |
|---|---|---|
| SC-001 | e2e `saved-recipes.spec.ts` (timed step) | From another user's public recipe, one click on Save, then Saved in the navigation shows the recipe, in under 5 s |
| SC-002 | `BookmarkPerformanceIT` | 100,000 bookmarks in total, 1,000 for one user over 1,000 public recipes. First, middle and last Saved pages each answer in < 1 s (95th percentile of 20 runs). `EXPLAIN` shows `bookmark_user_saved_idx` in use |
| SC-003 | `BookmarkConsistencyIT` | Users B and C save three of A's recipes. After make-private, recipe delete and A's account deletion, 0 `bookmark` rows reference the affected recipes, and B's and C's Saved lists leave them out. Making the private one public again leaves its bookmarks at 0 |
| SC-004 | `BookmarkConsistencyIT` (races) | 20 rounds each of save ∥ make-private and save ∥ delete in parallel threads: afterwards no `bookmark` row references a private or missing recipe, and each save answered either 200 (and its bookmark was then removed) or 404 |
| SC-005 | `BookmarkApiIT` | Saving one's own recipe (409), a private, unknown or malformed recipe (404) creates no row; a second save creates no second row; no endpoint reveals or removes another user's bookmark; 401 without a session, 403 without CSRF |
| SC-006 | e2e `saved-recipes.spec.ts` | Journeys 3–6 with two browser contexts: B saves A's public recipe; A edits its name and B's Saved shows the new name; A makes it private and B's Saved no longer lists it; A publishes a second recipe, B saves it, A deletes it and B's Saved no longer lists it |
| SC-007 | `SensitiveLoggingIT` (extended) | A unique marker in a saved recipe's name never appears in captured logs during save, list, remove and make-private |
| SC-008 | e2e `accessibility.spec.ts`, `keyboard.spec.ts` (extended) | Zero axe violations on Saved (with cards and empty) and on a public recipe with the save control (both states). Save, open Saved, open a card and remove it with the keyboard only; focus after removal lands on the next card |

Other tests:

- **Unit**: `KeysetCursorTest` (moved from `ExploreCursorTest`; same cases), `BookmarkListQueryTest`
  (size range, cursor errors, `toString` with no user data).
- **Integration**:
  - `BookmarkApiIT` also covers: repeat save keeps the first `savedAt`; `DELETE` of a never-saved or
    already removed bookmark is 204; `GET /{id}` for saved, unsaved, private and unknown; exact JSON
    members; `Cache-Control: no-store`; log events.
  - `BookmarkListIT`: order by saved time with ties by recipe ID; paging with `size=3` returns every
    bookmark once; removing cards between pages skips and repeats nothing; an edit and a username
    change show on the next read (FR-007, FR-PRF-04); a private recipe never listed even if a row
    were inserted directly (guard in the query).
  - `BookmarkConsistencyIT` also covers: the saver's account deletion removes only their bookmarks;
    make-private of a recipe with no bookmarks; `PUBLIC` → `PUBLIC` publishes no event.
  - Existing ITs extended: `FlywayMigrationIT` (version 8, FKs and indexes present), `ApiDocsIT`
    (bookmark operations documented), `ExploreListIT` (cursors still accepted after the codec move),
    `RecipeVisibilityIT` (make-private with bookmarks), `AccountDeletionIT` (bookmarks both ways).
- **Component** (Vitest): `savedApi`, `SavedPage` (states, paging, remove and focus, error on one
  card), `SavedCard`, `SaveRecipeButton` (loading, save, remove, anonymous link with `returnTo`,
  unavailable, error), `PublicRecipeView` (control present, "Back to Saved"), `RecipeUnavailable`,
  `AppNav` (Saved), `returnTo` (`/saved`), `useInfiniteScroll` (moved).

## Manual check (optional)

1. Start the database, backend and frontend. Register **asha** and **ben** in two browsers.
2. As asha, add a recipe, save the draft, and make it public.
3. As ben, open Explore, open asha's recipe, choose **Save**: the view shows "Saved". Open **Saved**:
   the recipe is listed "by asha".
4. As asha, rename the recipe. As ben, reload Saved: the new name shows.
5. As asha, make it private and confirm. As ben, reload Saved: the empty state shows.
6. Signed out, open any public recipe: **Log in to save** returns to the same recipe after login,
   not yet saved.
