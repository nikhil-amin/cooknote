---

description: "Task list for feature 006 — Saved Recipes (Bookmarks)"
---

# Tasks: Saved Recipes (Bookmarks)

**Input**: Design documents from `specs/006-saved-recipes/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/bookmarks-api.md](contracts/bookmarks-api.md),
[contracts/ui-screens.md](contracts/ui-screens.md), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III).
- Each story starts with its tests, and they must fail before that story's implementation tasks
  are done.
- Backend integration tests use Testcontainers (`test` profile) and `MutableTestClock`, as in
  features 003–005. Never use `@DirtiesContext`.

**Organization**: Tasks are grouped by user story (spec.md):
- **US1**: save a public recipe and find it in Saved (P1)
- **US2**: remove a saved recipe (P1)
- **US3**: saved recipes follow the original (P1)
- **US4**: unavailable recipes leave Saved (P1)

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

- [X] T001 On branch `006-saved-recipes`, run:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`.

  Record any pre-existing failure verbatim before changing code.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Every story needs these:
- the V8 schema;
- the shared cursor codec;
- the `bookmark` package skeleton (errors, event log, DTOs, repository);
- test helpers;
- the frontend API module and the shared infinite-scroll hook.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation

- [X] T002 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java`:
  - the schema is at version 8;
  - table `bookmark` has columns data-model.md `bookmark.user_id`, `bookmark.recipe_id` and
    `bookmark.created_at`, all `NOT NULL`;
  - `bookmark_pkey`, `bookmark_user_fk` and `bookmark_recipe_fk` (both `ON DELETE CASCADE`),
    `bookmark_user_saved_idx` and `bookmark_recipe_idx` exist (data-model.md "Constraints and
    indexes").
- [X] T003 [P] Move `…/cooknote-test/recipe/ExploreCursorTest.java` to
  `…/cooknote-test/shared/web/KeysetCursorTest.java`, testing `KeysetCursor` with the same cases
  (round trip; garbage, wrong format, bad UUID, negative time refused with a `cursor` `INVALID`
  field error). Add one case: a cursor string produced before the move still decodes (research R7).

### Implementation for the foundation

- [X] T004 Create `backend/src/main/resources/db/migration/V8__bookmark.sql` per data-model.md
  "Migration V8": table `bookmark` with data-model.md `bookmark.user_id`, `bookmark.recipe_id`,
  `bookmark.created_at`, the primary key, both cascading foreign keys and both indexes. Header
  comment in the style of V7 (feature, data-model reference, research R2).
- [X] T005 Move the codec from `…/cooknote/recipe/ExploreCursor.java` to a public record
  `…/cooknote/shared/web/KeysetCursor.java` (`Instant time`, `UUID id`; `encode()`,
  `static decode(String, List<FieldError>)`), wire format unchanged. Update
  `…/cooknote/recipe/ExploreQuery.java` and `…/cooknote/recipe/PublicRecipeService.java` to use it
  and delete `ExploreCursor.java` (research R7). The codec uses `RecipeContentRules.INVALID` today;
  add `public static final String INVALID = "INVALID"` to `…/cooknote/shared/web/FieldError.java`
  (next to `REQUIRED`), point `RecipeContentRules.INVALID` at it, and use it in `KeysetCursor`. The
  API value is unchanged.
- [X] T006 [P] Make `…/cooknote/recipe/RecipeIds.java` and its `parse` method public, unchanged in
  behaviour, for use by the bookmark controller (plan).
- [X] T007 [P] Create `…/cooknote/bookmark/BookmarkErrors.java` with `BookmarkOwnRecipeException`
  (409, `BOOKMARK_OWN_RECIPE`, "You can't save your own recipe.") extending `ApiProblemException`
  (contracts/bookmarks-api.md "Error codes", research R10).
- [X] T008 [P] Create `…/cooknote/bookmark/BookmarkEventLog.java`: logger `cooknote.bookmark`, enum
  of the seven events in research R10, `record(Event, UUID recipeId, UUID userId)` and
  `recordCount(Event, UUID recipeId, UUID userId, int count)`; IDs and counts only.
- [X] T009 [P] Create DTO records `…/cooknote/bookmark/dto/BookmarkState.java`
  (`recipeId`, `saved`, nullable `savedAt`) and `…/cooknote/bookmark/dto/SavedPage.java`
  (`List<PublicRecipeSummary> items`, nullable `nextCursor`) per contracts/bookmarks-api.md.
- [X] T010 Create `…/cooknote/bookmark/BookmarkRepository.java` (`JdbcClient`, package-private) with
  the statements later stories call: `lockRecipe(recipeId)` returning owner and visibility
  `FOR SHARE`; `insertIfAbsent(userId, recipeId, now)`; `savedAt(userId, recipeId)`;
  `delete(userId, recipeId)`; `deleteForRecipe(recipeId)` returning the count; `page(userId, cursor,
  limit)` per research R6 (join `recipe` on `visibility = 'PUBLIC'` and `user_account`, order
  `created_at DESC, recipe_id DESC`, `Recipe.totalMinutes` for the total). Timestamps truncated to
  microseconds and bound as `TIMESTAMP_WITH_TIMEZONE`, as in `RecipeQueryRepository`.
- [X] T011 Create `…/cooknote-test/bookmark/BookmarkTestSupport.java` (reusing
  `RecipeTestSupport` for recipe setup) with helpers: create a public recipe for a user, save a bookmark through the API, count `bookmark` rows for a recipe or user, insert a
  bookmark row directly (for guard tests).
- [X] T012 [P] Create `frontend/src/features/saved/savedApi.ts` with `getSavedState`,
  `saveRecipe`, `removeSaved`, `listSaved` (cursor, size 20) and types per
  contracts/bookmarks-api.md, using the existing API client and CSRF handling; and
  `frontend/src/features/saved/savedApi.test.ts` covering URLs, methods, outcomes for 200, 204,
  404 `RECIPE_NOT_FOUND`, 409 `BOOKMARK_OWN_RECIPE` and network failure.
- [X] T013 [P] Move `frontend/src/features/explore/useInfiniteScroll.ts` and its test to
  `frontend/src/components/useInfiniteScroll.ts` (+ `.test.ts`); update the import in
  `frontend/src/features/explore/ExplorePage.tsx` (research R11).

**Checkpoint**: `.\mvnw verify` and `npm test` pass; Explore behaves as before.

---

## Phase 3: User Story 1 - Save a public recipe and find it in Saved (Priority: P1) 🎯 MVP

**Goal**: A signed-in user saves another user's public recipe from its page and sees it on the
Saved screen.

**Independent Test**: As user B, open user A's public recipe, save it, open Saved and see it "by A";
own, private and unknown recipes cannot be saved.

### Tests for User Story 1 ⚠️ (write first; they must fail)

- [X] T014 [P] [US1] Create `…/cooknote-test/bookmark/BookmarkApiIT.java` (save and state parts):
  - `PUT /api/v1/bookmarks/{id}` on another user's public recipe → 200 with `saved: true` and
    `savedAt`; a repeat → 200 with the same `savedAt` and still one row;
  - own recipe (public and private) → 409 `BOOKMARK_OWN_RECIPE`, no row;
  - private, unknown and malformed IDs → 404 `RECIPE_NOT_FOUND`, no row;
  - `GET /api/v1/bookmarks/{id}` → saved, not saved, private and unknown (`saved: false`);
  - 401 without a session; exact JSON members; `Cache-Control: no-store`;
  - log events `BOOKMARK_SAVED`, `BOOKMARK_ALREADY_SAVED`, `BOOKMARK_REFUSED_OWN_RECIPE`,
    `BOOKMARK_REFUSED_NOT_FOUND` (SC-005).
- [X] T015 [P] [US1] Create `…/cooknote-test/bookmark/BookmarkListIT.java` (order and paging parts):
  newest saved first, ties by recipe ID; `size=3` pages return every bookmark exactly once;
  `nextCursor` null on the last page; only the caller's bookmarks; a directly inserted bookmark to
  a private recipe is never listed (FR-006); `cursor` and `size` validation errors.
- [X] T016 [P] [US1] Create `…/cooknote-test/bookmark/BookmarkListQueryTest.java`: size default 20,
  range 1–50 (`OUT_OF_RANGE`), invalid cursor (`INVALID`), `toString` with no user data.
- [X] T017 [P] [US1] Create `…/cooknote-test/bookmark/BookmarkPerformanceIT.java` per quickstart
  SC-002: 100,000 bookmarks, 1,000 for one user; first, middle and last pages under 1 s at the 95th
  percentile of 20 runs; `EXPLAIN` uses `bookmark_user_saved_idx`.
- [X] T018 [P] [US1] Create `frontend/src/features/saved/SaveRecipeButton.test.tsx`: "Checking…"
  while loading; Save → "Saved" and Remove from Saved shown, status message with a link to Saved;
  disabled during the request; inline error keeps the previous state; `RECIPE_NOT_FOUND` calls the
  unavailable callback; anonymous → "Log in to save" link to `/login?returnTo=/recipes/<id>`;
  a 401 `NOT_AUTHENTICATED` on Save or Remove goes through the existing session-ended handling and
  nothing is shown as saved (spec Edge Cases "Saving after the session ended"; research R13)
  (contracts/ui-screens.md "Public recipe view").
- [X] T019 [P] [US1] Create `frontend/src/features/saved/SavedPage.test.tsx` (list parts): loading,
  cards with name link, classification in words, total time, "by <username>"; empty state with
  Browse Explore link; Load more and end-of-list message; error with Try again.
- [X] T020 [P] [US1] Extend `frontend/src/features/recipes/PublicRecipeView.test.tsx`: the save
  control is shown for signed-in viewers and the login link for anonymous ones; "Back to Saved"
  when navigation state is `{ from: 'saved' }`, otherwise "Back to Explore".
- [X] T021 [P] [US1] Extend `frontend/src/components/AppNav.test.tsx` (Saved after Explore, current
  on `/saved`) and `frontend/src/auth/returnTo.test.ts` (`/saved` allowed).

### Implementation for User Story 1

- [X] T022 [US1] Create `…/cooknote/bookmark/BookmarkListQuery.java`: validated `cursor`
  (`KeysetCursor.decode`) and `size` (default 20, max 50), `ValidationFailedException` on errors,
  `toString` without user data.
- [X] T023 [US1] Create `…/cooknote/bookmark/BookmarkService.java` with `save`, `state` and `list`:
  - `save` in one transaction (research R3): `lockRecipe` `FOR SHARE`; missing or not `PUBLIC` →
    `RecipeNotFoundException`; owner is caller → `BookmarkOwnRecipeException`; else
    `insertIfAbsent` with the clock's time and read `savedAt`; log the outcome after the
    transaction;
  - `state` (read-only): `savedAt` or `saved: false`;
  - `list` (read-only): `page(limit = size + 1)`, build `nextCursor` from the last row's
    `created_at` and recipe ID.
- [X] T024 [US1] Create `…/cooknote/bookmark/BookmarkController.java` at `/api/v1/bookmarks`:
  `PUT /{recipeId}`, `GET /{recipeId}` (malformed ID → `saved: false`), `GET` list; the caller's
  internal ID from `AccountPrincipal`; `Cache-Control: no-store`; OpenAPI `@Tag`/`@Operation` like
  `PublicRecipeController`.
- [X] T025 [P] [US1] Create `frontend/src/features/saved/SaveRecipeButton.tsx` per
  contracts/ui-screens.md and research R13 (word labels, accessible names with the recipe name,
  `role="status"` messages, `onUnavailable` callback).
- [X] T026 [US1] Update `frontend/src/features/recipes/PublicRecipeView.tsx`: render
  `SaveRecipeButton` after the creator line; switch to `RecipeUnavailable` on `onUnavailable`;
  "Back to Saved" when opened from Saved.
- [X] T027 [P] [US1] Create `frontend/src/features/saved/SavedCard.tsx` (card per
  contracts/ui-screens.md, link with state `{ from: 'saved' }`) and
  `frontend/src/features/saved/saved.css` (Warm Cookbook, 44 px targets, wrapping long names).
- [X] T028 [US1] Create `frontend/src/features/saved/SavedPage.tsx`: heading and title "Saved
  recipes", `listSaved` paging with Load more and `useInfiniteScroll`, announced new cards, focus
  handling as Explore, all states (FR-008, FR-009).
- [X] T029 [US1] Wire up: `/saved` route under `RequireAuth` in `frontend/src/App.tsx`; Saved entry
  after Explore in `frontend/src/components/AppNav.tsx` (update its doc comment); `/saved` in
  `frontend/src/auth/returnTo.ts`.

**Checkpoint**: US1 works on its own; T014–T021 pass.

---

## Phase 4: User Story 2 - Remove a saved recipe (Priority: P1)

**Goal**: The user removes a bookmark from the recipe page or a Saved card; only that bookmark goes.

**Independent Test**: B and C save A's recipe; B removes it; it is gone from B's Saved and still in
C's.

### Tests for User Story 2 ⚠️ (write first; they must fail)

- [X] T030 [P] [US2] Extend `…/cooknote-test/bookmark/BookmarkApiIT.java`: `DELETE` → 204 and the
  row is gone; a repeat and a never-saved recipe → 204; another user's bookmark for the same recipe
  is untouched; works for a recipe that has become private; malformed ID → 204; log events
  `BOOKMARK_REMOVED` and `BOOKMARK_REMOVE_NOTHING`; 401 without a session; saving again after a
  remove → 200 with a new `savedAt`, and the recipe is back at the top of the list (spec US2
  scenario 4).
- [X] T031 [P] [US2] Extend `…/cooknote-test/bookmark/BookmarkListIT.java`: removing cards between
  pages neither skips nor repeats a bookmark.
- [X] T032 [P] [US2] Extend `frontend/src/features/saved/SavedPage.test.tsx` and create
  `frontend/src/features/saved/SavedCard.test.tsx`: Remove disables the button, removes the card,
  announces "Removed <name> from Saved.", moves focus to the next card, else the previous, else the
  empty-state heading; a failure shows an inline error on that card only; the next Load more still
  uses the kept cursor.
- [X] T033 [P] [US2] Extend `frontend/src/features/saved/SaveRecipeButton.test.tsx`: Remove from
  Saved returns to Save with "Removed from Saved." announced.

### Implementation for User Story 2

- [X] T034 [US2] Add `remove` to `…/cooknote/bookmark/BookmarkService.java` (delete the caller's
  row only, log by outcome) and `DELETE /{recipeId}` (204) to
  `…/cooknote/bookmark/BookmarkController.java` (research R9).
- [X] T035 [US2] Add Remove from Saved to `frontend/src/features/saved/SavedCard.tsx` and the
  removal, message and focus handling to `frontend/src/features/saved/SavedPage.tsx` (research R12).
- [X] T036 [US2] Add the remove action to `frontend/src/features/saved/SaveRecipeButton.tsx`.

**Checkpoint**: US1 and US2 both work; T030–T033 pass.

---

## Phase 5: User Story 3 - Saved recipes follow the original (Priority: P1)

**Goal**: Edits and username changes show in Saved without any action; savers cannot change the
recipe.

**Independent Test**: B saves A's recipe; A edits it and changes A's username; B's Saved and recipe
view show both changes.

### Tests for User Story 3 ⚠️ (write first; they must fail if the list copied data)

- [X] T037 [P] [US3] Extend `…/cooknote-test/bookmark/BookmarkListIT.java`: after the owner edits
  name, classification and durations, and changes their username, the next list read shows the new
  values (FR-007, FR-PRF-04).
- [X] T038 [P] [US3] Extend `…/cooknote-test/recipe/RecipeOwnershipIT.java`: a user who saved a
  recipe still gets 404 on `GET`/`PUT`/`DELETE /api/v1/recipes/{id}` and on
  `PUT /api/v1/recipes/{id}/visibility` (FR-BMK-04, FR-015).

### Implementation for User Story 3

- [X] T039 [US3] Confirm no code change is needed: the list reads live rows (research R6). If T037
  or T038 fails, fix `…/cooknote/bookmark/BookmarkRepository.java` so the list reads current
  `recipe` and `user_account` values; record the outcome in this task.
  **Outcome**: T037 and T038 passed with no code change.

**Checkpoint**: T037–T038 pass.

---

## Phase 6: User Story 4 - Unavailable recipes leave Saved (Priority: P1)

**Goal**: Make-private, recipe deletion and account deletion remove bookmarks atomically; Saved never
shows an unavailable recipe.

**Independent Test**: B and C save three of A's recipes; A makes one private, deletes another, then
deletes the account; each affected recipe leaves both Saved lists, and republishing restores nothing.

### Tests for User Story 4 ⚠️ (write first; they must fail)

- [X] T040 [P] [US4] Create `…/cooknote-test/bookmark/BookmarkConsistencyIT.java` per quickstart
  SC-003 and SC-004:
  - make-private removes every bookmark to the recipe and logs
    `BOOKMARKS_REMOVED_RECIPE_PRIVATE` with the count; making it public again restores none;
    `PUBLIC` → `PUBLIC` publishes no event; make-private with no bookmarks works;
  - recipe deletion and the creator's account deletion remove the bookmarks to those recipes;
  - the saver's account deletion removes only their bookmarks;
  - 20 rounds each of save ∥ make-private and save ∥ delete in parallel threads: no bookmark to a
    private or missing recipe remains, and each save answered 200 or 404.
- [X] T041 [P] [US4] Extend `…/cooknote-test/recipe/RecipeVisibilityIT.java`,
  `…/cooknote-test/recipe/RecipeDeletionIT.java` and `…/cooknote-test/account/AccountDeletionIT.java`
  with bookmark assertions (bookmarks both ways for account deletion), responses unchanged.
- [X] T042 [P] [US4] Create `frontend/src/features/recipes/RecipeUnavailable.test.tsx`: "Back to
  Saved" when opened from Saved, otherwise "Back to Explore" (FR-010).

### Implementation for User Story 4

- [X] T043 [US4] Create `…/cooknote/recipe/RecipeMadePrivate.java` (`recipeId`, `ownerId`; doc
  comment like `RecipeDeleted`) and publish it in `…/cooknote/recipe/RecipeService.java`
  `applyVisibility` after `setVisibility`, only on `PUBLIC` → `PRIVATE` (research R4). Inject
  nothing new: `ApplicationEventPublisher` is already there.
- [X] T044 [US4] Create `…/cooknote/bookmark/BookmarkCleanup.java`: synchronous `@EventListener` on
  `RecipeMadePrivate` calling `deleteForRecipe` and logging the count with the owner's ID (FR-011,
  FR-017).
- [X] T045 [US4] Update `frontend/src/features/recipes/RecipeUnavailable.tsx` to take the way back
  from navigation state (Saved or Explore), and pass the state through from `RecipePage`.

**Checkpoint**: All four stories work; T040–T042 pass.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Security, logging, accessibility, end-to-end journeys and documentation across stories.

- [X] T046 [P] Extend `…/cooknote-test/shared/security/CsrfIT.java`: `PUT` and `DELETE
  /api/v1/bookmarks/{id}` without the CSRF header → 403 and nothing changes.
- [X] T047 [P] Extend `…/cooknote-test/shared/security/SensitiveLoggingIT.java` per quickstart
  SC-007: a unique marker in a saved recipe's name is absent from logs during save, list, remove and
  make-private.
- [X] T048 [P] Extend `…/cooknote-test/shared/web/ApiDocsIT.java`: the four bookmark operations are
  documented.
- [X] T049 [P] Extend `…/cooknote-test/recipe/ExploreListIT.java`: Explore paging still works with
  `KeysetCursor` (a cursor from page 1 fetches page 2).
- [X] T050 Add to `frontend/e2e/helpers.ts`: `bookmarkRecipeViaUi(page)`, and `'Saved'` in
  `navLink`'s names.
- [X] T051 Create `frontend/e2e/saved-recipes.spec.ts` per quickstart SC-001 and SC-006: journeys 3–6
  with two browser contexts, plus the timed save-to-Saved step and the anonymous "Log in to save"
  return.
- [X] T052 Extend `frontend/e2e/accessibility.spec.ts` and `frontend/e2e/keyboard.spec.ts` per
  quickstart SC-008: Saved with cards and empty, the public view's save control in both states;
  keyboard-only save, open Saved, open a card, remove with focus on the next card.
- [X] T053 [P] Update `README.md` (saved recipes, routes, endpoints) and `CLAUDE.md` "Current state"
  (feature 006: `bookmark` package, endpoints, migration `V8`, `RecipeMadePrivate`, `/saved`,
  `features/saved`, `KeysetCursor` in `shared/web`).
- [X] T054 Run everything in quickstart.md "Automated checks": `.\mvnw verify` (includes Spotless),
  `npm run lint`, `npm run format:check`, `npm test`, `npm run build`, and `npm run test:e2e` with
  the app running. Report results verbatim; fix failures before reporting done.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Setup; blocks every story. T004 before T010 and T011; T005
  before T022.
- **US1 (Phase 3)**: after Foundational.
- **US2 (Phase 4)**: after Foundational; its UI builds on US1's `SavedCard`, `SavedPage` and
  `SaveRecipeButton` (T025–T028), and `BookmarkService`/`BookmarkController` (T023–T024).
- **US3 (Phase 5)**: after US1 (needs the list endpoint).
- **US4 (Phase 6)**: backend after Foundational and T023 (save, for the race tests); frontend after
  T026.
- **Polish (Phase 7)**: after all stories.

### Within each story

- Tests first; they must fail.
- Backend: query/validation → service → controller. Frontend: component → screen → wiring.

### Parallel Opportunities

- Phase 2: T002, T003, T006–T009, T012, T013 in parallel; then T004 → T010 → T011.
- US1: all test tasks T014–T021 in parallel; T025 and T027 in parallel with the backend tasks.
- US2: T030–T033 in parallel.
- US3: T037 and T038 in parallel.
- US4: T040–T042 in parallel; T043/T044 (backend) in parallel with T045 (frontend).
- Polish: T046–T049 and T053 in parallel.

---

## Parallel Example: User Story 1

```text
Task: "Create BookmarkApiIT (save and state) in …/cooknote-test/bookmark/BookmarkApiIT.java"
Task: "Create BookmarkListIT (order and paging) in …/cooknote-test/bookmark/BookmarkListIT.java"
Task: "Create SaveRecipeButton.test.tsx in frontend/src/features/saved/"
Task: "Create SavedPage.test.tsx in frontend/src/features/saved/"
```

## Parallel Example: User Story 4

```text
Task: "Create BookmarkConsistencyIT in …/cooknote-test/bookmark/BookmarkConsistencyIT.java"
Task: "Extend RecipeVisibilityIT, RecipeDeletionIT and AccountDeletionIT with bookmark assertions"
Task: "Create RecipeUnavailable.test.tsx in frontend/src/features/recipes/"
```

---

## Implementation Strategy

### MVP first (User Story 1)

1. Phase 1 and Phase 2.
2. Phase 3 (US1): users can save and see Saved.
3. Stop and validate US1 with its tests. Note: US4 must ship in the same pull request, because
   without it a recipe made private would stay bookmarked (BR-04).

### Incremental delivery

1. Foundation → US1 (save, Saved) → US2 (remove) → US3 (live reference, mostly tests) → US4
   (privacy and deletion consistency) → Polish.
2. Run the story's tests at each checkpoint; the feature is mergeable only after Phase 7 (T054).

---

## Notes

- [P] tasks touch different files and depend on no unfinished task.
- Every task traces to spec FRs through plan.md and research.md.
- Commit only when the owner asks.
- Never build excluded items: save counts, notifications, collections, Explore card save controls,
  Saved search or filters.
