---

description: "Task list for feature 010 — Guided Recipe Creation with Background AI Review"
---

# Tasks: Guided Recipe Creation with Background AI Review

**Input**: Design documents from `specs/010-guided-recipe-creation/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/submissions-api.md](contracts/submissions-api.md),
[contracts/analyzer-contract.md](contracts/analyzer-contract.md),
[contracts/admin-api.md](contracts/admin-api.md), [contracts/ui-screens.md](contracts/ui-screens.md),
[quickstart.md](quickstart.md), constitution 2.0.0, ADR-0007 (amended)

**Tests**: Mandatory (Constitution III).
- Each phase starts with its tests, and they must fail before that phase's implementation is done.
- Backend integration tests use Testcontainers (`test` profile), the poller disabled, and
  `AnalysisWorker.runOnce()`. Never use `@DirtiesContext`. All ITs share one database, so tests
  never assume empty tables.

**Organization** (spec.md user stories):
- **US1**: add a recipe and move on (P1)
- **US2**: edit, retry or delete an unfinished entry (P1)
- **US3**: make a recipe public or private from My Recipes (P2)
- **US4**: administrators keep monitoring analysis (P2)

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (a different file, and no dependency on an unfinished task).
- **[Story]**: The user story the task belongs to.
- Paths are from the repository root. Two abbreviations are used:
  - `…/cooknote/` means `backend/src/main/java/com/nikhilamin/cooknote/`;
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm a green baseline on the feature branch. No new dependencies or settings are
needed (plan.md, Technical Context).

- [X] T001 Run `.\mvnw verify` in `backend/`, and `npm run lint`, `npm test`, `npm run build` in `frontend/`, on branch `010-guided-recipe-creation`; record any failure verbatim before changing code

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The new schema, state model, analyzer contract and automatic-save completion that
every story needs (research R1–R4, R9, R10). The old save flow stops existing here, so the test
helpers that used it are moved in this phase too.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for Phase 2

- [X] T002 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java` for V12. Seed V11-shaped rows, then migrate. Check that:
  - an `ANALYSIS_READY` row with ingredients becomes `SAVED`, with a `PRIVATE` recipe whose id equals `planned_recipe_id` and whose ingredients and steps keep positions from 0;
  - an `ANALYSIS_READY` row with zero ingredients becomes `FAILED` / `RULE_VIOLATION`;
  - `SAVED` rows get `planned_recipe_id` = their recipe id;
  - `original_text` is now `method_text`, with `title` and `ingredients_text` null;
  - the `draft` column is gone, and the status check refuses `ANALYSIS_READY`

  (data-model.md "Migration V12 outline", research R10)
- [X] T003 [P] Rename `…/cooknote-test/submission/OriginalTextImmutabilityIT.java` to `SubmissionGuardTriggerIT.java` and rewrite it. The trigger must refuse:
  - a change to `owner_id` or `planned_recipe_id` in any status;
  - a change to `title`, `ingredients_text` or `method_text` while `PROCESSING` or `SAVED`.

  It must allow them while `PENDING_ANALYSIS` or `FAILED` (data-model.md `submission.title`, `submission.ingredients_text`, `submission.method_text`, `submission.planned_recipe_id`; research R1)
- [X] T004 [P] Update `…/cooknote-test/submission/SubmissionStatusTest.java` for the four statuses and the transitions in data-model.md "State transitions" (`PROCESSING → SAVED`, no `ANALYSIS_READY`)
- [X] T005 [P] Update `…/cooknote-test/submission/analysis/DraftValidatorTest.java`: `notes` is now an unknown member (`SCHEMA_VIOLATION`), and a body without `notes` is valid (contracts/analyzer-contract.md "Output schema")
- [X] T006 [P] Update `…/cooknote-test/submission/analysis/FakeRecipeAnalyzerTest.java` for `AnalysisRequest(title, ingredients, method, attempt)`. Check that:
  - the name equals the title;
  - there is one ingredient per non-blank line, with quantity and unit split and a whole-line name when nothing is recognised;
  - steps come from the method;
  - null title or ingredients fall back to the legacy rules;
  - `#fake:` markers are read from the method;
  - no `notes` member is output

  (contracts/analyzer-contract.md "FakeRecipeAnalyzer behaviour")
- [X] T007 [P] Rewrite `…/cooknote-test/submission/AnalysisWorkerIT.java` (claim, then complete). Check that:
  - a valid result makes the entry `SAVED`, with exactly one `PRIVATE` recipe, `published_at` null, `id = planned_recipe_id`, and name = title;
  - a result breaking the save rules (zero ingredients, through a stub analyzer) gives `FAILED` / `RULE_VIOLATION` and no recipe;
  - a stale attempt number changes nothing;
  - the attempt is `SUCCEEDED` or `FAILED`

  (research R3; data-model.md invariants 1, 2, 6)
- [X] T008 [P] Delete `…/cooknote-test/submission/SaveRecipeIT.java` and `…/cooknote-test/photo/DraftPhotoSaveIT.java`, because the save endpoint is removed (contracts/submissions-api.md "Removed"). Add one assertion to `…/cooknote-test/submission/SubmissionApiIT.java` that `POST /api/v1/submissions/{id}/recipe` answers 404

### Implementation for Phase 2

- [X] T009 Write `backend/src/main/resources/db/migration/V12__guided_recipe_creation.sql`, following data-model.md "Migration V12 outline" steps 1–5:
  - rename `original_text` to `method_text`;
  - add `submission.title`, `submission.ingredients_text`, `submission.version` and `submission.planned_recipe_id`, with their checks and backfill;
  - convert the `ANALYSIS_READY` rows;
  - drop `draft` and `submission_draft_ck`, and narrow the status check;
  - replace the trigger with `submission_guard_columns`.

  Leave `submission_photo` to T028; add it in this same file before the first commit of the feature, since applied migrations are never edited.
- [X] T010 [P] Update `…/cooknote/submission/SubmissionStatus.java`: remove `ANALYSIS_READY`, and allow `PROCESSING → SAVED` (data-model.md "State transitions")
- [X] T011 [P] Change `…/cooknote/submission/analysis/AnalysisRequest.java` to `(title, ingredients, method, attemptNumber)`, with `toString` free of text. Remove `notes` from `…/cooknote/submission/analysis/Draft.java` and from `…/cooknote/submission/analysis/DraftValidator.java` (allowed members, parse, `toJson`) (contracts/analyzer-contract.md)
- [X] T012 Update `…/cooknote/submission/analysis/FakeRecipeAnalyzer.java` per contracts/analyzer-contract.md "FakeRecipeAnalyzer behaviour":
  - the title becomes the name;
  - ingredients are read line by line, reusing the existing quantity and unit patterns;
  - classification reads all three texts;
  - failure simulation reads the method;
  - the `Notes` machinery is removed.

  Update `FakeFailureSimulation.java` only if its signature needs it.
- [X] T013 Update `…/cooknote/submission/SubmissionRow.java` and `…/cooknote/submission/SubmissionRepository.java` for the V12 columns:
  - `SELECT_OWNED` and `mapRow` read title, ingredients, method, version, `planned_recipe_id`; `draft` is gone;
  - `insert(id, owner, texts, plannedRecipeId, now)`;
  - `claim` returns the three texts and `planned_recipe_id` in `Claimed`;
  - `completeReady` is replaced by `completeSaved(id, attemptNo, now)` (`PROCESSING → SAVED`, fenced);
  - `markSaved` is removed;
  - `lockForAdmin` drops `ANALYSIS_READY`

  (research R2, R3; data-model.md `submission.*`)
- [X] T014 [P] In `…/cooknote/recipe/Recipe.java`, make `create(...)` take the recipe ID. In `…/cooknote/recipe/RecipeService.java`, replace `createFromReview` with `createFromAnalysis(ownerId, submissionId, recipeId, content, now)`, still `Propagation.MANDATORY`, validating with `Mode.SAVE` (research R3, R4)
- [X] T015 Rewrite the completion in `…/cooknote/submission/AnalysisWorker.java` per research R3:
  - build `RecipeContent` from the draft, with the name = the trimmed title when present;
  - check `RecipeContentRules` (SAVE) before the transaction, and fail with `RULE_VIOLATION` plus a detail of field paths and codes only;
  - in one transaction: `completeSaved`, `recipeService.createFromAnalysis` with `planned_recipe_id`, then finish the attempt `SUCCEEDED`;
  - log `ANALYSIS_SUCCEEDED` and `RECIPE_CREATED` through `SubmissionEventLog`.

  Pass the three texts in `AnalysisRequest`. The photo promotion hook is added in T031.
- [X] T016 Remove the save flow from `…/cooknote/submission/SubmissionService.java` and `…/cooknote/submission/SubmissionController.java`:
  - `save`, `requireSavable`, `notSavable`, `savedView` and both `POST /{id}/recipe` handlers;
  - delete `…/cooknote/submission/dto/SaveRecipeRequest.java` and `SaveRecipeResponse.java`;
  - in `SubmissionService.retry` and `adminRetry`, drop the `ANALYSIS_READY` cases;
  - in `…/cooknote/submission/SubmissionEventLog.java`, replace `RECIPE_SAVED` with `RECIPE_CREATED`, and add `ENTRY_EDITED` and `ENTRY_DELETED` (research R15).
- [X] T017 Update the shared test helpers to the new schema and flow:
  - `…/cooknote-test/submission/SubmissionTestSupport.java`: `submit(client, title, ingredients, method)`; `saveBody` removed; add `runAnalysis(worker)` and `recipeIdOf(jdbc, submissionId)`;
  - `…/cooknote-test/recipe/RecipeTestSupport.java`: `insertRecipe` inserts a `SAVED` submission with `method_text`, `title`, `ingredients_text` and `planned_recipe_id` = the recipe id.

  Then fix every IT that saved through the removed endpoint to create recipes this way (`account/AccountDeletionIT`, `admin/AdminDashboardIT`, `admin/AdminRoleBoundaryIT`, `shared/security/CsrfIT`, `shared/security/SensitiveLoggingIT`, `shared/web/ApiDocsIT`, `submission/RetryIT`, `submission/SubmissionOwnershipIT`, and any other that `grep` finds).
- [X] T018 Run `.\mvnw verify` in `backend/`. T002–T007 and every existing IT must pass. Report failures verbatim.

**Checkpoint**: Analyses now save private recipes automatically. The schema is final except
`submission_photo` (T030).

---

## Phase 3: User Story 1 - Add a recipe and move on (Priority: P1) 🎯 MVP

**Goal**: The three-field form with an optional photo. **Add recipe** sends the user back to My
Recipes, where an In review card turns into a private recipe card on its own.

**Independent Test**: Register, add a recipe with all three fields and a photo, land on My Recipes,
and see the In review card become a private recipe card with the photo; open it and check the
structured content (spec US1).

### Tests for User Story 1

- [X] T019 [P] [US1] Rewrite the create, get and list cases in `…/cooknote-test/submission/SubmissionApiIT.java` per contracts/submissions-api.md:
  - JSON create;
  - `VALIDATION_FAILED` for each missing, blank, too long or invalid field, all reported together (data-model.md `EntryTexts.title`, `EntryTexts.ingredients`, `EntryTexts.method`);
  - the `SubmissionResponse` members (`editable`, `lockReason`, `version`, `photo` null, no `draft`);
  - the list items with `title` (and the legacy method preview), newest first, paging limits.
- [X] T020 [P] [US1] Create `…/cooknote-test/photo/SubmissionPhotoIT.java`. Check that:
  - a multipart create with a photo stores a `submission_photo` row and files under `{owner}/{planned_recipe_id}/`;
  - a refused photo (type, size, corrupt) stores nothing;
  - `GET /api/v1/photos/{id}/thumbnail` serves it to the owner only (another user, anonymous and an administrator get 404 `PHOTO_NOT_FOUND`);
  - after analysis, the recipe has the same photo id, and the `submission_photo` row is gone, with no file moved

  (research R4, R5; data-model.md `submission_photo.*`)
- [X] T021 [P] [US1] Update `…/cooknote-test/photo/PhotoSweeperIT.java`: files belonging to a `submission_photo` row are kept, and files in a planned-recipe folder with no row are removed after the grace period (research R5)
- [X] T022 [P] [US1] Rewrite `frontend/src/features/submissions/AddRecipePage.test.tsx`, and create `frontend/src/features/submissions/RecipeEntryForm.test.tsx`:
  - labelled fields and hints;
  - browser-side required messages naming each field;
  - server field errors mapped to fields, and the summary focused;
  - the photo picker error kept beside the texts;
  - the button disabled while sending;
  - on 201, navigation to `/` with the flash notice

  (contracts/ui-screens.md "RecipeEntryForm", "Add Recipe")
- [X] T023 [P] [US1] Create `frontend/src/features/recipes/InReviewGroup.test.tsx`, and extend `frontend/src/features/recipes/MyRecipesPage.test.tsx`:
  - the group is shown with In review / Needs attention in words;
  - it is hidden while a search or filter is active;
  - **Show more** pages;
  - polling stops when nothing is open;
  - an entry leaving the list reloads the recipe list;
  - only the group shows when there are no recipes

  (contracts/ui-screens.md "My Recipes"; research R11)

### Implementation for User Story 1

- [X] T024 [P] [US1] Create `…/cooknote/submission/EntryTexts.java` (record) and `…/cooknote/submission/EntryRules.java`, which return `FieldError`s for title, ingredients and method per data-model.md `EntryTexts.title`, `EntryTexts.ingredients`, `EntryTexts.method` and contracts/submissions-api.md "Entry fields". It replaces `SubmissionService.checkText`. Add a unit test `…/cooknote-test/submission/EntryRulesTest.java`.
- [X] T025 [US1] Update `…/cooknote/submission/dto/SubmitRequest.java` to `(title, ingredients, method)`. Rewrite `…/cooknote/submission/dto/SubmissionResponse.java` and `…/cooknote/submission/dto/SubmissionPage.java` to the shapes in contracts/submissions-api.md, with `editable` and `lockReason` derived from status and retry limit (research R7).
- [X] T026 [US1] In `…/cooknote/submission/SubmissionService.java`:
  - `submit(ownerId, texts, @Nullable ProcessedPhoto)` generates `planned_recipe_id`, inserts the row, attaches the photo in the same transaction (T030), and logs `SUBMITTED`;
  - `list` returns titles and photo thumbnails;
  - `toResponse` fills the new members.

  Update `SubmissionRepository.pageOpen` to select the title (legacy: the method preview) and the photo (data-model.md `submission.title`, `submission_photo.id`).
- [X] T027 [US1] In `…/cooknote/submission/SubmissionController.java`, accept `POST /api/v1/submissions` as JSON and as multipart (`entry` part and optional `photo` part). Check the texts first, then process the photo with `PhotoService.process` outside the transaction, then call `submit`. A missing `entry` part is `REQUIRED`. Update the OpenAPI descriptions (contracts/submissions-api.md "POST /submissions").
- [X] T028 [P] [US1] Add `submission_photo` to `V12__guided_recipe_creation.sql` (data-model.md "New table submission_photo"; data-model.md step 6), and create `…/cooknote/photo/SubmissionPhotoRepository.java` (insert, `findBySubmission`, `deleteBySubmission`, `copyToRecipe`)
- [X] T029 [US1] In `…/cooknote/photo/PhotoRepository.java`:
  - `findForServing` also finds `submission_photo` rows, joined to `submission` for the owner and folder = `planned_recipe_id`, and marked owner-only;
  - `existsFor` is true for either table

  (research R5)
- [X] T030 [US1] In `…/cooknote/photo/PhotoService.java`, add:
  - `attachToNewSubmission(ownerId, submissionId, folderId, photo, now)` (`Propagation.MANDATORY`: files first, then the row; `PhotoFilesWritten` for rollback cleanup);
  - `promoteSubmissionPhoto(submissionId, recipeId)` (`MANDATORY`: copy the row to `recipe_photo`, delete the `submission_photo` row).

  `serve` serves submission photos to the owner only, with private cache (research R5).
- [X] T031 [US1] Call `PhotoService.promoteSubmissionPhoto` inside the completion transaction in `…/cooknote/submission/AnalysisWorker.java` (research R3 step 3)
- [X] T032 [P] [US1] Update `frontend/src/features/submissions/submissionsApi.ts` to the contract shapes:
  - `Submission` with title, ingredients, method, version, photo, `editable`, `lockReason`;
  - `SubmissionSummary` with title and photo;
  - `submit(entry, photo?)`, sending multipart when there is a photo.

  Remove `Draft`, `saveRecipe` and `textPreview`. Update `submissionsApi.test.ts`.
- [X] T033 [US1] Create `frontend/src/features/submissions/RecipeEntryForm.tsx`: the three labelled fields with hints, the existing `PhotoPicker`, field and summary errors, a busy state and a read-only mode (contracts/ui-screens.md "RecipeEntryForm"). Rewrite `frontend/src/features/submissions/AddRecipePage.tsx` to use it, with **Add recipe** and the flash notice to `/`.
- [X] T034 [US1] Add a `maxDelay` parameter to `frontend/src/features/submissions/usePolling.ts` (default unchanged), with a test in `usePolling.test.ts` (research R11)
- [X] T035 [US1] Create `frontend/src/features/recipes/EntryCard.tsx` and `frontend/src/features/recipes/InReviewGroup.tsx`, and add the group to `frontend/src/features/recipes/MyRecipesPage.tsx`:
  - it loads `GET /submissions?size=20` with **Show more**;
  - it is hidden while a search or filter is active;
  - it polls with a 5 s cap while an entry is open, and reloads the recipe list when one leaves;
  - it changes the empty state

  (contracts/ui-screens.md "My Recipes"; research R11)
- [X] T036 [US1] Rewrite `frontend/e2e/helpers.ts`: replace `addRecipeViaUi` and `saveRecipeViaUi` with `createRecipe(page, { title, ingredients, method, photo? })`, which adds the recipe and waits up to 10 s for its private recipe card. Rewrite `frontend/e2e/ai-recipe-journey.spec.ts` for amended journey 1:
  - register, add a recipe with a photo, and land on My Recipes with the notice;
  - the In review card turns into a Private card;
  - open it: name = title, ingredients and numbered steps;
  - Explore does not list it
- [X] T037 [US1] Move every other e2e spec that created recipes to `createRecipe` (`publishing-explore`, `saved-recipes`, `recipe-management`, `public-profiles`, `account-deletion-journey`, `accessibility`, `keyboard`, `recipe-photos`). In `frontend/e2e/recipe-photos.spec.ts`, add a photo on the create form and check it on the saved recipe.
- [X] T038 [US1] Run `.\mvnw verify` and `npm test`; then, with the app running, `npm run test:e2e` for the US1 specs. Report results verbatim.

**Checkpoint**: Journey 1 works end to end. Entries can be created and become private recipes.

---

## Phase 4: User Story 2 - Edit, retry or delete an unfinished entry (Priority: P1)

**Goal**: `/in-review/:id` shows the same form prefilled.
- It is editable while the entry is waiting, or failed with retries left.
- It is read-only while analysing, and at the retry limit.
- Retry and Delete are available; the old addresses redirect.

**Independent Test**: With failure simulation on, add a recipe that fails. Open the Needs attention
card: the form is filled in. Fix it and save: it becomes a private recipe. Delete another failed
entry (spec US2).

### Tests for User Story 2

- [X] T039 [P] [US2] Create `…/cooknote-test/submission/SubmissionEditIT.java` for `PUT /api/v1/submissions/{id}`:
  - a pending edit keeps `PENDING_ANALYSIS`, bumps `version`, and does not touch `retry_count`, and analysis then uses the new text;
  - a failed edit becomes `PENDING_ANALYSIS` with `retry_count + 1` and trigger `OWNER_RETRY`, and ignores the cooldown;
  - at the limit: 409 `RETRY_LIMIT_REACHED`;
  - while `PROCESSING`: 409 `SUBMISSION_LOCKED`;
  - when saved: 409 `SUBMISSION_ALREADY_SAVED` with `recipeId`;
  - a stale version: 409 `SUBMISSION_VERSION_CONFLICT`;
  - another user's entry: 404;
  - photo replace and remove, `photo` together with `removePhoto` → 400, and a refused photo changes nothing

  (contracts/submissions-api.md "PUT"; research R2, R7; data-model.md `submission.version`)
- [X] T040 [P] [US2] Create `…/cooknote-test/submission/EditClaimRaceIT.java`: two threads, an edit and a claim on the same pending entry. Either the edit wins and analysis uses the new text, or the claim wins and the edit gets `SUBMISSION_LOCKED`. Never mixed text, repeated 20 times (research R2; SC-003).
- [X] T041 [P] [US2] Create `…/cooknote-test/submission/SubmissionDeleteIT.java`:
  - pending and failed entries → 204, with attempts and `submission_photo` gone and the files removed after commit;
  - `PROCESSING` → 409 `SUBMISSION_LOCKED`;
  - `SAVED` → 409 `SUBMISSION_ALREADY_SAVED`;
  - another user's entry → 404;
  - an admin retry after the delete → 404

  (research R8)
- [X] T042 [P] [US2] Update `…/cooknote-test/submission/RetryIT.java` for the new response shape and for `editable` / `lockReason` at the limit (research R7)
- [X] T043 [P] [US2] Create `frontend/src/features/submissions/InReviewPage.test.tsx` and `DeleteEntryDialog.test.tsx`:
  - each state in the contracts/ui-screens.md "Recipe in review" table;
  - switching to read-only when polling sees `PROCESSING`;
  - each 409 behaviour;
  - the redirect to `/recipes/{recipeId}` when `SAVED`;
  - delete confirm and cancel;
  - not found
- [X] T044 [P] [US2] Add router tests in `frontend/src/App.test.tsx` (or the existing route test file) for the redirects: `/submissions` → `/`, and `/submissions/:id` and `/submissions/:id/review` → `/in-review/:id`

### Implementation for User Story 2

- [X] T045 [US2] In `…/cooknote/submission/SubmissionRepository.java`, add:
  - `updateEntry(id, owner, texts, version, maxRetries, now)` (the conditional update from research R2, including the `FAILED → PENDING_ANALYSIS` retry bookkeeping from R7);
  - `deleteOpen(id, owner)` (research R8)
- [X] T046 [US2] Add `SubmissionLockedException` (`SUBMISSION_LOCKED`) and `SubmissionVersionConflictException` (`SUBMISSION_VERSION_CONFLICT`) to `…/cooknote/submission/SubmissionErrors.java`, and update the `RETRY_LIMIT_REACHED` detail (contracts/submissions-api.md "Error codes")
- [X] T047 [US2] In `…/cooknote/photo/PhotoService.java`, add `replaceOnSubmission` and `removeFromSubmission` (`MANDATORY`: the old files are released after commit), and the release of a deleted entry's photo files after commit (research R5, R8)
- [X] T048 [US2] In `…/cooknote/submission/SubmissionService.java`, add:
  - `update(ownerId, id, texts, version, removePhoto, @Nullable ProcessedPhoto)`: one transaction; zero rows → re-read and throw the right error; log `ENTRY_EDITED`;
  - `delete(ownerId, id)`: log `ENTRY_DELETED`

  Create `…/cooknote/submission/dto/UpdateEntryRequest.java`.
- [X] T049 [US2] In `…/cooknote/submission/SubmissionController.java`, add `PUT /{id}` (multipart `entry` + optional `photo`; check texts, then process the photo outside the transaction) and `DELETE /{id}` (204), with OpenAPI docs (contracts/submissions-api.md)
- [X] T050 [P] [US2] Add `updateEntry` and `deleteEntry` to `frontend/src/features/submissions/submissionsApi.ts`, with tests
- [X] T051 [US2] Create `frontend/src/features/submissions/DeleteEntryDialog.tsx` and `frontend/src/features/submissions/InReviewPage.tsx`:
  - `RecipeEntryForm` prefilled;
  - the status line and actions per state;
  - `RetryCountdown`;
  - polling while open;
  - conflict handling;
  - the redirect when saved

  (contracts/ui-screens.md "Recipe in review")
- [X] T052 [US2] In `frontend/src/App.tsx`, add `/in-review/:id` and the `/submissions*` redirects. Delete `SubmissionsPage`, `SubmissionPage`, `ReviewPage`, `NotesEditor` and `SubmissionNotFound` (if unused), with their tests, from `frontend/src/features/submissions/`, and drop their CSS from `submissions.css`.
- [X] T053 [US2] Rewrite `frontend/e2e/ai-failure-retry.spec.ts` (journey 7):
  - add a recipe whose method has `#fake:provider-error`;
  - its card shows Needs attention;
  - open it: the form is prefilled; retry after the countdown, or fix the text and **Save changes**;
  - it becomes a private recipe;
  - delete a second failed entry
- [X] T054 [US2] Run `.\mvnw verify`, `npm test`, and the US2 e2e spec. Report results verbatim.

**Checkpoint**: Unfinished entries are fully manageable. The old screens are gone.

---

## Phase 5: User Story 3 - Make a recipe public or private from My Recipes (Priority: P2)

**Goal**: A Private/Public switch on each recipe card, with the FR-PUB-05 confirmation.

**Independent Test**: From My Recipes, publish a recipe and see it in Explore. Make it private
again, confirm the warning, and check that it leaves Explore and other users' Saved lists (spec
US3).

### Tests for User Story 3

- [X] T055 [P] [US3] Create `frontend/src/features/recipes/VisibilitySwitch.test.tsx`:
  - the label is in words, with `aria-pressed` and an accessible name with the recipe name;
  - Public is applied at once;
  - Private opens `MakePrivateDialog`, and cancelling changes nothing;
  - on failure, the real value and an inline error are shown;
  - clicking the switch does not follow the card link

  (contracts/ui-screens.md "My Recipes")
- [X] T056 [P] [US3] Extend `frontend/e2e/publishing-explore.spec.ts`: publish and unpublish from the My Recipes card, with the confirmation (SC-005)

### Implementation for User Story 3

- [X] T057 [US3] Create `frontend/src/features/recipes/VisibilitySwitch.tsx`, using the existing visibility API function from `recipesApi.ts` and `MakePrivateDialog.tsx`. Place it on `frontend/src/features/recipes/RecipeCard.tsx` outside the card link, and add the styles to `recipes.css`.
- [X] T058 [US3] Run `npm test` and the US3 e2e spec. Report results verbatim.

**Checkpoint**: Owners publish straight from My Recipes.

---

## Phase 6: User Story 4 - Administrators keep monitoring analysis (Priority: P2)

**Goal**: The admin lists, filter and details work with the three texts and four statuses. A
successful admin retry creates the owner's private recipe.

**Independent Test**: Exhaust an owner's retries; retry as administrator; the owner gets a private
recipe and the entry leaves the admin lists (spec US4).

### Tests for User Story 4

- [X] T059 [P] [US4] Update `…/cooknote-test/admin/AdminSubmissionApiIT.java` and `…/cooknote-test/admin/AdminSubmissionListIT.java`:
  - details with `title`, `ingredients` and `method` (null title and ingredients for legacy rows), never a photo member;
  - list items with `title`;
  - `status=ANALYSIS_READY` → 400

  (contracts/admin-api.md)
- [X] T060 [P] [US4] Update `…/cooknote-test/admin/AdminRetryIT.java` and `…/cooknote-test/admin/AdminDashboardIT.java`:
  - a successful admin retry creates a `PRIVATE` recipe for the owner, with no `published_at`;
  - the entry is 404 for the administrator afterwards;
  - the pending and failed counts change accordingly

  (FR-019, SC-004)
- [X] T061 [P] [US4] Update `frontend/src/features/admin/AdminSubmissionPage.test.tsx` and `AdminSubmissionsPage.test.tsx`: three labelled text blocks; the status filter has no "Ready"

### Implementation for User Story 4

- [X] T062 [US4] In `…/cooknote/admin/AdminQueryRepository.java`, drop `ANALYSIS_READY` from every status list. Select `title`, `ingredients_text` and `method_text` (the list uses the title, or the method preview for legacy rows). Update `…/cooknote/admin/AdminSubmissionService.java`, `…/cooknote/admin/AdminSubmissionController.java` (allowed statuses and docs), `…/cooknote/admin/dto/AdminSubmissionDetail.java` and `AdminSubmissionPage.java` (research R13).
- [X] T063 [US4] In `frontend/src/features/admin/adminApi.ts`, `AdminSubmissionPage.tsx` and `AdminSubmissionsPage.tsx`, show the three texts and remove the ready filter option
- [X] T064 [US4] Update `frontend/e2e/admin-retry.spec.ts` (journey 8) to create the failing entry with `createRecipe`-style input and `#fake:` in the method, and to check that the owner finally sees a private recipe in My Recipes
- [X] T065 [US4] Run `.\mvnw verify`, `npm test`, and the admin e2e spec. Report results verbatim.

**Checkpoint**: All four stories are done.

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T066 [P] Extend `…/cooknote-test/shared/security/SensitiveLoggingIT.java`: creating, editing, deleting, analysing and auto-saving an entry never logs title, ingredients or method text (FR-021, research R15)
- [X] T067 [P] Update `frontend/e2e/accessibility.spec.ts` and `frontend/e2e/keyboard.spec.ts` for `/recipes/new`, `/in-review/:id` (editable and read-only) and the My Recipes switch and In review group (FR-022)
- [X] T068 [P] Update `CLAUDE.md` "Current state":
  - feature 003's flow, endpoints and routes as changed by 010;
  - a new feature 010 entry: V12, `submission_photo`, `planned_recipe_id`, `/in-review/:id`, removed screens, constitution 2.0.0
- [X] T069 [P] Add a "Superseded in part by feature 010" note at the top of `specs/003-ai-recipe-creation/contracts/submissions-api.md`, `specs/003-ai-recipe-creation/contracts/analyzer-contract.md`, `specs/003-ai-recipe-creation/contracts/ui-screens.md`, `specs/008-recipe-photos/contracts/photos-api.md` and `specs/009-admin-area/contracts/admin-api.md`, linking the 010 contracts
- [ ] T070 Run the full quickstart.md: `.\mvnw verify`; `npm run lint`, `npm run format:check`, `npm test`, `npm run build`; then `npm run test:e2e` with the app running (all nine journeys, SC-006), and the manual walk-through. Report every result verbatim.

---

## Dependencies & Execution Order

### Phase dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Phase 1. **Blocks every story.**
- **US1 (Phase 3)**: after Phase 2.
- **US2 (Phase 4)**: after Phase 2. It reuses `RecipeEntryForm` (T033) and the new
  `submissionsApi` shapes (T032) from US1, so start it after T033.
- **US3 (Phase 5)**: after Phase 2. It is frontend only and independent of US1 and US2, except for
  sharing `MyRecipesPage`/`RecipeCard` edits with T035: do T057 after T035, or merge carefully.
- **US4 (Phase 6)**: after Phase 2. T064 needs the e2e helper from T036.
- **Polish (Phase 7)**: after all stories.

### Within each story

- Tests first; they must fail.
- Migration and repository → service → controller → frontend API → page → route → e2e.
- Finish with the story's run task.

### Parallel Opportunities

- Phase 2 tests T002–T008 in parallel; T010, T011 and T014 in parallel after T009.
- US1: T019–T023 in parallel; T024 and T028 in parallel; T032 in parallel with the backend tasks.
- US2: T039–T044 in parallel; T050 in parallel with T045–T049.
- US3 and US4 can run in parallel with US2 once Phase 2 and T035 are done.
- Polish: T066–T069 in parallel.

## Parallel Example: User Story 1

```text
Tests together:   T019 SubmissionApiIT, T020 SubmissionPhotoIT, T021 PhotoSweeperIT,
                  T022 AddRecipePage/RecipeEntryForm tests, T023 InReviewGroup tests
Then together:    T024 EntryRules, T028 submission_photo + repository, T032 submissionsApi.ts
Then in order:    T025 → T026 → T027 → T029 → T030 → T031 → T033 → T034 → T035 → T036 → T037
```

## Parallel Example: User Stories 3 and 4

```text
Developer A: T055–T058 (VisibilitySwitch)
Developer B: T059–T065 (admin)
```

## Implementation Strategy

### MVP first

Phase 1 → Phase 2 → US1. That gives the new Add Recipe form and automatic private saving with
photos: amended journey 1. Validate with T038.

### Incremental delivery

1. US2: edit, retry and delete unfinished entries; the old screens are removed. Journey 7 passes
   again.
2. US3: publish from My Recipes.
3. US4: admin area on the new model. Journey 8 passes again.
4. Polish: logging, accessibility, documentation, the full nine-journey run.

Note: between Phase 2 and the end of US2, journeys 7 and 8 and the removed screens are mid-change.
Do not open the pull request before T070 passes.

## Notes

- Every task traces to the spec's FRs and research decisions. Nothing on the MVP exclusions list is
  built: no manual structured creation (the AI still structures), no notifications, no automatic
  publishing.
- Never log or audit title, ingredients, method or analysis output.
- `V12__guided_recipe_creation.sql` is one file, edited in T009 and T028 before the feature's first
  commit. Once committed and applied, it must not change.
- Commit only when the owner asks (CLAUDE.md).
