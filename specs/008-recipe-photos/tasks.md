---

description: "Task list for feature 008 — Recipe Photos"
---

# Tasks: Recipe Photos

**Input**: Design documents from `specs/008-recipe-photos/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/photos-api.md](contracts/photos-api.md),
[contracts/ui-screens.md](contracts/ui-screens.md), [quickstart.md](quickstart.md),
[ADR-0015](../../docs/adr/0015-photo-processing-webp-imageio.md)

**Tests**: Mandatory (Constitution III).
- Each story starts with its tests, and they must fail before that story's implementation tasks
  are done. The exception is US4, which extends tests of the access rule built test-first in
  Phase 2 (T012 → T024, T025).
- Backend integration tests use Testcontainers (`test` profile), `MutableTestClock` and the shared
  test photo folder (T003). Never use `@DirtiesContext`. Tests that inspect the photo folder look
  only at their own owner's sub-folder.

**Organization**: Tasks are grouped by user story (spec.md):
- **US1**: add a photo while reviewing a draft (P1)
- **US2**: add, replace or remove the photo of a saved recipe (P1)
- **US3**: see photos when browsing and reading recipes (P1)
- **US4**: photos stay as private as their recipe (P1)
- **US5**: photos are removed with their recipe or account (P2)

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (a different file, and no dependency on an unfinished task).
- **[Story]**: The user story the task belongs to.
- Paths are from the repository root. Two abbreviations are used:
  - `…/cooknote/` means `backend/src/main/java/com/nikhilamin/cooknote/`;
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: A green baseline, the new library (ADR-0015) and the new setting.

- [X] T001 On branch `008-recipe-photos`, run:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`.

  Record any pre-existing failure verbatim before changing code. The known flake
  `SubmissionApiIT.previewIsCutAt120CodePointsWithAnEllipsis` is noted, not fixed.
- [X] T002 Edit `backend/pom.xml`:
  - add `com.github.usefulness:webp-imageio` with a `webp-imageio.version` property of `0.11.0`
    (research R2, ADR-0015);
  - add `--enable-native-access=ALL-UNNAMED` to the surefire and failsafe `argLine` and to the
    `spring-boot-maven-plugin` `jvmArguments` (keep any existing arguments).

  Then run `.\mvnw -q dependency:tree -Dincludes=com.github.usefulness,org.jetbrains.kotlin` and
  confirm only the library and `kotlin-stdlib` are added.
- [X] T003 [P] Add the setting `COOKNOTE_PHOTO_STORAGE_DIR` (contracts/photos-api.md
  "Configuration added", research R6, R13):
  - `.env.example`: a "Recipe photos (feature 008)" block with a comment and `../data/photos`;
  - `backend/src/main/resources/application.yaml`: `cooknote.photos.storage-dir:
    ${COOKNOTE_PHOTO_STORAGE_DIR:../data/photos}`, `spring.servlet.multipart.max-file-size: 5MB`,
    `max-request-size: 6MB`, `server.tomcat.max-swallow-size: 8MB`, with comments citing research
    R13;
  - `backend/src/test/resources/application-test.yaml`:
    `cooknote.photos.storage-dir: ${java.io.tmpdir}/cooknote-test-photos-${random.uuid}`;
  - `specs/001-project-foundation/contracts/configuration.md`: a table row for the setting;
  - `.gitignore`: `/data/` under "Local configuration".

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Every story needs these:
- the `recipe_photo` table;
- the image pipeline (headers, validation, processing);
- storage, events, the service core and the image endpoint;
- the `photo` member on the owner's recipe response;
- test helpers and the frontend multipart client.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation

- [X] T004 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java`: the schema is at
  version 10; table `recipe_photo` has data-model.md `recipe_photo.recipe_id` (primary key, foreign
  key to `recipe` with `ON DELETE CASCADE`), `recipe_photo.id` (unique), `recipe_photo.width` and
  `recipe_photo.height` (with their check constraints: 0 and 1601 refused) and
  `recipe_photo.created_at`; a second row for the same recipe is refused.
- [X] T005 [P] Create `…/cooknote-test/photo/TestImages.java`, a helper (research R18) that
  generates:
  - JPEG, PNG (with and without alpha) and WebP images of given sizes, plain or with noise;
  - a "camera" JPEG of about 5 MB at 4000 × 3000;
  - a JPEG with an EXIF `APP1` holding a given orientation, GPS coordinates and camera make;
    a PNG with an `eXIf` chunk and a WebP with an `EXIF` chunk holding an orientation;
  - a truncated JPEG, a PNG header claiming 20,000 × 20,000, a WebP `VP8X` header claiming
    16,000 × 16,000, and a renamed PDF (`%PDF-1.7` bytes).

  Also add two small committed files, `backend/src/test/resources/photo/animated.png` (APNG with an
  `acTL` chunk) and `backend/src/test/resources/photo/animated.webp` (`VP8X` animation flag and
  `ANIM` chunk), each under 10 KB.
- [X] T006 [P] Create `…/cooknote-test/photo/ImageHeadersTest.java` (research R3, R4):
  - signature detection for JPEG, PNG and WebP; unknown bytes and empty input give "unknown";
  - width and height for JPEG (baseline and progressive SOF), PNG and WebP (`VP8 `, `VP8L`, `VP8X`);
  - animation for both committed fixtures, and none for still images;
  - EXIF orientation 1–8 from JPEG, PNG and WebP; a missing, unreadable or out-of-range value gives 1;
  - truncated or garbage headers give a parse failure, never an exception escaping the parser.
- [X] T007 [P] Create `…/cooknote-test/photo/PhotoValidatorTest.java`, one test per rule in
  research R3 in its order:
  - 5,242,880 bytes accepted and one more refused (`PHOTO_TOO_LARGE`);
  - declared types other than the three refused (`PHOTO_UNSUPPORTED_TYPE`);
  - a real PNG declared as JPEG, a renamed PDF and both animated fixtures refused
    (`PHOTO_UNSUPPORTED_TYPE`);
  - 12,000 px a side and 40 MP accepted; 12,001 px or 40,000,001 pixels refused
    (`PHOTO_DIMENSIONS_TOO_LARGE`), checked from headers without decoding;
  - an unparseable header refused (`PHOTO_INVALID_IMAGE`).
- [X] T008 [P] Create `…/cooknote-test/photo/PhotoProcessorTest.java` (research R3–R5):
  - a truncated JPEG and an undecodable file give `PHOTO_INVALID_IMAGE`;
  - output is two WebP images: display at most 1600 px and thumbnail at most 400 px on the longest
    side, aspect ratio kept, small images not enlarged (data-model.md `recipe_photo.width`,
    `recipe_photo.height`);
  - each orientation 1–8 produces an upright image (check a coloured corner pixel);
  - PNG alpha is kept;
  - output bytes contain no `EXIF`, `XMP ` or `ICCP` chunk, even when the input had GPS and camera
    data (SC-007);
  - the thumbnail's byte size is at most one tenth of the display version's for the noisy camera
    JPEG (SC-003);
  - at most 2 jobs run at once (research R14): start 3 blocking jobs and observe the third waits.
- [X] T009 [P] Create `…/cooknote-test/photo/LocalPhotoStorageTest.java` (JUnit `@TempDir`,
  research R6):
  - writes land at `{owner}/{recipe}/{photo}-display.webp` and `-thumbnail.webp` through a `.tmp`
    file and an atomic move;
  - reads return the bytes;
  - deleting a photo, a recipe folder or an owner folder removes only names that match the layout:
    a stray `notes.txt` stays;
  - startup check: a missing folder is created; an unwritable path fails with a message naming
    `COOKNOTE_PHOTO_STORAGE_DIR` and the absolute path.
- [X] T010 [P] Create `…/cooknote-test/photo/RecipePhotoTest.java`: data-model.md
  `RecipePhoto.thumbnailUrl` and `RecipePhoto.displayUrl` are built from the photo ID as in
  contracts/photos-api.md; `RecipePhoto.width` and `RecipePhoto.height` are copied through.
- [X] T011 Create `…/cooknote-test/photo/PhotoTestSupport.java` (reusing `RecipeTestSupport` and
  `ApiClient`):
  - insert a photo for a recipe directly (row and files) for tests that do not exercise upload;
  - fetch a photo variant with or without a session, returning status, headers and bytes;
  - list files under one owner's folder;
  - send multipart requests with the CSRF header.
- [X] T012 [P] Create `…/cooknote-test/photo/PhotoServeIT.java`, the core access rule of
  contracts/photos-api.md `GET /photos/…` (written before T024 and T025; it must fail until they
  exist). Use photos inserted by `PhotoTestSupport` and check both variants:
  - the owner gets 200 `image/webp` for a private recipe's photo;
  - anonymous visitors and another user get 200 for a public recipe's photo, and 404
    `PHOTO_NOT_FOUND` for a private one;
  - an unknown photo ID, a malformed ID and an unknown variant get the same 404.

  The full matrix, the cache headers and metadata checks follow in US4 (T051).

### Implementation for the foundation

- [X] T013 Create `backend/src/main/resources/db/migration/V10__recipe_photo.sql` per data-model.md
  "Migration V10": `recipe_photo.recipe_id`, `recipe_photo.id`, `recipe_photo.width`,
  `recipe_photo.height` and `recipe_photo.created_at` with their keys and checks. Header comment in
  the style of V9 (feature, data-model reference, research R7).
- [X] T014 [P] Create `…/cooknote/photo/PhotoErrors.java` with the five exceptions of
  contracts/photos-api.md "Error codes added by this feature" (status, code and detail exactly as
  listed), extending `ApiProblemException` in the style of `RecipeErrors`.
- [X] T015 [P] Create `…/cooknote/photo/ImageHeaders.java` (pure, no decoder; research R3, R4):
  format sniffing, dimensions, animation detection and EXIF orientation as tested by T006. Every
  read is bounds-checked; malformed input returns a parse failure.
- [X] T016 Create `…/cooknote/photo/PhotoValidator.java` applying research R3 steps 1–5 with
  `ImageHeaders`, returning the format, dimensions and orientation or throwing a `PhotoErrors`
  exception (T007).
- [X] T017 Create `…/cooknote/photo/ProcessedPhoto.java` (record: display bytes, thumbnail bytes,
  display width and height; `toString` without bytes) and `…/cooknote/photo/PhotoProcessor.java`
  (research R3 step 6, R4, R5, R14):
  - decode with an `ImageReader` that has a warning listener (warning or exception →
    `PHOTO_INVALID_IMAGE`), with source subsampling for large JPEG and PNG;
  - apply the orientation; downscale step by step; encode WebP through ImageIO (lossy, quality 0.80
    display, 0.75 thumbnail), keeping alpha only when present;
  - a fair `Semaphore(2)` around decode and encode.
- [X] T018 [P] Create `…/cooknote/photo/PhotoStorage.java` (interface: write a photo's two files,
  read a variant, delete a photo, delete a recipe folder, delete an owner folder, walk files for the
  sweep) and `…/cooknote/photo/LocalPhotoStorage.java` plus
  `…/cooknote/photo/PhotoStorageProperties.java` (`cooknote.photos.storage-dir`) per research R6 and
  T009. Only UUID path segments are ever accepted. Register the startup check, and add the absolute
  folder path to `…/cooknote/shared/config/StartupDiagnostics.java` (extend
  `StartupDiagnosticsTest`).
- [X] T019 [P] Create `…/cooknote/recipe/dto/RecipePhoto.java` (record with data-model.md
  `RecipePhoto.thumbnailUrl`, `RecipePhoto.displayUrl`, `RecipePhoto.width`, `RecipePhoto.height`;
  `static of(UUID photoId, int width, int height)`).
- [X] T020 Add the nullable `photo` member (`RecipePhoto`) to
  `…/cooknote/recipe/dto/RecipeResponse.java`. Add `Optional<RecipePhoto> photoOf(UUID recipeId)` to
  `…/cooknote/recipe/RecipeQueryRepository.java` (reads data-model.md `recipe_photo.id`,
  `recipe_photo.width`, `recipe_photo.height` by `recipe_photo.recipe_id`), and use it wherever
  `RecipeService` builds a `RecipeResponse` (`get`, `update`). Extend `RecipeApiIT`: `photo` is
  `null` for a recipe without one, and set after `PhotoTestSupport` inserts one.
- [X] T021 [P] Create `…/cooknote/photo/PhotoRepository.java` (`JdbcClient`, package-private):
  - insert, find by recipe, delete by recipe, using data-model.md `recipe_photo.recipe_id`,
    `recipe_photo.id`, `recipe_photo.width`, `recipe_photo.height`, `recipe_photo.created_at`;
  - `findForServing(UUID photoId)`: photo ID, recipe ID, owner ID and visibility in one join;
  - `existsFor(UUID photoId, UUID recipeId, UUID ownerId)` for the sweep.
- [X] T022 [P] Create `…/cooknote/photo/PhotoEventLog.java` with the events of research R16, in
  the style of `RecipeEventLog`: IDs, codes, byte sizes and counts only.
- [X] T023 Create the internal events `…/cooknote/photo/PhotoFilesWritten.java` and
  `…/cooknote/photo/PhotoFilesReleased.java` (owner, recipe and photo IDs), and
  `…/cooknote/photo/PhotoFileCleanup.java`:
  - `@TransactionalEventListener(phase = AFTER_ROLLBACK)` for `PhotoFilesWritten`;
  - `AFTER_COMMIT` for `PhotoFilesReleased`.

  Both delete the photo's two files through `PhotoStorage`. Failures are logged as
  `PHOTO_FILES_DELETE_FAILED` and never rethrown (data-model.md "Events", research R11).
- [X] T024 Create `…/cooknote/photo/PhotoService.java`. It takes new photo IDs from a
  `Supplier<UUID>` bean named `photoIdGenerator`, defined in the `photo` package as
  `UUID::randomUUID` (test seam for T037). It has:
  - `ProcessedPhoto process(MultipartFile)`: validator then processor, logging `PHOTO_REJECTED`;
  - `RecipePhoto attachToNewRecipe(UUID ownerId, UUID recipeId, ProcessedPhoto, Instant now)` with
    `Propagation.MANDATORY`: write the files, publish `PhotoFilesWritten`, insert the row with a new
    ID from `photoIdGenerator` as data-model.md `recipe_photo.id`, log `PHOTO_ADDED`;
  - `ServedPhoto serve(UUID photoId, String variant, @Nullable UUID callerId)`: bytes and
    cache-control per contracts/photos-api.md `GET /photos/…`, or `PhotoNotFoundException` for every
    refusal (research R10).
- [X] T025 Create `…/cooknote/photo/PhotoController.java` (`GET
  /api/v1/photos/{photoId}/{variant}`, thin, OpenAPI annotations): a malformed ID is 404 like an
  unknown one. Set `Content-Type: image/webp`, `Content-Length` and `Cache-Control` from
  `ServedPhoto`; no `ETag` or `Last-Modified`. In `…/cooknote/shared/security/SecurityConfig.java`
  permit `GET /api/v1/photos/**` with a comment citing research R10 (extend `SecurityFilterChainIT`).
- [X] T026 [P] In `…/cooknote/shared/web/ApiExceptionHandler.java` map
  `MaxUploadSizeExceededException` to 413 `PHOTO_TOO_LARGE` (research R13). Extend `ApiErrorsTest`.
- [X] T027 [P] Add multipart sending to `frontend/src/api/client.ts`: same CSRF header,
  `CSRF_TOKEN_INVALID` refresh and outcome handling as `sendStateChanging`, with a `FormData` body
  and no `Content-Type` header (research R17). Extend `frontend/src/api/client.test.ts`: the CSRF
  header is sent, no `Content-Type` is set, and errors are mapped.
- [X] T028 [P] Create `frontend/src/components/photo/photoMessages.ts` (accepted types, 5 MiB limit,
  hint text, and the message for each code of contracts/photos-api.md plus network failure) and
  `frontend/src/components/photo/RecipePhotoImage.tsx` (contracts/ui-screens.md
  `RecipePhotoImage`), with `RecipePhotoImage.test.tsx` (alt text "Photo of {name}", width and height
  attributes, `displayUrl` used). Add `photo: RecipePhoto | null` to the recipe type in
  `frontend/src/features/recipes/recipesApi.ts`, using a `RecipePhoto` type created in
  `frontend/src/components/photo/types.ts`.

**Checkpoint**: `.\mvnw verify` and `npm test` pass.

---

## Phase 3: User Story 1 - Add a photo while reviewing a draft (Priority: P1) 🎯 MVP

**Goal**: The creator chooses a photo during review; it is saved with the recipe, all or nothing
(spec FR-002, research R8).

**Independent Test**: Create a recipe through analysis, choose a valid JPEG during review and save.
The recipe's response has a `photo`, and both variants can be fetched. A rejected photo saves
nothing, and the submission stays ready for review.

### Tests for User Story 1 ⚠️ (write first; they must fail)

- [X] T029 [P] [US1] Create `…/cooknote-test/photo/DraftPhotoSaveIT.java`:
  - multipart save with each format → 201, recipe has `photo`, both variants fetchable by the owner,
    one row and two files;
  - multipart without `photo` and the JSON body → saved without a photo, as today;
  - each rejection (oversize, renamed PDF, mismatched type, animated, truncated, dimensions) →
    matching code, no recipe, submission still `ANALYSIS_READY`, no row, and after
    `PhotoSweeper` with the clock 2 h ahead (US5; skip that assertion until T061) no file;
  - a draft-field error together with a valid photo → `VALIDATION_FAILED`, nothing saved, no row
    and no file written: field checks run before the recipe is created, so the photo files are
    never written (research R8);
  - a second save of the same submission → the existing `SUBMISSION_ALREADY_SAVED` error, with
    no second photo.
- [X] T030 [P] [US1] Create `frontend/src/components/photo/PhotoPicker.test.tsx`
  (contracts/ui-screens.md `PhotoPicker`):
  - label and hint;
  - wrong type and size over 5 MiB refused in the browser with the matching message, nothing
    attached;
  - a valid file shows a preview, the size, **Choose a different photo** and **Remove photo**;
  - the object URL is revoked on change and unmount;
  - a server error passed in is shown with `role="alert"`;
  - disabled state.
- [X] T031 [P] [US1] Extend `frontend/src/features/submissions/ReviewPage.test.tsx` and
  `submissionsApi.test.ts` (create if missing):
  - Save without a photo sends JSON as today;
  - with a photo it sends multipart with a `recipe` JSON part and a `photo` part;
  - "Saving recipe and photo…" is announced and controls are disabled while saving;
  - a photo error keeps every edit and the chosen file, shows the message at the picker and in the
    error summary;
  - a network failure during a save with a photo keeps every edit and the chosen file, shows the
    connection message, and Save can be pressed again (spec FR-020);
  - success navigates as today.

### Implementation for User Story 1

- [X] T032 [US1] In `…/cooknote/submission/SubmissionController.java` add a `multipart/form-data`
  variant of `POST /{id}/recipe` with `@RequestPart("recipe") SaveRecipeRequest` and optional
  `@RequestPart("photo") MultipartFile` (contracts/photos-api.md, research R8). Process the photo
  through `PhotoService.process` before calling the service. The JSON variant stays unchanged. A
  missing `recipe` part → `VALIDATION_FAILED` with field `recipe` `REQUIRED`. OpenAPI documents both
  bodies.
- [X] T033 [US1] In `…/cooknote/submission/SubmissionService.java` add an overload of `save` taking
  `@Nullable ProcessedPhoto`. After `recipeService.createFromReview`, call
  `PhotoService.attachToNewRecipe` in the same transaction. The order of checks and the error for
  an already-saved submission stay as today.
- [X] T034 [P] [US1] Create `frontend/src/components/photo/PhotoPicker.tsx` and
  `frontend/src/components/photo/photo.css` per contracts/ui-screens.md `PhotoPicker` (T030). Use
  Warm Cookbook tokens, 44 px targets and visible focus.
- [X] T035 [US1] In `frontend/src/features/submissions/submissionsApi.ts` give `saveRecipe` an
  optional `File` and send multipart when present (T027). In
  `frontend/src/features/submissions/ReviewPage.tsx` place `PhotoPicker` below the editor and wire
  save, the saving state, photo errors and the error summary per contracts/ui-screens.md "Draft
  review" (T031).

**Checkpoint**: US1 tests pass; a draft can be saved with a photo.

---

## Phase 4: User Story 2 - Add, replace or remove the photo of a saved recipe (Priority: P1)

**Goal**: The owner manages the photo from recipe details; changes apply at once, serialize under the
recipe row lock and never change the recipe version (spec FR-003 to FR-005, research R9).

**Independent Test**: Add a photo to a recipe without one, replace it, then remove it. Each step is
visible on the details page, the old photo's address stops working, and an edit open in another tab
still saves.

### Tests for User Story 2 ⚠️ (write first; they must fail)

- [X] T036 [P] [US2] Create `…/cooknote-test/photo/RecipePhotoApiIT.java` (contracts/photos-api.md
  `PUT` and `DELETE /recipes/{id}/photo`):
  - add → 200 with `photo` and `updatedAt`, `version` unchanged, `updated_at` set;
  - replace → new photo ID, old variants 404, and the old files gone after commit;
  - remove → 204, `photo` null, files gone;
  - remove when none → 204 with `updated_at` unchanged;
  - missing part → `VALIDATION_FAILED` `photo` `REQUIRED`;
  - each rejection code, with the existing photo unchanged;
  - another user's, unknown and malformed recipe IDs → `RECIPE_NOT_FOUND`;
  - no session → 401; no CSRF token → 403;
  - a text edit with the version loaded before a photo change still succeeds (FR-004).
- [X] T037 [P] [US2] Create `…/cooknote-test/photo/PhotoSaveConcurrencyIT.java`:
  - two simultaneous replaces → exactly one row, and the loser's files deleted;
  - a replace racing recipe deletion → no row, no files once both finish, and the replace answers
    404 or 200 with its files removed by the deletion (FR-005, research R9);
  - a replace whose transaction fails after the files were written → files removed by the rollback
    listener. Force the failure by inserting, from the test, a `recipe_photo` row for another recipe
    with the same photo ID the service will use: generate the IDs through a test-replaceable
    `photoIdGenerator` bean (T024), so the unique constraint on data-model.md
    `recipe_photo.id` makes the insert fail.
- [X] T038 [P] [US2] Create `frontend/src/features/recipes/recipePhotoApi.test.ts`,
  `frontend/src/features/recipes/PhotoSection.test.tsx` and
  `frontend/src/features/recipes/RemovePhotoDialog.test.tsx` (contracts/ui-screens.md "Recipe
  details, owner view"):
  - all six section states;
  - choosing a file uploads at once;
  - **Try again** resends the same file;
  - the dialog wording, Escape, focus kept in the dialog and returned to the Remove photo button;
  - live-region announcements;
  - `onChange` called with the new photo and `updatedAt`.

  Extend `RecipeDetailsPage.test.tsx`: the section is shown to the owner, and the edit page has no
  photo controls.

### Implementation for User Story 2

- [X] T039 [US2] In `…/cooknote/recipe/RecipeService.java` add
  `lockOwnedForPhotoChange(UUID ownerId, UUID id)` (`Propagation.MANDATORY`, uses
  `findByIdAndOwnerIdForUpdate`, throws `RecipeNotFoundException`) and
  `touchUpdatedAt(UUID id, Instant now)`, backed by a `RecipeQueryRepository` SQL update of
  `updated_at` only, never `version` (research R9, FR-004). Extend `RecipeVisibilityIT` or add a
  small IT checking `version` is unchanged.
- [X] T040 [US2] In `…/cooknote/photo/PhotoService.java` add (research R9, data-model.md
  "Lifecycle"):
  - `PhotoChangeResponse set(UUID ownerId, UUID recipeId, ProcessedPhoto)`: one transaction that
    locks, writes, replaces the row with a new data-model.md `recipe_photo.id` from `photoIdGenerator`, touches
    `updated_at` and publishes `PhotoFilesReleased` for the old photo; logs `PHOTO_ADDED` or
    `PHOTO_REPLACED`;
  - `void remove(UUID ownerId, UUID recipeId)`: deletes the row and touches only when a photo
    existed; logs `PHOTO_REMOVED`.

  Create `…/cooknote/photo/dto/PhotoChangeResponse.java` (`photo`, `updatedAt`).
- [X] T041 [US2] Create `…/cooknote/photo/RecipePhotoController.java` (`PUT` multipart and `DELETE
  /api/v1/recipes/{id}/photo`, thin, `Cache-Control: no-store`, OpenAPI annotations): a malformed ID
  → `RECIPE_NOT_FOUND`; a missing part → `VALIDATION_FAILED`.
- [X] T042 [P] [US2] Create `frontend/src/features/recipes/recipePhotoApi.ts` (`setRecipePhoto(id,
  file)`, `removeRecipePhoto(id)`, outcome style of `recipesApi.ts`).
- [X] T043 [US2] Create `frontend/src/features/recipes/PhotoSection.tsx` and
  `frontend/src/features/recipes/RemovePhotoDialog.tsx` (native `<dialog>`, as
  `DeleteRecipeDialog`) per contracts/ui-screens.md, reusing `PhotoPicker`'s browser checks and
  `RecipePhotoImage`. Place `PhotoSection` between the heading and the body in
  `frontend/src/features/recipes/RecipeDetailsPage.tsx`, updating the page's recipe on change.

**Checkpoint**: US2 tests pass; photos can be managed from recipe details.

---

## Phase 5: User Story 3 - See photos when browsing and reading recipes (Priority: P1)

**Goal**: Every card shows a thumbnail or a placeholder; detail views show the photo (spec FR-010 to
FR-012, research R15).

**Independent Test**: With one public recipe with a photo and one without, every list response has
the right `photo` member. Each card list shows thumbnails, never display images, and the public view
shows the photo.

### Tests for User Story 3 ⚠️ (write first; they must fail)

- [X] T044 [P] [US3] Extend `…/cooknote-test/recipe/RecipeListIT.java`, `ExploreListIT.java`,
  `PublicRecipeApiIT.java`, `…/cooknote-test/bookmark/BookmarkListIT.java` and
  `…/cooknote-test/profile/ProfileListIT.java`:
  - `photo` is null without a photo and a `RecipePhoto` with it, with `thumbnailUrl`, `displayUrl`,
    `width` and `height`;
  - ordering and paging are unchanged when only some recipes have photos.

  The existing `…PerformanceIT` classes stay green after T048.
- [X] T045 [P] [US3] Create `frontend/src/components/photo/PhotoThumbnail.test.tsx`
  (contracts/ui-screens.md `PhotoThumbnail`):
  - `thumbnailUrl`, `alt=""`, lazy loading;
  - the placeholder when there is no photo;
  - the placeholder after an image load error.
- [X] T046 [P] [US3] Extend `MyRecipesPage.test.tsx`, `ExplorePage.test.tsx`, `SavedCard.test.tsx`,
  `ProfileView.test.tsx` and `PublicRecipeView.test.tsx`:
  - cards render `PhotoThumbnail` with the thumbnail URL, never `displayUrl`;
  - cards without a photo render the placeholder;
  - the public view shows `RecipePhotoImage` only when there is a photo.

### Implementation for User Story 3

- [X] T047 [US3] Add the nullable `photo` member (`RecipePhoto`) to
  `…/cooknote/recipe/dto/RecipeSummary.java`, `PublicRecipeSummary.java` and
  `PublicRecipeResponse.java`, updating every constructor call.
- [X] T048 [US3] Add `LEFT JOIN recipe_photo p ON p.recipe_id = r.id`, selecting data-model.md
  `recipe_photo.id`, `recipe_photo.width` and `recipe_photo.height` and mapping them through
  `RecipePhoto.of`, to:
  - `RecipeQueryRepository.page`, `explorePage` and `publicRecipe` in
    `…/cooknote/recipe/RecipeQueryRepository.java`;
  - the Saved list in `…/cooknote/bookmark/BookmarkRepository.java`;
  - the recipes page in `…/cooknote/profile/ProfileQueryRepository.java`.

  Ordering, filters and limits stay as they are (FR-012).
- [X] T049 [P] [US3] Create `frontend/src/components/photo/PhotoThumbnail.tsx` (4:3 frame,
  `object-fit: cover`, placeholder with a plate outline, `onError` fallback) with styles in
  `photo.css`. Add `photo` to the card types in `recipesApi.ts`, `exploreApi.ts`, `savedApi.ts` and
  `profileApi.ts`.
- [X] T050 [US3] Use `PhotoThumbnail` in `frontend/src/features/recipes/RecipeCard.tsx`,
  `frontend/src/features/explore/ExploreCard.tsx`, `frontend/src/features/saved/SavedCard.tsx` and
  the cards in `frontend/src/features/profile/ProfileView.tsx`. Show `RecipePhotoImage` in
  `frontend/src/features/recipes/PublicRecipeView.tsx` below the heading and creator line. Adjust
  `recipes.css`, `explore.css`, `saved.css` and `profile.css` so cards keep one shape.

**Checkpoint**: US3 tests pass; photos appear on all cards and detail views.

---

## Phase 6: User Story 4 - Photos stay as private as their recipe (Priority: P1)

**Goal**: Prove and, where needed, fix that photo access follows the recipe's visibility at every
request, with identical refusals and the agreed cache headers (spec FR-013, FR-015, FR-023).

**Independent Test**: A private recipe's photo is refused to another user and to anonymous visitors
exactly like a missing photo. It is served after publishing and refused again after making private.
The cache headers match the contract.

The access rule itself is built in Phase 2 (T024, T025), test-first through T012. This phase adds the
full matrix, visibility changes over time, the cache headers and the metadata checks, which are not
covered by T012.

### Tests for User Story 4 ⚠️ (write first; any part not covered by T012 must fail before T053 if wrong)

- [X] T051 [P] [US4] Create `…/cooknote-test/photo/PhotoAccessIT.java` (contracts/photos-api.md `GET
  /photos/…` table, SC-005):
  - the full caller × visibility matrix for both variants;
  - publish → served; make private → refused at the next request;
  - refusals byte-identical to an unknown photo ID, a malformed ID and an unknown variant;
  - a replaced photo's old address refused, including to the owner;
  - headers: `Content-Type: image/webp`, `Content-Length`, `X-Content-Type-Options: nosniff`,
    `Cache-Control: private, max-age=300` (public) or `private, no-store` (private), with no `ETag`,
    `Last-Modified`, `Expires`, `Pragma` or `Set-Cookie`;
  - a served image uploaded with GPS and camera EXIF contains no metadata (SC-007);
  - no response member anywhere exposes the original file name, upload time or owner ID (FR-015).
- [X] T052 [P] [US4] Add to `frontend/e2e/recipe-photos.spec.ts` (create the file; US1 and US2
  scenarios follow in T064) a privacy scenario: as the owner of a private recipe with a photo, read
  the thumbnail URL; in a new signed-out context the URL answers 404; after publishing it answers
  200; after making private, 404.

### Implementation for User Story 4

- [X] T053 [US4] Fix any failure from T051 in `…/cooknote/photo/PhotoService.java` or
  `PhotoController.java`. If Spring Security overrides the cache headers, set them before the
  response is committed, and record the finding in research R10. Record "no change needed" in this
  task if all pass.
  **Done 2026-12-13:** headers were correct, but image GETs also set the `XSRF-TOKEN` cookie
  (`csrf.spa()` loads the token on every request). Fixed with
  `shared/security/ImageRequestsCsrfTokenRepository`; recorded in research R10.

**Checkpoint**: US4 tests pass.

---

## Phase 7: User Story 5 - Photos are removed with their recipe or account (Priority: P2)

**Goal**: Files are removed after recipe and account deletion commit; leftovers are swept (spec
FR-016 to FR-018, research R11, R12).

**Independent Test**: Delete a recipe with a photo and an account with several. Their photos 404
and their folders are gone. A simulated file-deletion failure leaves the deletion in place, and the
sweep cleans up later.

### Tests for User Story 5 ⚠️ (write first; they must fail)

- [X] T054 [P] [US5] Create `…/cooknote-test/photo/PhotoLifecycleIT.java`:
  - recipe deletion → row gone in the same transaction, variants 404, `{owner}/{recipe}/` folder
    gone after commit, other recipes' files untouched;
  - account deletion → all of the owner's photos 404 and `{owner}/` gone, other owners untouched;
  - a failing `PhotoStorage` (test double bean or a read-only folder) → the deletion still commits,
    `PHOTO_FILES_DELETE_FAILED` is logged, and files remain until the sweep.
- [X] T055 [P] [US5] Create `…/cooknote-test/photo/PhotoSweeperIT.java` (research R12, data-model.md
  invariant 5), calling the sweep with an explicit time:
  - files without a row and older than 1 h removed; younger ones kept;
  - `.tmp` files older than 1 h removed;
  - files with a matching row kept;
  - a file whose photo ID exists under a different recipe or owner removed;
  - empty folders older than 1 h removed;
  - names outside the layout never touched;
  - one `PHOTO_SWEEP` log line with counts.
- [X] T056 [P] [US5] Extend `…/cooknote-test/account/AccountDeletionIT.java`: `AccountDeleted` is
  published once inside the deletion transaction and not on a wrong password.

### Implementation for User Story 5

- [X] T057 [US5] Create `…/cooknote/account/AccountDeleted.java` (record `UUID userId`, Javadoc in
  the style of `RecipeDeleted`). Publish it from `AccountService.delete` in
  `…/cooknote/account/AccountService.java` after `accounts.flush()` and before the success event
  record.
- [X] T058 [US5] In `…/cooknote/photo/PhotoFileCleanup.java` add after-commit listeners for
  `RecipeDeleted` (delete the recipe folder) and `AccountDeleted` (delete the owner folder), logging
  failures as `PHOTO_FILES_DELETE_FAILED` without rethrowing (research R11).
- [X] T059 [US5] Create `…/cooknote/photo/PhotoSweeper.java`: a public `SweepResult sweep(Instant
  now)` per research R12, and a `@Scheduled(fixedDelay = 1 h, initialDelay = 10 min)` method that
  calls it with the clock. Constants for the delay and the grace period, with a comment citing
  Constitution II.
- [X] T060 [US5] Make sure the existing delete confirmation (`DeleteRecipeDialog`) and account
  deletion warning are unchanged (spec FR-019): their tests stay green with no edits.
- [X] T061 [US5] Enable the sweep assertion left in `DraftPhotoSaveIT` (T029).

**Checkpoint**: US5 tests pass.

---

## Phase 8: Polish & Cross-Cutting Concerns

- [X] T062 [P] Create `…/cooknote-test/photo/PhotoPerformanceIT.java` (SC-002): 20 uploads of the
  ~5 MB camera JPEG through `PUT …/photo`; the 95th percentile of the time from request start until
  the display variant is fetchable is under 5 s. Print the timings.
- [X] T063 [P] Extend `…/cooknote-test/shared/security/SensitiveLoggingIT.java` (upload with a
  distinctive original file name and EXIF camera make; neither, nor any image bytes, appears in the
  logs) and `…/cooknote-test/shared/web/ApiDocsIT.java` (the three new operations, the multipart
  request bodies and the `photo` member are documented).
- [X] T064 Complete `frontend/e2e/recipe-photos.spec.ts` with fixtures
  `frontend/e2e/fixtures/dish.jpg` and `frontend/e2e/fixtures/dish-rotated.jpg` (small, committed,
  no personal metadata):
  - US1: choose a photo in review, save, see it on details and its thumbnail on My Recipes;
  - an oversize or wrong-type message;
  - US2: replace and remove through the dialog;
  - US3: Explore and Saved cards show the thumbnail and no display variant is requested on list
    pages (SC-003);
  - US5: delete the recipe and its thumbnail address answers 404.

  For SC-001, count the actions after choosing the file (at most three) and assert that adding a
  photo, in review and on details, takes under 30 seconds from opening the screen until the photo
  is shown.
- [X] T065 [P] Extend `frontend/e2e/accessibility.spec.ts` and `frontend/e2e/keyboard.spec.ts`
  (SC-008):
  - axe on the review screen with and without a photo, recipe details with and without a photo, and
    My Recipes with photos;
  - keyboard-only add, replace and remove (with the dialog).
- [X] T066 [P] Update `README.md` (recipe photos, the photo folder and its setting) and `CLAUDE.md`
  ("Current state": feature 008 with the `photo` package, endpoints, `V10`, the setting, the native
  library and ADR-0015, `AccountDeleted`, the hourly sweep, and `frontend/src/components/photo`).
  Check that requirements §9 still matches (local storage behind an abstraction).
- [X] T067 Run every check in [quickstart.md](quickstart.md):
  - `.\mvnw verify`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build`;
  - `npm run test:e2e` with the app running;
  - the manual walk-through.

  Report failures verbatim. Delete the local `data/photos` test leftovers, if any, only from the
  owner IDs the walk-through created.
  **Done 2026-12-13:** all automated checks pass (see the implementation report). The manual
  walk-through is left to the owner; `data/photos` holds only e2e-run files and was not cleared.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none. T002 before any backend task that compiles against the library.
- **Foundational (Phase 2)**: after Setup; blocks every story.
  - T013 before T004 passes.
  - T015 → T016 → T017; T018 before T024.
  - T019 → T020; T021–T023 before T024; T024 → T025.
  - T012 (after T011) is written before T024 and T025 and passes once they are done.
- **US1 (Phase 3)**: after Foundational.
- **US2 (Phase 4)**: after Foundational; T043 reuses `PhotoPicker` checks from T034, so frontend
  work follows US1's T034.
- **US3 (Phase 5)**: after Foundational (T019). It is independent of US1 and US2, which only
  create the data it shows; its ITs insert photos through `PhotoTestSupport`.
- **US4 (Phase 6)**: after Foundational (T024, T025). The e2e scenario T052 needs US2's backend
  (T041) to publish and change photos through the API, or `PhotoTestSupport`.
- **US5 (Phase 7)**: after Foundational. T061 after T029 and T059.
- **Polish (Phase 8)**: after all stories.

### Within each story

- Tests first; they must fail.
- Backend: repository/rules → service → controller. Frontend: API module → component → screen.

### Parallel Opportunities

- Phase 1: T003 in parallel with T002.
- Phase 2:
  - tests T004–T010 in parallel; T012 after the helper T011;
  - T014, T015, T018, T019, T021, T022, T026, T027, T028 in parallel;
  - then T016 → T017 and T020, T023 → T024 → T025.
- US1: T029–T031 in parallel; T034 in parallel with the backend tasks T032–T033.
- US2: T036–T038 in parallel; T042 in parallel with T039–T041.
- US3: T044–T046 in parallel; T049 in parallel with T047–T048.
- US4: T051 and T052 in parallel.
- US5: T054–T056 in parallel.
- Polish: T062, T063, T065 and T066 in parallel.

---

## Parallel Example: User Story 1

```text
Task: "Create DraftPhotoSaveIT in …/cooknote-test/photo/DraftPhotoSaveIT.java"
Task: "Create PhotoPicker.test.tsx in frontend/src/components/photo/"
Task: "Extend ReviewPage.test.tsx and submissionsApi.test.ts with photo save"
```

## Parallel Example: User Story 3

```text
Task: "Extend the recipe, Explore, Saved and profile list ITs with the photo member"
Task: "Create PhotoThumbnail.test.tsx in frontend/src/components/photo/"
Task: "Extend card and public view component tests with thumbnails"
```

---

## Implementation Strategy

### MVP first (User Story 1)

1. Phase 1 and Phase 2: the pipeline, storage, the image endpoint and the owner's `photo` member.
2. Phase 3 (US1): a draft can be saved with a photo, visible on recipe details.
3. Stop and validate US1 with its tests. US2 to US4 ship in the same pull request: without them
   photos cannot be changed, are not on cards, and privacy is untested.

### Incremental delivery

1. Foundation → US1 (draft photo) → US2 (manage on details) → US3 (cards and views) → US4
   (privacy, mostly tests) → US5 (deletion and sweep) → Polish.
2. Run the story's tests at each checkpoint. The feature is mergeable only after Phase 8 (T067).

---

## Notes

- [P] tasks touch different files and depend on no unfinished task.
- Every task traces to spec FRs through plan.md and research.md.
- Commit only when the owner asks.
- Never build excluded items:
  - more than one photo per recipe, galleries or step photos;
  - captions, cropping, filters or editing;
  - sending photos to the analyzer;
  - profile pictures;
  - likes, comments or reporting of photos;
  - photo controls on the edit page;
  - keeping the original upload.
