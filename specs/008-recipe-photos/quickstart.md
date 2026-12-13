# Quickstart: Validating Recipe Photos

**Feature**: 008-recipe-photos | Contracts: [photos-api.md](contracts/photos-api.md),
[ui-screens.md](contracts/ui-screens.md) | Data: [data-model.md](data-model.md)

## Prerequisites

- Docker Desktop running; JDK 25 and Node.js 26 as in `CLAUDE.md`.
- Root `.env` from `.env.example`, including the new `COOKNOTE_PHOTO_STORAGE_DIR` line (the default
  `../data/photos` needs no change).
- `npm ci` in `frontend/` and `npx playwright install chromium` once.

## Automated checks

| Command | Directory | Covers |
|---|---|---|
| `.\mvnw verify` | `backend/` | Unit tests, Testcontainers ITs, Spotless |
| `npm run lint`, `npm run format:check`, `npm test`, `npm run build` | `frontend/` | Lint, format, component tests, type check and build |
| `npm run test:e2e` (app running: database, backend, frontend) | `frontend/` | End-to-end, accessibility and keyboard checks |

## Tests mapped to success criteria

| Criterion | Proved by |
|---|---|
| SC-001 add a photo quickly, ≤ 3 actions after choosing | e2e `recipe-photos.spec.ts`: draft review and details flows, counting actions |
| SC-002 5 MB photo visible within 5 s | `PhotoPerformanceIT`: generated 5 MB, 4000 × 3000 JPEG through `PUT …/photo`, 20 runs, 95th percentile < 5 s |
| SC-003 cards load thumbnails only; thumbnail ≤ 1/10 of display | `PhotoProcessorTest` (byte sizes); component tests check cards use `thumbnailUrl`; e2e checks no `display` request on list pages |
| SC-004 every rejected file refused with its code, nothing kept | `ImageHeadersTest`, `PhotoValidatorTest` (each rule); `RecipePhotoApiIT`, `DraftPhotoSaveIT` (codes, no row, no file after sweep) |
| SC-005 private photos refused like missing ones; cache headers | `PhotoAccessIT`: other user, anonymous, before and after publish and make-private; byte-identical 404 bodies; `Cache-Control` values |
| SC-006 nothing fetchable after delete, replace, remove; sweep leaves no orphan | `PhotoLifecycleIT` (recipe and account deletion, replace, remove), `PhotoSweeperIT` |
| SC-007 no metadata in served images | `PhotoProcessorTest` and `PhotoAccessIT`: upload with EXIF GPS and camera tags, check served bytes have no `EXIF`/`XMP`/`ICCP` chunk |
| SC-008 accessibility and keyboard | `accessibility.spec.ts`, `keyboard.spec.ts` extended with the review screen with and without photo, details with and without photo, a card list with photos |

Further tests per the constitution: `RecipePhotoTest` (URL building), orientation cases 1–8,
`PhotoSaveConcurrencyIT` (two simultaneous replaces → one photo, other files gone; replace racing
recipe deletion), `FlywayMigrationIT` (version 10), `ApiDocsIT` (new endpoints and multipart
bodies), `SensitiveLoggingIT` (no file names, metadata or bytes in logs), list ITs of features 004
to 007 extended with the `photo` member, component tests for `PhotoPicker`, `PhotoThumbnail`,
`RecipePhotoImage`, `PhotoSection`, `RemovePhotoDialog`, the review page and each card.

## Manual walk-through (about 10 minutes)

1. `docker compose up -d --wait` (root), `.\mvnw spring-boot:run` (`backend/`), `npm run dev`
   (`frontend/`). The backend log's startup diagnostics show the photo folder's absolute path.
2. Register **ana**, add a recipe, wait for the draft, choose a phone photo taken sideways, check the
   preview, **Save**. The recipe page shows the photo upright; My Recipes shows its thumbnail.
3. Choose a renamed `.txt` file as a photo → "not a supported photo"; a 6 MB photo → "larger than
   5 MB". Nothing changes.
4. On the recipe page: **Replace photo**, then **Remove photo** → dialog → **Remove photo**. The
   placeholder appears and the recipe moves to the top of My Recipes (recently updated).
5. Add a photo again, copy the photo's address from the browser's developer tools (`/api/v1/photos/…`),
   and open it in a private window → "not found". Publish the recipe → it opens. Make it private →
   new requests are refused (a copy the browser already has may show for up to 5 minutes).
6. Register **ben**, save ana's public recipe; Explore and Saved cards show the thumbnail.
7. As ana, delete the recipe; the `data/photos/{ana's id}/{recipe id}/` folder is gone. Delete
   ana's account; `data/photos/{ana's id}/` is gone.
8. Download a served photo and check its properties: WebP, at most 1600 px, no location or camera
   data.
