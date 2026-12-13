# Implementation Plan: Recipe Photos

**Branch**: `008-recipe-photos` | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/008-recipe-photos/spec.md`

## Summary

A recipe gets one optional finished-dish photo. The creator can attach it while reviewing a draft
(saved together with the recipe, all or nothing) and add, replace or remove it later from the
recipe's details page. Every upload is checked on the server (size, declared type, real content,
animation, pixel dimensions, decodability), turned upright, stripped of metadata and re-encoded to
WebP in two versions: a thumbnail of at most 400 px for cards and a display version of at most
1600 px (OD-08). Photos are served only to those who may see the recipe at that moment, with at most
5 minutes of browser caching for public ones. Files go when their photo is replaced or removed, or
when the recipe or account is deleted, after the transaction commits; an hourly sweep removes
anything left over.

**Backend** (new `photo` capability, research R1):
- **Library**: `com.github.usefulness:webp-imageio` 0.11.0 (libwebp 1.6.0, bundled natives) for
  WebP reading and writing; JDK ImageIO for JPEG and PNG (R2, **ADR-0015**, accepted).
- **Pipeline**: `ImageHeaders` (signatures, dimensions, animation, EXIF orientation; no decoder) →
  `PhotoValidator` → `PhotoProcessor` (decode with warnings as failures, orient, downscale, encode;
  at most 2 at once) (R3–R5, R14).
- **Storage**: `PhotoStorage` / `LocalPhotoStorage` under `COOKNOTE_PHOTO_STORAGE_DIR`,
  `{owner}/{recipe}/{photo}-{display|thumbnail}.webp`, atomic writes (R6).
- **Migration `V10`**: table `recipe_photo` (`recipe_id` primary key and cascading foreign key,
  unique photo `id`, display `width`/`height`, `created_at`) (R7).
- **Endpoints**: `PUT`/`DELETE /api/v1/recipes/{id}/photo`; open `GET /api/v1/photos/{photoId}/{variant}`;
  `POST /api/v1/submissions/{id}/recipe` also accepts multipart with an optional photo (R8–R10).
- **Changed responses**: an optional `photo` member on recipe detail and all card responses (R15).
- **Consistency**: recipe row lock for every photo change; `updated_at` set without touching
  `version`; files deleted after commit through `RecipeDeleted`, a new `AccountDeleted` event and an
  internal `PhotoFilesReleased`; rollback cleanup; hourly `PhotoSweeper` (R9, R11, R12).
- **Settings and limits**: one new setting, `COOKNOTE_PHOTO_STORAGE_DIR`; multipart 5 MB per file and
  6 MB per request; Tomcat swallow size 8 MB; five new error codes (R13).

**Frontend** (R17): multipart sending in `api/client.ts`; new `components/photo/` (`PhotoPicker`,
`PhotoThumbnail`, `RecipePhotoImage`, `photoMessages`); the picker on the review screen;
`PhotoSection` and `RemovePhotoDialog` on recipe details; thumbnails on all four card types; the
photo on the public recipe view.

**Tests**: unit tests for header parsing, validation, orientation, processing and URLs; Testcontainers
ITs for the API, access and caching, lifecycle, concurrency, sweep, performance, logging and
migration; component tests; a new e2e spec plus accessibility and keyboard checks. Mapping in
[quickstart.md](quickstart.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: Spring Boot 4.2 (MVC multipart, `JdbcClient`, JPA, Security,
scheduling), React 19, React Router 8. **One new backend library**: `webp-imageio` 0.11.0 (R2,
Complexity Tracking). No new frontend library.

**Storage**: PostgreSQL 18, migration `V10__recipe_photo.sql` (one table). Image files on the local
file system under `COOKNOTE_PHOTO_STORAGE_DIR` (ADR-0004, requirements §9).

**Testing**: JUnit, AssertJ, Spring Boot Test with Testcontainers PostgreSQL and a temporary photo
folder per test class; Vitest with Testing Library; Playwright with axe.

**Target Platform**: Local developer machine (Windows 11 primary; the native library also covers
Linux and macOS); evergreen desktop and mobile browsers, which all display WebP.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**: A 5 MB photo is processed and visible within 5 s (SC-002); about 1 s
expected for a 12 MP JPEG thanks to subsampled decoding (R5). List pages download thumbnails only,
about 15–40 KB each (SC-003). One `LEFT JOIN` on a primary key per list query; no extra queries
(NFR-PERF-02).

**Constraints**:
- **Spec scope**: one photo per recipe; changed from recipe details only; draft photo saved with the
  recipe, all or nothing; WebP 400/1600 only, original not kept; `private, max-age=300` for public
  photos and `no-store` for private ones; last change wins (spec Clarifications).
- **Never reveal a private photo**: every serve checks visibility or ownership at request time;
  identical 404s (FR-013).
- **Native code sees only checked input**: size, type, signature and dimensions are checked in Java
  first (R2, R3).
- **No metadata out**: output is encoded from pixels (FR-009).
- **Files after commit only; nothing deleted outside the storage layout** (R11, R12).
- **Logging**: IDs, codes and sizes only (R16).

**Scale/Scope**: Local MVP.
- **Backend**: about 16 new classes in `photo`, 1 new event in `account`, 1 migration, 3 new
  endpoints, 1 endpoint extended, 4 response types extended, 1 new setting.
- **Frontend**: about 7 new and 12 changed modules, no new routes, 1 new e2e spec.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ New capability `photo` (R1). Controllers delegate to `PhotoService`; responses are records (`RecipePhoto`, `PhotoChangeResponse`). One-way dependencies `photo` → `recipe`, `account`; `submission` → `photo`; no cycles. No new Maven module |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; nothing speculative | ✅ | ✅ Every FR traces to FR-PHO-01 to -06, FR-AI-16, FR-AUTH-17, BR-05/06. One photo only; no captions, galleries, cropping or AI use of photos. The one new library is justified in Complexity Tracking. `PhotoStorage` is the abstraction ADR-0004 requires, with one implementation. Limits, grace period and concurrency are constants; only the folder is a setting |
| III. Testing | Unit tests for rules and validation; Testcontainers ITs for persistence and API; component and e2e tests | ✅ | ✅ SC-001 to SC-008 mapped in [quickstart.md](quickstart.md), plus concurrency, migration, docs and logging ITs |
| IV. Security and privacy | Server-side authorization; uploads validated by content and declared type; private never visible; nothing sensitive in logs | ✅ | ✅ Owner checks under a row lock; visibility checked on every serve; identical 404s; random photo IDs. Content sniffing, header parsing and decode checks (R3). Metadata removed (R4). No user input in file paths (R6). `private` caching only (R10). No bytes, names or metadata logged (R16) |
| V. Trustworthy AI | Original text immutable; AI never saves or publishes | ✅ | ✅ Photos never reach the analyzer; the draft save stays an explicit owner action |
| VI. Data integrity | Flyway only; atomic deletion; files after commit with automatic cleanup; explicit concurrency | ✅ | ✅ V10 only. Cascading foreign key; rows removed in the deleting transaction; files after commit (R11); rollback cleanup and hourly sweep (R12). Photo changes serialized by the recipe row lock, last change wins by design (R9). Lists still paged in SQL |
| VII. Local-first | No cloud; pinned tools; non-interactive commands; config from env | ✅ | ✅ Local folder storage. The native library ships in the jar; no installs. New setting documented in `.env.example` and the configuration contract. Native-access flag added to the Maven configuration, so commands are unchanged |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ The owner approved all eight decisions below and accepted ADR-0015 on 2026-12-13 |

**Result**: PASS. The owner approved all decisions below and accepted ADR-0015 on 2026-12-13. The
Complexity Tracking entries are approved.

## Owner decisions at plan review (2026-12-13)

All eight items below were **approved** by the project owner.

1. **New library `webp-imageio` 0.11.0** with bundled native libwebp 1.6.0 (R2, ADR-0015, Accepted
   2026-12-13). It is the only free way found to write WebP from Java without installing a program.
2. **Limits beyond the spec**: at most 12,000 px a side and 40 megapixels (R3); WebP quality 80
   (display) and 75 (thumbnail) (R5); at most 2 photos processed at once (R14).
3. **Storage setting** `COOKNOTE_PHOTO_STORAGE_DIR`, default `../data/photos` (the repository's
   `data/photos`, git-ignored), files grouped by owner and recipe (R6).
4. **New `recipe_photo` table** in migration V10, instead of photo columns on `recipe` (R7).
5. **API shape** (R8–R10, R13): multipart on the existing draft-save endpoint; `PUT`/`DELETE
   /recipes/{id}/photo`; open `GET /photos/{photoId}/{display|thumbnail}`; error codes
   `PHOTO_TOO_LARGE` (413), `PHOTO_UNSUPPORTED_TYPE` (415), `PHOTO_INVALID_IMAGE` (400),
   `PHOTO_DIMENSIONS_TOO_LARGE` (400), `PHOTO_NOT_FOUND` (404).
6. **New `AccountDeleted` event** published by account deletion, so photo files are removed after
   commit (R11).
7. **Orphan sweep** every hour with a 1-hour grace period, touching only files that match the storage
   layout (R12).
8. **Colour profiles are ignored** (pixels treated as sRGB); wide-gamut photos may look slightly
   less saturated (R4).

`CLAUDE.md` ("Current state", Commands unchanged), the README and requirements §9 references are
updated during implementation; `CLAUDE.md` also gains a pointer to ADR-0015.

## Project Structure

### Documentation (this feature)

```text
specs/008-recipe-photos/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R18
├── data-model.md                # Phase 1: V10, files, lifecycle, invariants, events
├── quickstart.md                # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── photos-api.md            # Endpoints, changed responses, errors, setting
│   └── ui-screens.md            # Picker, thumbnails, photo section, dialog
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)

docs/adr/0015-photo-processing-webp-imageio.md   # Accepted 2026-12-13
```

### Source Code (repository root)

```text
backend/
├── pom.xml                                    # + webp-imageio; --enable-native-access for run and tests
└── src/main/
    ├── java/com/nikhilamin/cooknote/
    │   ├── photo/                             # NEW capability
    │   │   ├── RecipePhotoController.java     # PUT, DELETE /api/v1/recipes/{id}/photo
    │   │   ├── PhotoController.java           # GET /api/v1/photos/{photoId}/{variant}
    │   │   ├── PhotoService.java              # attachToNewRecipe, set, remove, serve (access + cache)
    │   │   ├── PhotoRepository.java           # JdbcClient: recipe_photo rows, serve lookup, sweep check
    │   │   ├── ImageHeaders.java              # signatures, dimensions, animation, EXIF orientation
    │   │   ├── PhotoValidator.java            # R3 rules → PhotoErrors
    │   │   ├── PhotoProcessor.java            # decode, orient, downscale, encode; semaphore(2)
    │   │   ├── ProcessedPhoto.java            # two WebP byte arrays + display size
    │   │   ├── PhotoStorage.java              # interface (ADR-0004)
    │   │   ├── LocalPhotoStorage.java         # layout, atomic writes, folder removal, startup check
    │   │   ├── PhotoStorageProperties.java    # cooknote.photos.storage-dir
    │   │   ├── PhotoFileCleanup.java          # after-commit / after-rollback listeners
    │   │   ├── PhotoFilesReleased.java, PhotoFilesWritten.java   # internal events
    │   │   ├── PhotoSweeper.java              # hourly orphan sweep
    │   │   ├── PhotoErrors.java               # five codes
    │   │   ├── PhotoEventLog.java
    │   │   └── dto/PhotoChangeResponse.java
    │   ├── account/AccountDeleted.java        # NEW event; AccountService.delete publishes it
    │   ├── recipe/
    │   │   ├── dto/RecipePhoto.java           # NEW; added to the four response records
    │   │   ├── RecipeService.java             # + lockOwnedForPhotoChange, touchUpdatedAt
    │   │   └── RecipeQueryRepository.java     # LEFT JOIN recipe_photo; photoOf(recipeId)
    │   ├── bookmark/BookmarkRepository.java   # LEFT JOIN recipe_photo
    │   ├── profile/ProfileQueryRepository.java # LEFT JOIN recipe_photo
    │   ├── submission/SubmissionController.java, SubmissionService.java   # multipart save
    │   ├── shared/security/SecurityConfig.java   # permit GET /api/v1/photos/**
    │   ├── shared/web/ApiExceptionHandler.java   # MaxUploadSizeExceededException → PHOTO_TOO_LARGE
    │   └── shared/config/StartupDiagnostics.java # photo folder path
    └── resources/
        ├── application.yaml                   # multipart limits, swallow size, cooknote.photos.storage-dir
        └── db/migration/V10__recipe_photo.sql

backend/src/test/
├── java/com/nikhilamin/cooknote/photo/
│   ├── ImageHeadersTest, PhotoValidatorTest, PhotoProcessorTest (orientation 1–8), RecipePhotoTest
│   ├── LocalPhotoStorageTest
│   ├── TestImages.java, PhotoTestSupport.java # generated fixtures, EXIF/GPS, truncation; helpers
│   ├── PhotoServeIT, RecipePhotoApiIT, DraftPhotoSaveIT, PhotoAccessIT, PhotoLifecycleIT
│   ├── PhotoSaveConcurrencyIT, PhotoSweeperIT, PhotoPerformanceIT
├── java/…/shared/                             # FlywayMigrationIT (10), ApiDocsIT, SensitiveLoggingIT extended
├── java/…/recipe|bookmark|profile/            # list/detail ITs assert the photo member
└── resources/photo/animated.png, animated.webp

frontend/
├── src/
│   ├── api/client.ts (+ test)                 # multipart send
│   ├── components/photo/                      # NEW
│   │   ├── PhotoPicker.tsx (+ test), PhotoThumbnail.tsx (+ test), RecipePhotoImage.tsx (+ test)
│   │   ├── photoMessages.ts, photo.css
│   ├── features/submissions/ReviewPage.tsx (+ test), submissionsApi.ts   # picker, multipart save
│   ├── features/recipes/
│   │   ├── PhotoSection.tsx (+ test), RemovePhotoDialog.tsx (+ test), recipePhotoApi.ts   # NEW
│   │   ├── RecipeDetailsPage.tsx, RecipeCard.tsx, PublicRecipeView.tsx (+ tests), recipesApi.ts
│   ├── features/explore/ExploreCard.tsx, exploreApi.ts
│   ├── features/saved/SavedCard.tsx (+ test)
│   └── features/profile/ProfileView.tsx (+ test)
└── e2e/
    ├── recipe-photos.spec.ts                  # NEW: draft photo, add/replace/remove, privacy, deletion
    ├── fixtures/dish.jpg, dish-rotated.jpg    # small committed photos
    └── accessibility.spec.ts, keyboard.spec.ts   # + photo states (SC-008)

Root: .env.example (+ COOKNOTE_PHOTO_STORAGE_DIR), .gitignore (+ /data/),
specs/001-project-foundation/contracts/configuration.md (+ setting), README.md, CLAUDE.md.
```

**Structure Decision**: The monorepo layout is unchanged. Backend work is a new `photo` capability,
one event in `account`, one migration and small additions to the recipe, bookmark, profile and
submission queries and controllers. On the frontend, shared photo components live in
`components/photo/` because four features use them; the owner-only photo section belongs to
`features/recipes`.

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| Library `com.github.usefulness:webp-imageio` 0.11.0 (native libwebp, brings `kotlin-stdlib`) | OD-08 requires WebP output; the JDK cannot write or read WebP (R2) | TwelveMonkeys reads WebP but cannot write it; `cwebp` must be installed on every machine; JDeli is commercial; JPEG output was rejected by the owner |
| `PhotoStorage` interface with one implementation | ADR-0004 requires local storage behind an abstraction so production storage can replace it (requirements §9) | Calling the file system directly from the service would contradict an accepted ADR |
| Hourly `PhotoSweeper` | Constitution VI and ADR-0011 require automatic cleanup when an after-commit file deletion fails or an upload is interrupted | Deleting inside the transaction cannot be rolled back (ADR-0011) |
