---

description: "Task list for feature 004 — Recipe Management"
---

# Tasks: Recipe Management

**Input**: Design documents from `specs/004-recipe-management/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/recipes-api.md](contracts/recipes-api.md),
[contracts/ui-screens.md](contracts/ui-screens.md), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III). Each story starts with its tests. The tests must fail
before the implementation tasks of that story are done. Backend integration tests use
Testcontainers (`test` profile) and `MutableTestClock`, as in feature 003.

**Organization**: Tasks are grouped by user story (spec.md):
- **US1**: see my recipes and open one (P1)
- **US2**: edit a recipe (P1)
- **US3**: find a recipe quickly (P2)
- **US4**: delete a recipe (P2)

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an unfinished task)
- **[Story]**: The user story the task belongs to
- Paths are from the repository root.
  - Backend Java paths are abbreviated: `…/cooknote/` means
    `backend/src/main/java/com/nikhilamin/cooknote/`.
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm a green baseline on the feature branch. There are no new dependencies or
settings (research R12).

- [X] T001 Run `.\mvnw verify` in `backend/` and `npm run lint`, `npm run format:check`, `npm test`, `npm run build` in `frontend/` on branch `004-recipe-management`; record any pre-existing failure verbatim before changing code

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Indexes, the shared recipe error codes and log, the derived total time, the
owner-scoped lookup, the signed-in layout and navigation, and the frontend API module. Every
story needs these.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation

- [X] T002 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java`:
  - the schema is at version 6;
  - `recipe_owner_idx` no longer exists;
  - `recipe_owner_updated_idx`, `recipe_owner_created_idx` and `recipe_owner_name_idx` exist with
    the columns in data-model.md "Migration V6".
- [X] T003 [P] Create `…/cooknote-test/recipe/RecipeTest.java`. Test `totalMinutes()` for (set, set), (set, null), (null, set), (null, null), including 0 values (research R8; data-model.md `recipe.prep_minutes`, `recipe.cook_minutes`; SC-004).
- [X] T004 [P] Create `frontend/src/components/AppNav.test.tsx`:
  - links My Recipes (`/`), Add Recipe (`/recipes/new`) and Account (`/account`) inside `nav[aria-label="Main"]`;
  - `aria-current="page"` on the active destination only;
  - a "Skip to content" link from `SignedInLayout` that targets `<main>`.

  See contracts/ui-screens.md "Signed-in layout and navigation".
- [X] T005 [P] Extend `frontend/src/features/account/AccountSettingsPage.test.tsx`. A **Log out** button logs out, signs the user out in the auth context and navigates to `/login`, and shows the failure message when logout fails. This is the behaviour moved from `LandingPage`.

### Implementation for the foundation

- [X] T006 Create `backend/src/main/resources/db/migration/V6__recipe_list_indexes.sql` exactly as in data-model.md "Migration V6" (owner-leading indexes for `recipe.owner_id`, `recipe.updated_at`, `recipe.created_at`, `recipe.name`, `recipe.id`), with a header comment that cites the spec and research R4.
- [X] T007 [P] Add `totalMinutes()` to `…/cooknote/recipe/Recipe.java`: the sum when both `prepMinutes` and `cookMinutes` are non-null, otherwise `null`. It is never stored (BR-09; data-model.md `recipe.prep_minutes`, `recipe.cook_minutes`).
- [X] T008 [P] Create `…/cooknote/recipe/RecipeErrors.java` with `RECIPE_NOT_FOUND` (404) and `RECIPE_VERSION_CONFLICT` (409), using the `detail` texts in contracts/recipes-api.md "Error codes added by this feature". Build them on the existing `ApiProblemException` the way `submission/SubmissionErrors.java` does.
- [X] T009 [P] Create `…/cooknote/recipe/RecipeEventLog.java` (logger `cooknote.recipe`, mirroring `submission/SubmissionEventLog.java`). Events are `RECIPE_UPDATED`, `RECIPE_UPDATE_CONFLICT` and `RECIPE_DELETED`; the parameters are the recipe ID and the internal user ID only (research R9, FR-019).
- [X] T010 [P] Add `Optional<Recipe> findByIdAndOwnerId(UUID id, UUID ownerId)` to `…/cooknote/recipe/RecipeRepository.java` (data-model.md `recipe.id`, `recipe.owner_id`; research R7).
- [X] T011 [P] Create `…/cooknote/recipe/dto/RecipeResponse.java`, `RecipeSummary.java` and `RecipePage.java` records with the members in contracts/recipes-api.md:
  - `RecipeResponse` is the shared response, with `static from(Recipe)`;
  - `RecipeSummary` and `RecipePage` are the list item and page.
  - `totalMinutes` comes from T007.
  - `version` comes from data-model.md `recipe.version`.
- [X] T012 Create `…/cooknote/recipe/RecipeController.java` at `@RequestMapping("/api/v1/recipes")` with the OpenAPI tag "Recipes". It is thin and delegates to `RecipeService`. A malformed `{id}` path variable maps to `RECIPE_NOT_FOUND`, as `SubmissionController` handles malformed IDs (research R7). Endpoints are added in later tasks.
- [X] T013 [P] Create `frontend/src/components/SignedInLayout.tsx` (skip link, `AppNav`, `<Outlet/>`) and `frontend/src/components/AppNav.tsx`:
  - a bottom bar at ≤ 640 px and a top bar above that;
  - Add Recipe as the raised primary action;
  - targets ≥ 44 px;
  - the page gets bottom padding so the bar never covers it.

  Put the styles in `frontend/src/styles/global.css` or a new `frontend/src/components/AppNav.css`, using the tokens in `frontend/src/styles/tokens.css` (contracts/ui-screens.md).
- [X] T014 Restructure `frontend/src/App.tsx`: nest every signed-in route under one layout route `RequireAuth` → `SignedInLayout`; `/` keeps rendering `LandingPage` until T029; anonymous routes and `/status` stay outside (research R10). Make the existing App and route tests pass.
- [X] T015 [P] Move **Log out** from `frontend/src/features/account/LandingPage.tsx` to the end of `frontend/src/features/account/AccountSettingsPage.tsx`, as a secondary button with the same busy text and error handling (makes T005 pass).
- [X] T016 [P] Update `frontend/e2e/helpers.ts` and `frontend/e2e/account-journey.spec.ts` so that logout goes through Account settings.
- [X] T017 [P] Create `frontend/src/features/recipes/recipesApi.ts` and `recipesApi.test.ts`:
  - types `Recipe`, `RecipeSummary`, `RecipePage`, `RecipeListParams`;
  - error mapping that turns `RECIPE_NOT_FOUND` and `RECIPE_VERSION_CONFLICT` into typed failures and reuses `toSubmissionFailure`-style field-error mapping (`fieldKey`) from `frontend/src/features/submissions/submissionsApi.ts`;
  - only the `getRecipe` and `listRecipes` (page/size only) calls for now, over `getJson` in `frontend/src/api/client.ts`.

**Checkpoint**: `.\mvnw verify` and `npm test` are green. Every signed-in screen shows the
navigation, and Log out works from Account settings.

---

## Phase 3: User Story 1 - See my recipes and open one (Priority: P1) 🎯 MVP

**Goal**: My Recipes is the home screen and lists only the user's own recipes, most recently
updated first, page by page. Each recipe opens its details. The saved-recipe confirmation links
to the recipe.

**Independent Test**: For a user with three recipes and another user with one, My Recipes shows
exactly the three, in the default order. Opening one shows every field correctly, including
"Not specified" times.

### Tests for User Story 1 ⚠️ (write first; they must fail)

- [X] T018 [P] [US1] Create `…/cooknote-test/recipe/RecipeApiIT.java` (details part):
  - `GET /api/v1/recipes/{id}` returns every `RecipeResponse` member;
  - ingredients and steps come back in saved order;
  - `totalMinutes` follows T003's cases;
  - 401 without a session;
  - `Cache-Control: no-store`.

  Seed recipes through the 003 save flow or the repository.
- [X] T019 [P] [US1] Create `…/cooknote-test/recipe/RecipeListIT.java` (default-order part):
  - `GET /api/v1/recipes` lists only the caller's recipes, ordered `updated_at DESC, id DESC`;
  - with `size=2`, paging returns every recipe once and `hasMore` is correct;
  - an empty list for a new user;
  - `page`/`size` out of range → 400 `VALIDATION_FAILED` with field `page`/`size` `OUT_OF_RANGE` (contracts/recipes-api.md).
- [X] T020 [P] [US1] Create `…/cooknote-test/recipe/RecipeOwnershipIT.java` (read part). `GET` of another user's recipe, an unknown UUID and a malformed ID → 404 `RECIPE_NOT_FOUND`; the list never contains foreign recipes (SC-007).
- [X] T021 [P] [US1] Create `frontend/src/features/recipes/formatMinutes.test.ts`:
  - `null` → "Not specified";
  - 0 → "0 minutes", 1 → "1 minute", 45 → "45 minutes";
  - 60 → "1 hour", 90 → "1 hour 30 minutes".
- [X] T022 [P] [US1] Create `frontend/src/features/recipes/MyRecipesPage.test.tsx` (US1 part):
  - loading, error with **Try again**, and the empty state with an Add Recipe link;
  - cards with the name link, the classification text, and the total time or "Total time not specified";
  - **Load more** appends and keeps focus;
  - the **Pending AI submissions** link.
- [X] T023 [P] [US1] Create `frontend/src/features/recipes/RecipeDetailsPage.test.tsx` (US1 part):
  - all facts in a `<dl>`, ingredients as "quantity unit name" with empty parts left out, numbered steps;
  - servings left out when null;
  - "Not specified" cases, created and updated `<time>` elements;
  - the not-found view on 404;
  - the `<h1>` is the recipe name.
- [X] T024 [P] [US1] Extend `frontend/src/features/submissions/SubmissionPage.test.tsx`. The `SAVED` view links **View recipe** (`/recipes/{recipeId}`), **My Recipes** (`/`) and **Add another recipe** (research R13).
- [X] T025 [P] [US1] Extend `frontend/src/auth/returnTo.test.ts`. `/recipes/<uuid>` and `/recipes/<uuid>/edit` are allowed, and other shapes are refused.

### Implementation for User Story 1

- [X] T026 [US1] Create `…/cooknote/recipe/RecipeQueryRepository.java`. Its `JdbcClient` projection is the research R2 query with only the `owner_id` filter, `ORDER BY updated_at DESC, id DESC` and `LIMIT size+1 OFFSET page*size`. It reads only the card columns `recipe.id`, `recipe.name`, `recipe.classification`, `recipe.prep_minutes`, `recipe.cook_minutes` and `recipe.updated_at` (data-model.md), never the ingredients or steps.
- [X] T027 [US1] Add `list(ownerId, page, size)` and `get(ownerId, id)` to `…/cooknote/recipe/RecipeService.java` (read-only transactions). `get` uses `findByIdAndOwnerId` and throws `RECIPE_NOT_FOUND`. Validate `page` ≥ 0 and `size` 1–50 with field errors.
- [X] T028 [US1] Add `GET /api/v1/recipes` (`page`, `size`) and `GET /api/v1/recipes/{id}` to `…/cooknote/recipe/RecipeController.java` (contracts/recipes-api.md). Make T018–T020 pass.
- [X] T029 [P] [US1] Create `frontend/src/features/recipes/formatMinutes.ts` (makes T021 pass).
- [X] T030 [US1] Create `frontend/src/features/recipes/RecipeCard.tsx`, `MyRecipesPage.tsx` and `recipes.css` per contracts/ui-screens.md "My Recipes": no search controls yet, plus the polite count announcement and Load more. Route `/` to `MyRecipesPage` in `frontend/src/App.tsx`. Delete `frontend/src/features/account/LandingPage.tsx` and `LandingPage.test.tsx` (FR-020). Makes T022 pass.
- [X] T031 [US1] Create `frontend/src/features/recipes/RecipeNotFound.tsx` and `RecipeDetailsPage.tsx` per contracts/ui-screens.md "Recipe details". There is no Delete yet. Include **Back to My Recipes**, which restores the list query when one was passed in navigation state. Add the route `/recipes/:id` in `frontend/src/App.tsx`. Makes T023 pass.
- [X] T032 [P] [US1] Update the `SAVED` view in `frontend/src/features/submissions/SubmissionPage.tsx` (makes T024 pass) and add the recipe path shapes to `frontend/src/auth/returnTo.ts` (makes T025 pass).
- [X] T033 [US1] Update the existing e2e specs that expected the old landing page (`frontend/e2e/ai-recipe-journey.spec.ts`, `keyboard.spec.ts`, `accessibility.spec.ts`, `helpers.ts`) to the My Recipes home and the new saved-confirmation links. Run `npm run test:e2e` with the app running.

**Checkpoint**: US1 works end to end. A saved recipe can be found on My Recipes and opened.

---

## Phase 4: User Story 2 - Edit a recipe (Priority: P1)

**Goal**: The owner edits every field with the same editor as the draft review, and stale edits
are refused with a conflict.

**Independent Test**: Edit every kind of field and save; the details show exactly the new values,
and `updatedAt` and `version` change. Invalid values change nothing. A second tab's save gets the
conflict notice.

### Tests for User Story 2 ⚠️

- [X] T034 [P] [US2] Extend `…/cooknote-test/recipe/RecipeTest.java`. `update(content, now)` replaces the name, classification, both lists (positions rewritten from 0), the minutes and the servings, and sets `updatedAt`. `id`, `ownerId`, `sourceSubmissionId` and `createdAt` are unchanged (data-model.md `recipe.*`, `recipe_ingredient`, `recipe_step`).
- [X] T035 [P] [US2] Extend `…/cooknote-test/recipe/RecipeApiIT.java` (edit part):
  - `PUT /api/v1/recipes/{id}` → 200 with the new values, a new `updatedAt` (from `MutableTestClock`) and an incremented `version`;
  - add, remove and reorder ingredients and steps;
  - clearing the optional fields stores `null`;
  - strings are trimmed;
  - every 003 save field error with its path, plus `version` `REQUIRED`, leaves the database unchanged;
  - a stale `version` → 409 `RECIPE_VERSION_CONFLICT`, reported before field errors;
  - `PUT` on a deleted ID → 404.
- [X] T036 [P] [US2] Create `…/cooknote-test/recipe/RecipeEditConcurrencyIT.java`. Two `PUT`s with the same `version`, released together through a latch, give exactly one 200 and one 409, and the stored content is the winner's. Repeat 20 times (SC-005).
- [X] T037 [P] [US2] Extend `…/cooknote-test/recipe/RecipeOwnershipIT.java`. A `PUT` on another user's recipe → 404, and the recipe is unchanged.
- [X] T038 [P] [US2] Extend `…/cooknote-test/shared/security/CsrfIT.java`. `PUT /api/v1/recipes/{id}` without `X-XSRF-TOKEN` → 403 `CSRF_TOKEN_INVALID`.
- [X] T039 [P] [US2] Create `frontend/src/components/recipe-editor/recipeForm.test.ts`:
  - `parseMinutes`: empty → null, whole number → that number, anything else → `'invalid'`;
  - `emptyToNull`;
  - `toRecipeContent` from the form state;
  - the field order for the error summary.
- [X] T040 [P] [US2] Create `frontend/src/features/recipes/EditRecipePage.test.tsx`:
  - the fields are prefilled from the recipe;
  - saving sends the content plus `version` and goes to the details with "Changes saved.";
  - 400 shows field errors and the summary;
  - 409 shows the conflict notice, and **Reload latest version** replaces the fields;
  - 404 shows the not-found message;
  - Save is disabled and labelled "Saving…" while busy;
  - Cancel links to the details.
- [X] T041 [P] [US2] Extend `frontend/src/features/recipes/RecipeDetailsPage.test.tsx`. The **Edit** link goes to `/recipes/:id/edit`, and the "Changes saved." status is shown once after an edit.

### Implementation for User Story 2

- [X] T042 [US2] Add `update(RecipeContent content, Instant now)` to `…/cooknote/recipe/Recipe.java`. It replaces the scalar fields and clears and refills both element collections (data-model.md `recipe.name`, `recipe.classification`, `recipe.prep_minutes`, `recipe.cook_minutes`, `recipe.servings`, `recipe.updated_at`, `recipe_ingredient`, `recipe_step`). Makes T034 pass.
- [X] T043 [P] [US2] Create `…/cooknote/recipe/dto/RecipeUpdateRequest.java`: the `RecipeContent` members plus `@Nullable Long version` (data-model.md `recipe.version`). It ignores unknown members, and `toString()` has no content.
- [X] T044 [US2] Add `update(ownerId, id, RecipeUpdateRequest)` to `…/cooknote/recipe/RecipeService.java` as specified in research R5:
  - load by owner;
  - a missing `version` → `version` `REQUIRED`;
  - a mismatch → `RECIPE_VERSION_CONFLICT` and log `RECIPE_UPDATE_CONFLICT`;
  - `RecipeContentRules.normalise` and `validate(SAVE)`;
  - `Recipe.update` with `Clock` time;
  - `saveAndFlush`, catching `ObjectOptimisticLockingFailureException` → `RECIPE_VERSION_CONFLICT`;
  - log `RECIPE_UPDATED`.
- [X] T045 [US2] Add `PUT /api/v1/recipes/{id}` to `…/cooknote/recipe/RecipeController.java`, returning 200 `RecipeResponse`. Makes T035–T038 pass.
- [X] T046 [US2] Move `IngredientListEditor.tsx`, `StepListEditor.tsx`, `rowList.tsx` and their tests from `frontend/src/features/submissions/` to `frontend/src/components/recipe-editor/`, and fix the imports (research R12).
- [X] T047 [US2] Extract `frontend/src/components/recipe-editor/RecipeContentFields.tsx` (name, the classification radio group, ingredients, steps, minutes with hints, servings and the live region) and `recipeForm.ts` (`parseMinutes`, `emptyToNull`, `toRecipeContent`, the field order, `MINUTES_INVALID`, `MINUTES_HINT`) from `frontend/src/features/submissions/ReviewPage.tsx`. Then refactor `ReviewPage.tsx` to use them, keeping its notes and save. Make `ReviewPage.test.tsx` and T039 pass, and add `RecipeContentFields.test.tsx` for the field wiring and error display.
- [X] T048 [US2] Add `updateRecipe(id, content, version)` (over `putJson`) to `frontend/src/features/recipes/recipesApi.ts`, with a test case in `recipesApi.test.ts`.
- [X] T049 [US2] Create `frontend/src/features/recipes/EditRecipePage.tsx` per contracts/ui-screens.md "Edit recipe". Add the route `/recipes/:id/edit` in `frontend/src/App.tsx`, and add the **Edit** link and the "Changes saved." status to `RecipeDetailsPage.tsx`. Makes T040 and T041 pass.

**Checkpoint**: US1 and US2 work. A recipe can be opened, edited and seen updated, and its card
moves to the top of My Recipes.

---

## Phase 5: User Story 3 - Find a recipe quickly (Priority: P2)

**Goal**: Name search, the Veg / Non-veg filter and the four sorts, all on the server, kept in the
URL.

**Independent Test**: With "Paneer Butter Masala" (Veg), "Butter Chicken" (Non-veg) and "Dal
Tadka" (Veg), search "butter" and filter Veg: only the paneer dish is shown. Each sort gives the
expected order.

### Tests for User Story 3 ⚠️

- [X] T050 [P] [US3] Create `…/cooknote-test/recipe/RecipeSortTest.java`. Each API value (`updated`, `newest`, `oldest`, `name`) maps to its enum and exact `ORDER BY` clause in research R2; unknown, null and case variants are handled as the contract says (data-model.md `RecipeSort`).
- [X] T051 [P] [US3] Create `…/cooknote-test/recipe/RecipeListQueryTest.java`:
  - `q` is stripped, and an empty value is no search;
  - 200 code points are accepted and 201 → `q` `TOO_LONG`;
  - U+0000 → `q` `INVALID`;
  - `classification` other than `VEG`/`NON_VEG` → `INVALID`;
  - the `page`/`size` bounds.

  See data-model.md `RecipeListQuery.q`, `.classification`, `.sort`, `.page`, `.size`.
- [X] T052 [P] [US3] Extend `…/cooknote-test/recipe/RecipeListIT.java`:
  - case-insensitive substring search (`BUTTER`), and `%`, `_` and `\` matched literally;
  - each filter;
  - for every filter × sort × (no search / a search), paging with `size=7` returns every match exactly once, in order;
  - name ties ordered by `created_at`, `id`;
  - invalid `sort`/`classification`/`q` → 400 with the field (SC-003).
- [X] T053 [P] [US3] Create `…/cooknote-test/recipe/RecipeListPerformanceIT.java`. Seed 1,000 recipes for one user (batch insert) plus another user's recipes. Every sort, with and without `q` and `classification`, has a 95th percentile of 20 runs under 1 s (SC-002).
- [X] T054 [P] [US3] Create `frontend/src/features/recipes/listQuery.test.ts` (URL params ↔ `RecipeListParams`: `type` `veg`/`nonveg`, `sort`, defaults left out, invalid values reset to the defaults) and `useDebouncedValue.test.ts` (300 ms, fake timers, cleanup).
- [X] T055 [P] [US3] Extend `frontend/src/features/recipes/MyRecipesPage.test.tsx`:
  - the search, Show radio group and Sort select read from and write to the URL;
  - typing sends one request after the pause and replaces the history entry;
  - the no-results state with **Clear search and filters**, which resets and focuses the search field;
  - the count announcement;
  - the query is restored on return from the details.

### Implementation for User Story 3

- [X] T056 [P] [US3] Create `…/cooknote/recipe/RecipeSort.java` (enum with the API value and the `ORDER BY` clause; default `UPDATED`) per research R2. Makes T050 pass.
- [X] T057 [P] [US3] Create `…/cooknote/recipe/RecipeListQuery.java` (record with static validation that returns `FieldError`s; lengths counted in code points with `RecipeContentRules.length`) per research R3 and data-model.md `RecipeListQuery`. Makes T051 pass.
- [X] T058 [US3] Extend `…/cooknote/recipe/RecipeQueryRepository.java`:
  - optional `classification = :classification`;
  - `strpos(lower(name), lower(:q)) > 0`;
  - `ORDER BY` from `RecipeSort` only;
  - every value bound as a parameter (research R2, R3).

  Switch `RecipeService.list` to take `RecipeListQuery`.
- [X] T059 [US3] Add the `q`, `classification` and `sort` parameters to `GET /api/v1/recipes` in `…/cooknote/recipe/RecipeController.java`. Makes T052 and T053 pass. If T053 fails, inspect `EXPLAIN` before changing anything, and report it.
- [X] T060 [P] [US3] Create `frontend/src/features/recipes/listQuery.ts` and `useDebouncedValue.ts` (makes T054 pass), and add the parameters to `listRecipes` in `recipesApi.ts`.
- [X] T061 [US3] Add the search region to `frontend/src/features/recipes/MyRecipesPage.tsx` per contracts/ui-screens.md "My Recipes": the labelled search input, the Show radio group, the Sort select, the URL state through `useSearchParams` (replace while typing), the no-results state, and passing the query to the details for **Back to My Recipes**. Makes T055 pass.

**Checkpoint**: US1–US3 work. Search, filter and sort combine, page correctly and survive
navigation.

---

## Phase 6: User Story 4 - Delete a recipe (Priority: P2)

**Goal**: Permanent deletion after the FR-REC-05 confirmation. The source submission and its
attempts go in the same transaction.

**Independent Test**: Delete through the dialog. The recipe, its children, its source submission
and that submission's attempts are gone, its link shows not-found, and the other recipes are
untouched. Cancelling deletes nothing.

### Tests for User Story 4 ⚠️

- [X] T062 [P] [US4] Create `…/cooknote-test/recipe/RecipeDeletionIT.java`:
  - `DELETE /api/v1/recipes/{id}` → 204;
  - no `recipe`, `recipe_ingredient`, `recipe_step`, `submission` or `analysis_attempt` rows remain for it;
  - the user's other recipes and submissions (including open ones) are unchanged;
  - `GET` of the recipe and of the source submission → 404;
  - a second `DELETE` → 404;
  - two simultaneous deletes → one 204 and one 404;
  - rollback: a test-only `@EventListener(RecipeDeleted)` bean that throws leaves the recipe and submission in place.

  See SC-006, research R6, and data-model.md "Operations and their transactions".
- [X] T063 [P] [US4] Extend `…/cooknote-test/recipe/RecipeOwnershipIT.java`. `DELETE` of another user's recipe and of an unknown or malformed ID → 404, and nothing is deleted.
- [X] T064 [P] [US4] Extend `…/cooknote-test/shared/security/CsrfIT.java`. `DELETE /api/v1/recipes/{id}` without the token → 403.
- [X] T065 [P] [US4] Create `frontend/src/features/recipes/DeleteRecipeDialog.test.tsx`:
  - stub `HTMLDialogElement.prototype.showModal` and `close` if jsdom lacks them;
  - the heading and the exact FR-REC-05 text from contracts/ui-screens.md;
  - initial focus on Cancel;
  - Escape and Cancel close it and return focus to Delete;
  - **Delete recipe** is busy and disabled;
  - 204 → navigate to `/` with the "Recipe deleted." state;
  - 404 → `/` with "This recipe no longer exists.";
  - an error keeps the dialog open with the message.
- [X] T066 [P] [US4] Extend `frontend/src/features/recipes/MyRecipesPage.test.tsx`. The deletion flash is announced once and does not come back after a reload.

### Implementation for User Story 4

- [X] T067 [P] [US4] Create `…/cooknote/recipe/RecipeDeleted.java` (a record with `recipeId`, `ownerId` and `sourceSubmissionId`, from data-model.md `recipe.id`, `recipe.owner_id` and `recipe.source_submission_id`). Add `@Lock(PESSIMISTIC_WRITE) findByIdAndOwnerIdForUpdate` to `…/cooknote/recipe/RecipeRepository.java`.
- [X] T068 [P] [US4] Add `deleteOwned(UUID id, UUID ownerId)` (`DELETE FROM submission WHERE id = ? AND owner_id = ?`, returning the row count) to `…/cooknote/submission/SubmissionRepository.java`, and add `SOURCE_SUBMISSION_DELETED` to `…/cooknote/submission/SubmissionEventLog.java`.
- [X] T069 [US4] Create `…/cooknote/submission/SourceSubmissionCleanup.java`. A synchronous `@EventListener(RecipeDeleted)` calls `deleteOwned`, so the attempts cascade, and logs `SOURCE_SUBMISSION_DELETED` (research R6).
- [X] T070 [US4] Add `delete(ownerId, id)` to `…/cooknote/recipe/RecipeService.java`, following the research R6 order in one transaction:
  1. lock with `findByIdAndOwnerIdForUpdate`, or throw `RECIPE_NOT_FOUND`;
  2. `delete` then `flush`;
  3. publish `RecipeDeleted`;
  4. log `RECIPE_DELETED`.
- [X] T071 [US4] Add `DELETE /api/v1/recipes/{id}` (204) to `…/cooknote/recipe/RecipeController.java`. Makes T062–T064 pass.
- [X] T072 [P] [US4] Add `deleteRecipe(id)` (over `deleteJson`) to `frontend/src/features/recipes/recipesApi.ts`, with a test case.
- [X] T073 [US4] Create `frontend/src/features/recipes/DeleteRecipeDialog.tsx` (native `<dialog>`, research R11, contracts/ui-screens.md "Delete confirmation"). Add the **Delete** button that opens it to `RecipeDetailsPage.tsx`, and the flash message to `MyRecipesPage.tsx`, consumed once from navigation state. Makes T065 and T066 pass.

**Checkpoint**: All four stories work independently and together.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Logging, API docs, the end-to-end journey, accessibility, documentation and the full
validation.

- [X] T074 [P] Extend `…/cooknote-test/shared/security/SensitiveLoggingIT.java`. Unique markers in a recipe name, in edited step text and in a `q` search value never appear in the captured log output, and update, conflict and delete events are logged with their IDs (SC-009, FR-019).
- [X] T075 [P] Extend `…/cooknote-test/shared/web/ApiDocsIT.java`. The OpenAPI document contains `GET /api/v1/recipes`, and `GET`, `PUT` and `DELETE /api/v1/recipes/{id}`, under the tag "Recipes".
- [X] T076 [P] Create `frontend/e2e/recipe-management.spec.ts`:
  - add a recipe through AI (reuse `addRecipeViaUi` from `helpers.ts`), plus two more with different names and classifications;
  - search by part of a name and open the recipe, timing it under 15 s (SC-001);
  - edit the name and the minutes, and check the details and the total time;
  - check the conflict notice in a second page;
  - delete through the dialog, and check "Recipe deleted.", that the recipe is gone from the list, and that the old recipe and submission URLs show not-found (SC-008).
- [X] T077 [P] Extend `frontend/e2e/accessibility.spec.ts` (axe, zero WCAG 2.2 AA violations on My Recipes with results, empty and no-results, on the details, the open delete dialog, Edit, and the bottom navigation at a phone width) and `frontend/e2e/keyboard.spec.ts` (US1–US4 with the keyboard only, including the skip link and dialog focus return). Covers SC-010.
- [X] T078 [P] Update `README.md` (managing recipes: list, search, edit, delete; Log out location) and the "Current state" section of `CLAUDE.md`:
  - feature 004 endpoints and routes;
  - the `V6` migration;
  - My Recipes as home;
  - the signed-in layout;
  - deleting a recipe deletes its source submission (ADR-0011 note).
- [X] T079 Run the full validation:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`;
  - `npm run test:e2e` with the database, backend and dev server running.

  Report results verbatim and fix any failures.
- [X] T080 Walk through quickstart.md "Manual walk-through" steps 1–8 and check that every SC in quickstart.md has a passing test. Mark the tasks done in this file.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Setup. **Blocks all stories.**
- **US1 (Phase 3)**: after Foundational. It is the MVP.
- **US2 (Phase 4)**: after Foundational. Its screens hang off the US1 details page (T049 edits
  `RecipeDetailsPage.tsx` from T031), so do it after US1. The backend tasks T034–T045 need only
  the foundation.
- **US3 (Phase 5)**: after US1, because it extends `RecipeQueryRepository` (T026),
  `RecipeService.list` and `MyRecipesPage` (T030).
- **US4 (Phase 6)**: after US1, because it extends the details page (T031). The backend tasks
  T062–T071 need only the foundation.
- **Polish (Phase 7)**: after all stories.

### Within each story

Tests first (they fail), then backend model/service/controller, then the frontend API, then the
screens. Tasks that touch the same file run in task order.

### Parallel Opportunities

- Phase 2: T002–T005 (tests) together; T007–T011, T013, T015–T017 together after T006.
- US1: T018–T025 together; T029 and T032 alongside T026–T028.
- US2: T034–T041 together; T043 alongside T042; T046–T048 (frontend) alongside T042–T045 (backend).
- US3: T050–T055 together; T056, T057 and T060 together.
- US4: T062–T066 together; T067, T068 and T072 together.
- US2, US3 and US4 backend work can proceed in parallel after US1's backend (T026–T028).
- Polish: T074–T078 together.

---

## Parallel Example: User Story 2

```text
# Tests together:
T035 RecipeApiIT (edit part)        T036 RecipeEditConcurrencyIT
T037 RecipeOwnershipIT (PUT)        T038 CsrfIT (PUT)
T039 recipeForm.test.ts             T040 EditRecipePage.test.tsx

# Then backend and frontend tracks in parallel:
Backend:  T042 Recipe.update → T044 RecipeService.update → T045 PUT endpoint
Frontend: T046 move editor → T047 extract RecipeContentFields → T048 updateRecipe → T049 EditRecipePage
```

## Parallel Example: User Story 4

```text
Backend:  T067 RecipeDeleted + lock query ┐
          T068 SubmissionRepository.deleteOwned ┴→ T069 listener → T070 RecipeService.delete → T071 DELETE endpoint
Frontend: T072 deleteRecipe → T073 DeleteRecipeDialog + details + flash
```

---

## Implementation Strategy

### MVP first (User Story 1)

1. Phase 1 and Phase 2 (navigation, indexes, shared errors and logs).
2. Phase 3 (US1): users can see and open their saved recipes. This closes the gap 003 left ("no
   recipe view yet").
3. **Stop and validate**: run the US1 tests and the updated e2e specs.

### Incremental delivery

1. US2, edit (P1).
2. US3, search, filter and sort (P2).
3. US4, delete (P2).
4. Polish: logging, API docs, the e2e journey, accessibility, docs, full validation.

Each increment leaves `.\mvnw verify` and `npm test` green.

---

## Notes

- Every task traces to the spec FRs and the requirement IDs through the plan and research
  references.
- Never build anything for publishing, photos or bookmarks (spec Scope, Constitution II).
- Commit only when the owner asks.
