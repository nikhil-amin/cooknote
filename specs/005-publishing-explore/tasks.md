---

description: "Task list for feature 005 — Publishing and Explore"
---

# Tasks: Publishing and Explore

**Input**: Design documents from `specs/005-publishing-explore/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/recipes-api.md](contracts/recipes-api.md),
[contracts/public-recipes-api.md](contracts/public-recipes-api.md),
[contracts/ui-screens.md](contracts/ui-screens.md), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III).
- Each story starts with its tests, and they must fail before that story's implementation tasks
  are done.
- Backend integration tests use Testcontainers (`test` profile) and `MutableTestClock`, as in
  features 003 and 004. Never use `@DirtiesContext`.

**Organization**: Tasks are grouped by user story (spec.md):
- **US1**: publish a recipe and share it (P1)
- **US2**: browse and open public recipes in Explore (P1)
- **US3**: make a public recipe private again (P2)
- **US4**: find a public recipe by name and classification (P2)

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (a different file, and no dependency on an unfinished task).
- **[Story]**: The user story the task belongs to.
- Paths are from the repository root. Two abbreviations are used:
  - `…/cooknote/` means `backend/src/main/java/com/nikhilamin/cooknote/`;
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm a green baseline on the feature branch. There are no new dependencies or
settings (research R15).

- [X] T001 On branch `005-publishing-explore`, run:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`.

  Record any pre-existing failure verbatim before changing code.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Every story needs these:
- the V7 schema;
- the visibility enum and the entity mapping;
- visibility in the owner responses;
- the new log events;
- the anonymous permit rule;
- test helpers;
- the frontend types;
- the open-route layouts;
- the Explore navigation entry.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation

- [X] T002 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java`:
  - the schema is at version 7;
  - the `visibility` and `published_at` columns exist with their default and nullability
    (data-model.md `recipe.visibility`, `recipe.published_at`);
  - `recipe_visibility_ck` and `recipe_published_at_ck` refuse a bad value, and `PUBLIC` with a
    null time;
  - a recipe row inserted before V7 is `PRIVATE` with a null time (FR-001);
  - the `pg_trgm` extension exists;
  - `recipe_public_published_idx` and `recipe_public_name_trgm_idx` exist as partial indexes
    (data-model.md "Migration V7").
- [X] T003 [P] Create `…/cooknote-test/recipe/RecipeVisibilityTest.java`:
  - `PRIVATE` and `PUBLIC` parse;
  - null gives a `visibility` `REQUIRED` field error;
  - any other value, including lower case, gives `INVALID` (contracts/recipes-api.md visibility
    endpoint).
- [X] T004 [P] Extend `…/cooknote-test/recipe/RecipeApiIT.java` and `RecipeListIT.java`:
  - a newly saved recipe's `GET` shows `visibility: PRIVATE` and `publishedAt: null`;
  - My Recipes summaries carry `visibility`;
  - for a recipe made `PUBLIC` through the T013 helper, a `PUT` edit (with or without
    `visibility` and `publishedAt` members in the body) keeps the visibility and the published
    time unchanged (FR-004, research R3).
- [X] T005 [P] Extend `frontend/src/components/AppNav.test.tsx`:
  - the items are My Recipes, Explore, Add Recipe and Account, in that order;
  - Explore links to `/explore` and has `aria-current="page"` when active.
- [X] T006 [P] Create `frontend/src/components/PublicLayout.test.tsx` and
  `frontend/src/components/OpenLayout.test.tsx`:
  - PublicLayout has a skip link, a CookNote link to `/explore`, and Explore, Log in and Register
    links;
  - Log in links to `/login?returnTo=` with the current path and query;
  - OpenLayout shows the loading state while the session loads;
  - OpenLayout shows the main navigation when signed in and the public header when signed out.
- [X] T007 [P] Extend `frontend/src/features/recipes/MyRecipesPage.test.tsx`: each card shows
  "Public" or "Private" in text (FR-007).

### Implementation for the foundation

- [X] T008 Create `backend/src/main/resources/db/migration/V7__recipe_visibility.sql` exactly as
  data-model.md "Migration V7" describes, with:
  - the columns `recipe.visibility` and `recipe.published_at`, their checks and the default;
  - `CREATE EXTENSION IF NOT EXISTS pg_trgm`;
  - the two partial indexes.

  Add a header comment that traces to feature 005 and research R2 and R8.
- [X] T009 [P] Create `…/cooknote/recipe/RecipeVisibility.java`: an enum with `PRIVATE` and
  `PUBLIC`, and a static parser that returns the value or adds a `visibility` field error
  (`REQUIRED` or `INVALID`) to a list (data-model.md `RecipeVisibility`).
- [X] T010 Update `…/cooknote/recipe/Recipe.java`:
  - map `visibility` (as a `String` column `visibility`) and `publishedAt` with
    `updatable = false` (data-model.md `recipe.visibility`, `recipe.published_at`; research R3);
  - `create` sets `PRIVATE` and a null `publishedAt`;
  - add getters;
  - replace the "private by construction" class comment.
- [X] T011 Update `…/cooknote/recipe/dto/RecipeResponse.java` (add `visibility` and
  `publishedAt`), `…/cooknote/recipe/dto/RecipeSummary.java` (add `visibility`), and the list
  SELECT and row mapper in `…/cooknote/recipe/RecipeQueryRepository.java`
  (contracts/recipes-api.md).
- [X] T012 [P] Update `…/cooknote/recipe/RecipeEventLog.java`: add the events
  `RECIPE_PUBLISHED`, `RECIPE_MADE_PRIVATE` and `RECIPE_VISIBILITY_UNCHANGED` (research R14).
- [X] T013 [P] Extend `…/cooknote-test/recipe/RecipeTestSupport.java` with:
  - `setVisibility(recipeId, visibility, publishedAt)` through SQL;
  - `seedRecipes(ownerId, count, visibility, publishedFrom, classification, namePattern)` for
    bulk SQL inserts (recipe, one ingredient, one step), for the paging and performance ITs;
  - an anonymous `ApiClient` (no session, no CSRF).
- [X] T014 [P] Update `…/cooknote/shared/security/SecurityConfig.java`: permit
  `HttpMethod.GET` on `/api/v1/public/**` without authentication (research R5). Every other rule
  is unchanged.
- [X] T015 [P] Update `frontend/src/features/recipes/recipesApi.ts`:
  - add `RecipeVisibility = 'PRIVATE' | 'PUBLIC'`;
  - add `visibility` and `publishedAt: string | null` to `Recipe`;
  - add `visibility` to `RecipeSummary`;
  - update `testData.ts` to match.
- [X] T016 [P] Update `frontend/src/features/recipes/RecipeCard.tsx` and `recipes.css` with a
  text label, "Public" or "Private", that does not rely on colour alone (FR-007,
  contracts/ui-screens.md).
- [X] T017 [P] Update `frontend/src/components/AppNav.tsx` and `AppNav.css`: add Explore
  (`/explore`) after My Recipes, with an icon and a text label (FR-024, research R11).
- [X] T018 Create `frontend/src/components/PublicLayout.tsx` (+ `PublicLayout.css`) and
  `frontend/src/components/OpenLayout.tsx`, as contracts/ui-screens.md "Layouts and navigation"
  describes. Move the skip-link handler from `SignedInLayout.tsx` into a shared helper that both
  layouts use (FR-025, research R11).

**Checkpoint**: `.\mvnw verify` and `npm test` are green with T002–T007 passing. The application
behaves as before, except for the Explore navigation link (it has no route yet) and the
visibility labels.

---

## Phase 3: User Story 1 - Publish a recipe and share it (Priority: P1) 🎯 MVP

**Goal**: An owner makes a recipe public and shares its link. Anyone, without signing in, opens
the link and sees the full recipe with the creator's username.

**Independent Test**:
- Make a private recipe public, copy its link, and open it with no session: the full recipe,
  username and published date are shown.
- A private recipe's link opened the same way is "not available".

### Tests for User Story 1 ⚠️ (write first; they must fail)

- [X] T019 [P] [US1] Create `…/cooknote-test/recipe/RecipeVisibilityIT.java`, publish part:
  - **Publishing**: `PUT /api/v1/recipes/{id}/visibility` `PUBLIC` returns 200 with
    `publishedAt` equal to the `MutableTestClock` time truncated to microseconds.
  - **Repeated `PUBLIC`**: keeps the first time and logs `RECIPE_VISIBILITY_UNCHANGED`.
  - **Not an edit**: `version`, `updatedAt` and the content are unchanged. A `PUT` edit using the
    version loaded before publishing still returns 200 and leaves the recipe `PUBLIC` (FR-004,
    spec Q3).
  - **Rejected requests**:
    - 400 for a missing or invalid `visibility`;
    - 404 `RECIPE_NOT_FOUND` for another user's, an unknown or a malformed ID, with the row
      unchanged;
    - 401 when signed out.
  - **Logging**: `RECIPE_PUBLISHED` is logged with only the IDs.
- [X] T020 [P] [US1] Extend `…/cooknote-test/shared/security/CsrfIT.java`:
  `PUT /api/v1/recipes/{id}/visibility` without `X-XSRF-TOKEN` → 403 `CSRF_TOKEN_INVALID`, and
  the visibility is unchanged.
- [X] T021 [P] [US1] Create `…/cooknote-test/recipe/PublicRecipeApiIT.java`, public view part:
  - **Anonymous read**: `GET /api/v1/public/recipes/{id}` with no session returns 200, and the
    JSON object has exactly the members in contracts/public-recipes-api.md. There is no owner ID,
    `version`, `createdAt`, `updatedAt` or submission data (FR-009, SC-006).
  - **Ordering**: ingredients and steps are in saved order.
  - **Headers**: `Cache-Control: no-store`, and no session cookie is set.
  - **404 `RECIPE_NOT_FOUND`**: for a private, an unknown and a malformed ID, the same for
    anonymous callers, another signed-in user and the owner (research R9).
  - **Owner via the public endpoint**: the owner of a public recipe gets the public shape.
  - **Username change** (account API): the public view shows the new username (FR-PRF-04).
- [X] T022 [P] [US1] Extend `frontend/src/features/recipes/recipesApi.test.ts` and create
  `frontend/src/features/explore/exploreApi.test.ts`:
  - `setVisibility` sends `PUT …/visibility` with the body and the CSRF header, and maps 200,
    400 and 404;
  - `getPublicRecipe` calls `/api/v1/public/recipes/{id}` and maps 200 and `RECIPE_NOT_FOUND`.
- [X] T023 [P] [US1] Create `frontend/src/features/recipes/VisibilitySection.test.tsx`, public
  part:
  - the Private status line text is shown;
  - Make public is disabled with "Making public…" while busy;
  - on success the status line becomes Public with the date, and the status message is announced;
  - on an error the previous state is kept with a friendly message;
  - Share is shown only when Public.
- [X] T024 [P] [US1] Create `frontend/src/features/recipes/ShareRecipe.test.tsx`:
  - **Copy link** is always shown: it uses the clipboard and announces "Link copied.";
  - when the clipboard fails, a labelled, read-only, selected "Recipe link" field is shown;
  - **Share…** is shown only when `navigator.share` exists, and a rejected (cancelled) share shows nothing;
  - with `navigator.share` present, Copy link is still shown and still copies (FR-011, analysis I1);
  - the link is `<origin>/recipes/<id>`.
- [X] T025 [P] [US1] Create `frontend/src/features/recipes/RecipePage.test.tsx` and
  `PublicRecipeView.test.tsx`:
  - owner → the owner view, with Edit, Delete and visibility;
  - signed-in non-owner (owner endpoint 404) → the public view;
  - signed out → only the public endpoint is called, and the public view is shown;
  - both 404 → "Recipe not available" with Browse Explore (plus My Recipes when signed in);
  - the public view shows "by username", "Published date" and Share, and has no Created or Last
    updated dates and no owner controls (FR-008).
- [X] T026 [P] [US1] Update `frontend/src/features/recipes/RecipeDetailsPage.test.tsx`:
  - "Published …" is shown only while Public;
  - the facts, ingredients and steps still render through `RecipeBody`.

### Implementation for User Story 1

- [X] T027 [P] [US1] Create `…/cooknote/recipe/dto/RecipeVisibilityRequest.java` and
  `RecipeVisibilityResponse.java` (contracts/recipes-api.md), and
  `…/cooknote/recipe/dto/PublicRecipeResponse.java` (contracts/public-recipes-api.md). Each
  `toString()` gives the ID only.
- [X] T028 [US1] Add to `…/cooknote/recipe/RecipeQueryRepository.java`:
  - `setVisibility(id, ownerId, visibility, publishedAt)`: one `UPDATE` of `visibility` and
    `published_at` only (research R3);
  - `publicRecipe(id)`: one SELECT of the recipe columns and `u.username`, joined to
    `user_account` with `visibility = 'PUBLIC'`, plus ordered ingredient and step reads; it returns
    `Optional<PublicRecipeResponse>` (research R6, R9; data-model.md "user_account").
- [X] T029 [US1] Add `changeVisibility(ownerId, id, request)` to
  `…/cooknote/recipe/RecipeService.java`. In one `TransactionTemplate`:
  1. parse with `RecipeVisibility` (400 on error);
  2. lock with `findByIdAndOwnerIdForUpdate` (404 otherwise);
  3. if the visibility is unchanged, return the current values;
  4. otherwise call `setVisibility`, with the clock time truncated to microseconds for `PUBLIC`
     and null for `PRIVATE`.

  After commit, log the matching event. Never touch the entity's content or version (research R3,
  data-model.md "State transitions").
- [X] T030 [US1] Add `PUT /api/v1/recipes/{id}/visibility` to
  `…/cooknote/recipe/RecipeController.java`: `no-store`, a malformed ID is 404, and it has
  OpenAPI annotations.
- [X] T031 [US1] Create `…/cooknote/recipe/PublicRecipeService.java` (`get(id)`) and
  `…/cooknote/recipe/PublicRecipeController.java`:
  - `GET /api/v1/public/recipes/{id}`;
  - tag "Explore";
  - `no-store`;
  - a malformed ID is 404 (reuse the ID parsing from `RecipeController` through a shared
    package-private helper);
  - no `@AuthenticationPrincipal`.
- [X] T032 [P] [US1] Add `setVisibility(id, visibility)` to
  `frontend/src/features/recipes/recipesApi.ts`. Create
  `frontend/src/features/explore/exploreApi.ts` with the `PublicRecipe` type and
  `getPublicRecipe(id)`.
- [X] T033 [US1] Extract the facts, ingredients and steps markup from `RecipeDetailsPage.tsx` into
  `frontend/src/features/recipes/RecipeBody.tsx`. Add "Published …" to the owner dates while
  Public.
- [X] T034 [P] [US1] Create `frontend/src/features/recipes/ShareRecipe.tsx`: an always-present
  **Copy link** button (clipboard, then the manual field) and a **Share…** button shown only when
  `navigator.share` exists (research R13, contracts/ui-screens.md "Share").
- [X] T035 [US1] Create `frontend/src/features/recipes/VisibilitySection.tsx`:
  - the section with the status line;
  - Make public, with busy and success states (FR-005, FR-027);
  - Share when Public;
  - a Make private button that is a placeholder hook for US3.

  Use it in `RecipeDetailsPage.tsx`, keeping the recipe state in the page so the status line
  updates.
- [X] T036 [P] [US1] Create `frontend/src/features/recipes/PublicRecipeView.tsx` and
  `RecipeUnavailable.tsx`, as contracts/ui-screens.md "Public recipe view" and "No longer
  available" describe.
- [X] T037 [US1] Create `frontend/src/features/recipes/RecipePage.tsx`, which chooses the view
  (research R10). In `frontend/src/App.tsx`, move `/recipes/:id` from the signed-in group into a
  new `OpenLayout` group, rendering `RecipePage`. `/recipes/new` and `/recipes/:id/edit` stay
  signed-in.

**Checkpoint**: US1 tests pass. An owner can publish and share, and a private window opens the
link.

---

## Phase 4: User Story 2 - Browse and open public recipes in Explore (Priority: P1)

**Goal**: Anyone opens Explore and sees public recipes from all users, newest published first.
More load as they scroll (or with Load more), and each opens its public view.

**Independent Test**:
- With public and private recipes from several users, open Explore signed out.
- Exactly the public recipes appear, newest published first.
- Page to the end, then open one and share it.

### Tests for User Story 2 ⚠️ (write first; they must fail)

- [X] T038 [P] [US2] Create `…/cooknote-test/recipe/ExploreCursorTest.java`:
  - an encode–decode round trip;
  - each of these is refused with a `cursor` `INVALID` field error: not base64url, missing `.`,
    a non-numeric or negative time, a bad UUID, an empty string (data-model.md `ExploreCursor`).
- [X] T039 [P] [US2] Create `…/cooknote-test/recipe/ExploreQueryTest.java`, paging part:
  - the default size is 20;
  - sizes 0 and 51 give `size` `OUT_OF_RANGE`;
  - the cursor is decoded;
  - `toString()` holds no search text (data-model.md `ExploreQuery.size`, `ExploreQuery.cursor`).
- [X] T040 [P] [US2] Create `…/cooknote-test/recipe/ExploreListIT.java`, browse part:
  - **Order and paging**: with public and private recipes from three users and some equal
    `published_at` values, paging `GET /api/v1/public/recipes?size=7` with `nextCursor` until it
    is null returns every public recipe exactly once, ordered by `publishedAt` DESC then `id`
    DESC, never a private one, and includes the caller's own recipes when signed in.
  - **Fields**: `creatorUsername` and `totalMinutes` are correct.
  - **Paging under change**: between pages, publish a new recipe and make an already-seen and a
    not-yet-seen recipe private (T013 helper). Every recipe public throughout is still seen
    exactly once, and the unpublished unseen one is not returned (SC-004, research R7).
  - **Errors**: a bad cursor or size is 400 with its field.
  - **Anonymous use**: the endpoint needs no session.
- [X] T041 [P] [US2] Extend `frontend/src/features/explore/exploreApi.test.ts`:
  `listPublicRecipes` sends `cursor` and `size` (default values are not sent), and maps the items,
  `nextCursor` and failures.
- [X] T042 [P] [US2] Create `frontend/src/features/explore/useInfiniteScroll.test.ts` with a
  mocked `IntersectionObserver` and `matchMedia`:
  - the callback runs when the sentinel intersects at ≤ 640 px;
  - it never runs above 640 px, or while a load is in flight;
  - it disconnects on unmount.
- [X] T043 [P] [US2] Create `frontend/src/features/explore/ExplorePage.test.tsx`, browse part:
  - loading state;
  - "No recipes have been shared yet.", plus the signed-in hint and link;
  - cards show name, classification in words, total time and "by username";
  - Load more appends and keeps focus on the button; after the last page, focus moves to the end message (FR-017);
  - the narrow-width sentinel loads the next page;
  - there are no overlapping loads;
  - the live region announces "N more recipes loaded" and "You've reached the end.";
  - an error shows Try again;
  - a `VALIDATION_FAILED` on `cursor` restarts from the first page.
- [X] T044 [P] [US2] Extend `frontend/src/auth/RequireAuth.test.tsx` and
  `frontend/src/auth/returnTo.test.ts`:
  - signed out on `/` → `/explore` (replace);
  - an ended session on `/` → Login with `ended=1`;
  - signed out on another signed-in route → Login, as before;
  - `safeReturnTo` accepts `/explore` and `/explore?q=x&type=veg`, and still refuses external
    URLs (FR-025, spec Q2).
- [X] T045 [P] [US2] Extend `frontend/src/features/auth/LoginPage.test.tsx` and
  `RegistrationPage.test.tsx`: both have a "Browse public recipes" link to `/explore`.

### Implementation for User Story 2

- [X] T046 [P] [US2] Create `…/cooknote/recipe/ExploreCursor.java` (data-model.md
  `ExploreCursor`, research R7).
- [X] T047 [US2] Create `…/cooknote/recipe/ExploreQuery.java` with `cursor` and `size`
  validation (data-model.md `ExploreQuery.cursor`, `ExploreQuery.size`). `toString()` has no
  search text. US4 adds `q` and `classification`.
- [X] T048 [P] [US2] Create `…/cooknote/recipe/dto/PublicRecipeSummary.java` and
  `…/cooknote/recipe/dto/ExplorePage.java` (`items`, `nextCursor`), as in
  contracts/public-recipes-api.md.
- [X] T049 [US2] Add `explorePage(ExploreQuery)` to `…/cooknote/recipe/RecipeQueryRepository.java`:
  - one SELECT of the card columns plus `u.username`, joining `user_account`;
  - `WHERE r.visibility = 'PUBLIC'`;
  - the optional `(r.published_at, r.id) < (:t, :id)`;
  - `ORDER BY r.published_at DESC, r.id DESC LIMIT size + 1`;
  - every value a bound parameter (research R6–R8).
- [X] T050 [US2] Add `explore(query)` to `…/cooknote/recipe/PublicRecipeService.java`: it trims
  to the page size and builds `nextCursor` from the last item. Add
  `GET /api/v1/public/recipes` (`cursor`, `size`) to `PublicRecipeController.java`.
- [X] T051 [P] [US2] Add `listPublicRecipes(params, cursor)` and the `PublicRecipeSummary` and
  `ExplorePage` types to `frontend/src/features/explore/exploreApi.ts`.
- [X] T052 [P] [US2] Create `frontend/src/features/explore/useInfiniteScroll.ts` (research R12).
- [X] T053 [P] [US2] Create `frontend/src/features/explore/ExploreCard.tsx`, reusing
  `ClassificationBadge` and `formatMinutes`, and `frontend/src/features/explore/explore.css`.
- [X] T054 [US2] Create `frontend/src/features/explore/ExplorePage.tsx` with:
  - the heading and intro;
  - the list;
  - Load more and the sentinel;
  - the end message;
  - the live region;
  - the states (contracts/ui-screens.md "Explore").

  Links to recipes pass `{ exploreSearch }` in the navigation state, so the public view's "Back
  to Explore" keeps the query (FR-019). Add the `/explore` route to the `OpenLayout` group in
  `frontend/src/App.tsx`, and use the state in `PublicRecipeView.tsx`.
- [X] T055 [US2] Update `frontend/src/auth/RequireAuth.tsx` (signed out on `/` → `/explore`,
  unless the session ended) and `frontend/src/auth/returnTo.ts` (allow `/explore` with its query)
  (research R11).
- [X] T056 [P] [US2] Add the "Browse public recipes" link to
  `frontend/src/features/auth/LoginPage.tsx` and `RegistrationPage.tsx`.

**Checkpoint**: US1 and US2 tests pass. Explore works signed in and signed out, and `/` lands on
Explore when signed out.

---

## Phase 5: User Story 3 - Make a public recipe private again (Priority: P2)

**Goal**: The owner makes a public recipe private through the FR-PUB-05 confirmation. It
disappears from Explore, and its link stops working for everyone else.

**Independent Test**:
- Make a public recipe private through the dialog. It is gone from Explore, its link is "not
  available" for anonymous visitors and other users, and the owner still has full access.
- Cancelling the dialog changes nothing.

### Tests for User Story 3 ⚠️ (write first; they must fail)

- [X] T057 [P] [US3] Extend `…/cooknote-test/recipe/RecipeVisibilityIT.java`, make-private part:
  - `PRIVATE` sets `published_at` to null and logs `RECIPE_MADE_PRIVATE`;
  - a repeated `PRIVATE` is unchanged;
  - republishing after the clock advances gives a new, later `publishedAt`, and the recipe moves
    to the top of Explore (spec Q1, US3 scenario 6);
  - after making a recipe private, the owner can still `GET`, `PUT` and `DELETE` it;
  - a visibility change and a `DELETE` sent at the same time (20 repetitions) end with the
    recipe deleted and the visibility call either 200 or 404, never a 500.
- [X] T058 [P] [US3] Extend `…/cooknote-test/recipe/PublicRecipeApiIT.java`:
  - right after `PRIVATE` returns 200, the public `GET` is 404 for anonymous callers and another
    user, and Explore (first page and a cursor page) leaves the recipe out;
  - in 20 repetitions, with readers in parallel threads, no read that starts after the 200 sees
    the recipe (SC-005, FR-006).
- [X] T059 [P] [US3] Create `frontend/src/features/recipes/MakePrivateDialog.test.tsx`:
  - the exact FR-PUB-05 sentence and the second line are shown;
  - Cancel has the initial focus;
  - Escape and Cancel close the dialog and return focus to the opener without a request;
  - confirming disables the button with "Making private…";
  - 200 closes the dialog and reports success;
  - 404 shows "This recipe no longer exists." with a link to My Recipes;
  - a network error keeps the dialog open with the message.
- [X] T060 [P] [US3] Extend `frontend/src/features/recipes/VisibilitySection.test.tsx`, private
  part:
  - Make private opens the dialog;
  - after success the status line reads Private, "This recipe is now private." is announced,
    focus moves to the status line, and Share disappears.

### Implementation for User Story 3

- [X] T061 [US3] Create `frontend/src/features/recipes/MakePrivateDialog.tsx`: a native
  `<dialog>` with `showModal()`, following `DeleteRecipeDialog.tsx`'s focus and busy pattern
  (research R13, contracts/ui-screens.md "Make-private dialog").
- [X] T062 [US3] Wire `MakePrivateDialog` into `frontend/src/features/recipes/VisibilitySection.tsx`
  in place of the T035 placeholder, with the success status and focus handling.

**Checkpoint**: US1–US3 tests pass. Publishing round-trips.

---

## Phase 6: User Story 4 - Find a public recipe by name and classification (Priority: P2)

**Goal**: Visitors search Explore by part of a name and filter Veg or Non-veg. The query is kept
in the address, and a clear message is shown when nothing matches.

**Independent Test**:
- With the public recipes "Paneer Butter Masala" (Veg), "Butter Chicken" (Non-veg) and "Dal
  Tadka" (Veg), and a private "Butter Naan" (Veg), search "butter" and filter Veg.
- Only "Paneer Butter Masala" is shown.

### Tests for User Story 4 ⚠️ (write first; they must fail)

- [X] T063 [P] [US4] Extend `…/cooknote-test/recipe/ExploreQueryTest.java`:
  - `q` is stripped, and a blank `q` means no search;
  - 201 code points give `TOO_LONG`, and U+0000 gives `INVALID`;
  - `classification` other than `VEG` or `NON_VEG` gives `INVALID`;
  - the `LIKE` pattern escapes `\`, `%` and `_` (for example `50%_off\` →
    `%50\%\_off\\%`) (data-model.md `ExploreQuery.q`, `ExploreQuery.classification`; research
    R8).
- [X] T064 [P] [US4] Extend `…/cooknote-test/recipe/ExploreListIT.java` with the filter and
  search matrix:
  - **Spec US4 scenarios**:
    - "BUTTER" matches both public butter recipes but not the private one;
    - Veg, Non-veg and All each give the expected set;
    - the matches are in the Explore order.
  - **Paging**: for each filter × (no search / a search), paging with `size=7` returns each match
    exactly once.
  - **Literal characters**: names containing `%`, `_` and `\` match only literally.
  - **Bad parameters**: a bad `q` or `classification` is 400 with its field (SC-004).
- [X] T065 [P] [US4] Create `…/cooknote-test/recipe/ExplorePerformanceIT.java`:
  - **Data**: seed 10,000 public recipes from 100 users and 10,000 private recipes (T013 helper),
    then `ANALYZE`.
  - **Timing**: the first, a middle (reached by cursor) and the last page answer in under 1 s at
    the 95th percentile of 20 runs. This holds for no filter, each classification, a common
    search term and a rare one.
  - **Plans**: `EXPLAIN` for the no-search and rare-term queries uses `recipe_public_published_idx`
    and `recipe_public_name_trgm_idx` respectively (SC-003, research R8).
- [X] T066 [P] [US4] Extend `frontend/src/features/explore/exploreApi.test.ts` (`q` and
  `classification` are sent only when set) and create `frontend/src/features/explore/exploreQuery.test.ts`:
  - the URL ↔ params mapping for `q` and `type=veg|nonveg`;
  - invalid values fall back to the defaults.
- [X] T067 [P] [US4] Extend `frontend/src/features/explore/ExplorePage.test.tsx`, search part:
  - the controls read from and write to the URL;
  - the search is debounced at 300 ms and replaces the history entry;
  - the filter radio group works;
  - "No recipes match your search." is shown with Clear search and filters, which resets and
    focuses the search field;
  - "N recipes shown" is announced;
  - the query is kept after going to a recipe and back.

### Implementation for User Story 4

- [X] T068 [US4] Extend `…/cooknote/recipe/ExploreQuery.java` with `q` and `classification`,
  validated like `RecipeListQuery`, and with `likePattern()` (data-model.md `ExploreQuery.q`,
  `ExploreQuery.classification`; research R8).
- [X] T069 [US4] Extend `explorePage` in `…/cooknote/recipe/RecipeQueryRepository.java` with:
  - `AND r.classification = :classification` when set;
  - `AND lower(r.name) LIKE lower(:pattern) ESCAPE '\'` when `q` is set.

  Add the `q` and `classification` request parameters to
  `…/cooknote/recipe/PublicRecipeController.java`.
- [X] T070 [P] [US4] Create `frontend/src/features/explore/exploreQuery.ts` for URL ↔ params,
  reusing the My Recipes `type` mapping from `features/recipes/listQuery.ts` (extract a shared
  helper if needed). Add `q` and `classification` to `listPublicRecipes` in `exploreApi.ts`.
- [X] T071 [US4] Add the search region to `frontend/src/features/explore/ExplorePage.tsx`:
  - the search input with `useDebouncedValue`;
  - the Show radio group;
  - the no-results state with Clear;
  - the result-count announcement;
  - a reload from the first page on any query change (contracts/ui-screens.md "Explore").

**Checkpoint**: all four stories pass their tests.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Logging, API docs, account deletion, the end-to-end journey, accessibility,
documentation and the full validation.

- [X] T072 [P] Extend `…/cooknote-test/shared/security/SensitiveLoggingIT.java`:
  - unique markers in a published recipe's name and in an Explore `q` value never appear in the
    captured logs;
  - `RECIPE_PUBLISHED`, `RECIPE_MADE_PRIVATE` and `RECIPE_VISIBILITY_UNCHANGED` are logged with
    their IDs only (SC-008, FR-023).
- [X] T073 [P] Extend `…/cooknote-test/shared/web/ApiDocsIT.java`. The OpenAPI document contains:
  - `PUT /api/v1/recipes/{id}/visibility` under "Recipes";
  - `GET /api/v1/public/recipes` and `GET /api/v1/public/recipes/{id}` under "Explore".
- [X] T074 [P] Extend `…/cooknote-test/account/AccountDeletionIT.java`. After deleting an
  account, none of that user's public recipes are in Explore, and their public links are 404.
- [X] T075 [P] Extend `frontend/e2e/helpers.ts` with:
  - `publishRecipeViaUi`;
  - a helper that opens a page in a new browser context with no session.
- [X] T076 Create `frontend/e2e/publishing-explore.spec.ts`, which runs critical journey 2:
  1. Register and add a recipe through AI.
  2. Make it public, then choose **Copy link** (grant the browser context clipboard permissions,
     and read the clipboard to check the link). The time from the details screen to "Link
     copied." is under 10 s (SC-001).
  3. Open the link in an anonymous context: the full recipe is shown (SC-002).
  4. Find it in anonymous Explore by search and the Veg / Non-veg filter, and open it.
  5. Make it private through the dialog.
  6. The anonymous link shows "Recipe not available", and Explore leaves it out (SC-007).
  7. Signed out, `/` lands on Explore.
- [X] T077 [P] Extend `frontend/e2e/accessibility.spec.ts` (axe, zero WCAG 2.2 AA violations)
  and `frontend/e2e/keyboard.spec.ts` (US1–US4 with the keyboard only, including Load more, the
  skip link in `PublicLayout`, and focus return from the make-private dialog). Cover SC-009:
  - Explore: results, nothing shared, no results and the end, at desktop and phone widths;
  - the public view;
  - the owner details with the visibility section;
  - the open make-private dialog.

  Visually check the contrast of the new buttons and labels, because axe reports 1:1 contrast as
  "incomplete".
- [X] T078 [P] Update `README.md` (publishing, sharing and Explore) and the "Current state"
  section of `CLAUDE.md`:
  - feature 005 endpoints (`PUT …/visibility`, `/api/v1/public/recipes…`);
  - the `V7` migration with `pg_trgm`;
  - `OpenLayout` and `PublicLayout`;
  - `/explore`, and `/recipes/:id` open to everyone;
  - signed-out `/` → Explore;
  - the Explore navigation entry.
- [X] T079 Run the full validation:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`;
  - `npm run test:e2e` with the database, backend and dev server running.

  Report the results verbatim and fix any failures.
- [X] T080 Walk through steps 1–7 of quickstart.md "Manual walk-through", and check that every SC
  in quickstart.md has a passing test. Mark the tasks done in this file.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Setup. **Blocks all stories.**
- **US1 (Phase 3)**: after Foundational. It is the MVP.
- **US2 (Phase 4)**:
  - Backend tasks T038–T040 and T046–T050 need only the foundation, except that
    `PublicRecipeService` and `PublicRecipeController` come from T031.
  - Frontend tasks: the `/explore` route goes into the `OpenLayout` group created in T037, and
    `exploreApi.ts` comes from T032.
  - So do US2 after US1.
- **US3 (Phase 5)**: after US1. Its backend is US1's endpoint, and the dialog plugs into T035.
  The Explore exclusion check in T058 needs T050.
- **US4 (Phase 6)**: after US2, because it extends `ExploreQuery`, `explorePage` and
  `ExplorePage.tsx`.
- **Polish (Phase 7)**: after all stories.

### Within each story

Tests come first and must fail. Then the backend: DTOs, repository, service, controller. Then the
frontend API, then the components and screens. Tasks that touch the same file run in task order.

### Parallel Opportunities

- **Phase 2**: T002–T007 (tests) together. T009, T012–T017 together after T008. T010 → T011 in
  order; T018 after T017.
- **US1**: T019–T026 together. T027 alongside T032–T034. The backend track T028 → T029 → T030 →
  T031 runs in parallel with the frontend track T032 → T033 → T035 → T036 → T037.
- **US2**: T038–T045 together. T046, T048 and T051–T053 together. T055 and T056 alongside the
  backend.
- **US3**: T057–T060 together, then T061 → T062.
- **US4**: T063–T067 together. Backend T068 → T069 in parallel with frontend T070 → T071.
- **Polish**: T072–T075 and T077–T078 together. T076 after T075.

---

## Parallel Example: User Story 1

```text
# Tests together:
T019 RecipeVisibilityIT (publish)   T020 CsrfIT (visibility)
T021 PublicRecipeApiIT (view)       T022 recipesApi/exploreApi tests
T023 VisibilitySection.test         T024 ShareRecipe.test
T025 RecipePage/PublicRecipeView    T026 RecipeDetailsPage.test

# Then two tracks:
Backend:  T027 DTOs → T028 repository → T029 changeVisibility → T030 PUT endpoint → T031 public GET
Frontend: T032 API calls → T033 RecipeBody → T034 ShareRecipe → T035 VisibilitySection
          → T036 PublicRecipeView/Unavailable → T037 RecipePage + route
```

## Parallel Example: User Story 4

```text
Backend:  T068 ExploreQuery q/classification → T069 SQL conditions + controller params
Frontend: T070 exploreQuery.ts + API params → T071 search region in ExplorePage
```

---

## Implementation Strategy

### MVP first (User Story 1)

1. Phase 1 and Phase 2: schema, entity mapping, layouts, navigation.
2. Phase 3 (US1): owners publish and share, and anyone opens the link. This is critical journey 2
   without Explore.
3. **Stop and validate**: run the US1 tests, and open a shared link in a private window.

### Incremental delivery

1. US2: Explore browsing and the home redirect (P1).
2. US3: make private with confirmation (P2).
3. US4: search and filter (P2).
4. Polish: logging, API docs, account deletion, the e2e journey, accessibility, docs and the full
   validation.

Each increment leaves `.\mvnw verify` and `npm test` green.

---

## Notes

- Every task traces to the spec FRs and the requirement IDs through the plan and research
  references.
- Never build profiles, bookmarks, photos, sort options for Explore, a visibility filter in My
  Recipes, or any event without a listener (spec Scope, research R4, Constitution II).
- The make-private confirmation shows the exact FR-PUB-05 wording. Bookmark removal is added by
  the bookmark feature.
- Commit only when the owner asks.
