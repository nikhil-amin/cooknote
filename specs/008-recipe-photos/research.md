# Research: Recipe Photos

**Feature**: 008-recipe-photos | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

Each item records a decision, why it was made, and what else was considered. "Spec" references
point to [spec.md](spec.md); "R" numbers are referenced from the plan, data model and contracts.

---

## R1. Capability package and dependency direction

- **Decision**: A new capability package `com.nikhilamin.cooknote.photo` owns image validation and
  processing, file storage, the `recipe_photo` table, the photo endpoints, file deletion after
  commit and the orphan sweep. Dependencies are one-way: `photo` → `recipe` (events, row lock,
  `RecipePhoto` DTO), `photo` → `account` (deletion event), `submission` → `photo` (attach a photo
  when saving a draft). `recipe`, `bookmark` and `profile` read `recipe_photo` in SQL with a
  `LEFT JOIN`, the same way they already read `user_account` from another capability.
- **Rationale**: ADR-0002 lists `photo` as a capability. Keeping files, image handling and the
  table in one package keeps the native image library (R2) out of every other package.
- **Alternatives considered**: Photo code inside `recipe`: mixes binary handling into the recipe
  capability and gives `recipe` a dependency on a native library. A `photo_id` column on `recipe`:
  see R7.

## R2. Image library: WebP decoding and encoding (OD-08)

- **Decision**: Add **`com.github.usefulness:webp-imageio` 0.11.0** (Apache-2.0, released
  2026-06-15). It is an ImageIO plugin with a WebP **reader and writer**, wrapping Google's
  **libwebp 1.6.0** through bundled native libraries (Windows x86_64, Linux x86_64 and others are in
  the jar; they are unpacked and loaded at first use). JPEG and PNG are read with the JDK's built-in
  ImageIO readers. No other image library is added. The library brings `kotlin-stdlib` as a
  transitive dependency. Recorded in **ADR-0015** (accepted by the owner on 2026-12-13).
- **Rationale**: OD-08 requires WebP output; the JDK cannot write WebP. This is the only free,
  maintained, permissively licensed option that both reads and writes WebP from Java without an
  external program. libwebp is Google's reference implementation; 1.6.0 is well past the fix for
  CVE-2023-4863 (fixed in 1.3.2).
- **Java 25 native access**: loading a JNI library prints a restricted-method warning on JDK 24+
  (JEP 472). The backend's run and test configuration passes `--enable-native-access=ALL-UNNAMED`
  (surefire, failsafe and `spring-boot:run` JVM arguments), so the warning is replaced by an explicit
  opt-in.
- **Risk controls for untrusted input to native code**: the 5 MB limit, our own header parsing
  (R3) that checks format and pixel dimensions **before** any decoder runs, and decoding of WebP
  only after those checks. The dependency version is pinned in `pom.xml`.
- **Alternatives considered**:
  - TwelveMonkeys `imageio-webp` 3.15.3: pure Java but **read-only**; WebP cannot be written.
  - `org.sejda.imageio:webp-imageio`: same native approach, older libwebp, less active.
  - Running Google's `cwebp` command-line program: an extra binary every developer must install,
    against local-first reproducibility (Constitution VII).
  - JDeli: commercial license.
  - JPEG output with the JDK only: rejected by the owner in OD-08 (spec Clarifications).

## R3. Validation pipeline (FR-006 to FR-008)

- **Decision**: An upload is checked in this order, and stops at the first failure:
  1. **Size** ≤ 5 MiB (5,242,880 bytes). The multipart limit rejects larger requests before they
     reach the controller (R13); the validator checks the size again.
  2. **Declared type** is `image/jpeg`, `image/png` or `image/webp`, otherwise `PHOTO_UNSUPPORTED_TYPE`.
  3. **Content sniffing** on the first bytes: JPEG `FF D8 FF`; PNG's 8-byte signature; WebP
     `RIFF....WEBP`. Unknown content, or content that does not match the declared type, gives
     `PHOTO_UNSUPPORTED_TYPE` (spec edge cases: same message).
  4. **Header parsing** by our own `ImageHeaders` parser (no decoder involved): pixel width and height
     (JPEG SOF*n* marker, PNG `IHDR`, WebP `VP8 `/`VP8L`/`VP8X`), and animation (PNG `acTL` chunk
     before `IDAT`; WebP `VP8X` animation flag or `ANIM`/`ANMF` chunks). Animated →
     `PHOTO_UNSUPPORTED_TYPE`. A header that cannot be parsed → `PHOTO_INVALID_IMAGE`.
  5. **Dimension limit**: each side ≤ 12,000 px and width × height ≤ 40,000,000 pixels, otherwise
     `PHOTO_DIMENSIONS_TOO_LARGE`. This blocks decompression bombs before decoding.
  6. **Full decode** with an `ImageReader` that has a warning listener: any reader warning (for
     example a truncated JPEG, which the JDK otherwise decodes partially in grey) or exception →
     `PHOTO_INVALID_IMAGE`. Images whose colour model the JDK cannot convert (for example CMYK
     JPEG) are also `PHOTO_INVALID_IMAGE`.
- **Rationale**: FR-007 requires content and declared type to be checked and corrupted, animated and
  oversized images to be refused without relying on the file name or the browser. Parsing headers
  ourselves is small, pure code that unit tests can cover with byte fixtures.
- **Limits chosen**: 40 MP covers every common phone camera's default output (12 to 24 MP) while a
  5 MB file that claims more is almost certainly a bomb. Pixels are 4 bytes when decoded, so 40 MP
  is at most 160 MB; R14 bounds how many decodes run at once.
- **Alternatives considered**: Trusting `ImageIO.read` alone: silently accepts truncated JPEGs and
  decodes before any dimension check. Apache Tika for type detection: a large dependency for three
  signatures.

## R4. Orientation and metadata (FR-009)

- **Decision**: Read the EXIF **orientation** tag (values 1–8) from the JPEG `APP1 Exif` segment,
  the PNG `eXIf` chunk or the WebP `EXIF` chunk with a small TIFF-structure reader in
  `ImageHeaders`, and apply the matching rotation or flip to the decoded pixels before resizing.
  Output is encoded from pixels only, so **no metadata** of any kind (EXIF, GPS, XMP, ICC, comments)
  is written. An unreadable or out-of-range orientation is treated as 1 (upright), not as an error.
- **Rationale**: Phones store sideways photos with an orientation tag; re-encoding from pixels
  strips GPS and camera data by construction (SC-007).
- **Colour**: embedded colour profiles are ignored and pixels are treated as sRGB. Photos taken in a
  wide colour space can look slightly less saturated. Accepted for the MVP.
- **Alternatives considered**: `metadata-extractor` library: another dependency for one tag.
  Keeping the uploaded file with metadata removed: the owner chose not to keep the original (OD-08).

## R5. Resizing and encoding (FR-010, OD-08)

- **Decision**: From the upright image, make the **display** version (longest side at most
  1600 px) and then the **thumbnail** (longest side at most 400 px) from the display version. Neither
  is ever enlarged. Downscaling halves the image step by step with bilinear interpolation, then does
  one final bicubic step to the target size (Java2D), which avoids the aliasing of a single large
  step. Images with an alpha channel keep it; others are encoded without one. WebP **lossy**
  encoding at quality 80 for display and 75 for the thumbnail.
- **Decoding large JPEG and PNG files**: when the longest side is more than twice 1600 px, the JDK
  reader decodes with integer source subsampling to no less than 3200 px on the longest side. This
  cuts memory and time for big phone photos without visible loss after the final downscale.
- **Expected sizes**: about 150–400 KB for display and 15–40 KB for the thumbnail with typical
  photos. SC-003 (thumbnails ≤ one tenth of the display version) holds because a thumbnail has at
  most 1/16 of the display version's pixels.
- **Alternatives considered**: Thumbnailator: a dependency for a few lines of Java2D. Lossless WebP:
  several times larger files for photos.

## R6. Storage layout and file writes (ADR-0004, ADR-0011)

- **Decision**: An interface `PhotoStorage` with one implementation `LocalPhotoStorage`, rooted at
  the setting `COOKNOTE_PHOTO_STORAGE_DIR` (default `../data/photos`, which is the repository's
  `data/photos` when the backend runs from `backend/`; the repository ignores `/data/`). Layout:

  ```text
  {root}/{ownerId}/{recipeId}/{photoId}-display.webp
  {root}/{ownerId}/{recipeId}/{photoId}-thumbnail.webp
  ```

  Every path segment is a UUID that the server generated; no file name or value from the request is
  ever used in a path. Files are written to `{name}.tmp` in the same folder and then moved into
  place with an atomic move. At startup the folder is created if missing and checked for write
  access; if that fails, startup stops with a message naming the setting and the absolute path.
  Startup diagnostics print the absolute path (it is not a secret).
- **Rationale**: ADR-0004 decides local storage behind an abstraction. Grouping by owner and recipe
  lets recipe and account deletion remove one folder after commit without a database lookup (R11).
  The atomic move means a reader never sees a half-written file.
- **Alternatives considered**: Storing image bytes in PostgreSQL: rejected by ADR-0004 and
  requirements §9. A flat folder of photo IDs: recipe and account deletion would then need the photo
  IDs, which the cascade has already removed.

## R7. Persistence: a `recipe_photo` table (FR-001)

- **Decision**: Migration `V10__recipe_photo.sql` creates `recipe_photo` with `recipe_id` as
  primary key (and foreign key to `recipe` with `ON DELETE CASCADE`), a unique random `id` (the
  photo ID used in addresses and file names), the display version's `width` and `height`, and
  `created_at`. See [data-model.md](data-model.md).
- **Rationale**: The primary key on `recipe_id` makes "at most one photo per recipe" a database
  rule. The cascade from `recipe` (and `recipe` from `user_account`) removes photo rows in the same
  transaction as recipe and account deletion (BR-05, BR-06, ADR-0011). A table of its own keeps the
  `Recipe` entity and its Hibernate schema validation unchanged, and gives the `photo` capability
  its own data. Every list query reaches it through its primary key, so a `LEFT JOIN` adds one index
  lookup per row and no extra queries (NFR-PERF-02).
- **Alternatives considered**: `photo_id`, `photo_width`, `photo_height` columns on `recipe`: puts
  `photo` data in the `recipe` table and couples entity updates to photo writes.

## R8. Saving a draft with a photo, as one operation (FR-002, spec Clarifications)

- **Decision**: `POST /api/v1/submissions/{id}/recipe` also accepts `multipart/form-data` with a
  `recipe` part (`application/json`, exactly today's body) and an optional `photo` part. A JSON body
  keeps working unchanged. Order:
  1. Read and check the draft body as today.
  2. If a photo is present, validate and process it (R3–R5) **outside** any transaction: CPU work,
     nothing stored. Rejection → 4xx photo error; nothing is saved and the submission stays
     `ANALYSIS_READY`.
  3. In the existing save transaction: mark the submission saved, create the recipe, then
     `PhotoService.attachToNewRecipe` writes the two files and inserts the `recipe_photo` row.
     Writing the files publishes `PhotoFilesWritten`; if the transaction then rolls back, its
     after-rollback listener deletes the new files, and the sweep (R12) is the backstop. Draft-field
     errors are found before the recipe is created, so in that case no file is written.
- **Rationale**: The owner chose all-or-nothing (spec Clarifications). Writing files first and the
  row second follows ADR-0011. Heavy image work stays out of the transaction, so locks are held only
  for two small file writes and an insert.
- **Alternatives considered**: A separate upload call after saving: not all-or-nothing. Uploading
  to the draft: rejected by the owner.

## R9. Adding, replacing and removing a saved recipe's photo (FR-003 to FR-005)

- **Decision**: `PUT /api/v1/recipes/{id}/photo` (multipart, one `photo` part) and
  `DELETE /api/v1/recipes/{id}/photo`, implemented in the `photo` package.
  - **PUT**: validate and process outside the transaction. Then, in one transaction: lock the
    recipe row with `SELECT … FOR UPDATE` filtered by owner (through a new
    `RecipeService.lockOwnedForPhotoChange`, which throws `RECIPE_NOT_FOUND` like every other owner
    lookup); write the new files; replace the `recipe_photo` row (new photo ID); set the recipe's
    `updated_at` with SQL that leaves `version` untouched (FR-004); publish an internal
    `PhotoFilesReleased` event for the old photo, which a listener deletes **after commit**.
  - **DELETE**: same lock; delete the row if there is one, set `updated_at`, release the files after
    commit. With no photo: 204 and nothing changes (no `updated_at` change).
- **Concurrency (FR-005, spec Clarifications)**: every photo change, visibility change and deletion
  takes the same row lock, so they run one after the other. The change that commits last is the
  recipe's photo; the other's files are released after its own commit. Photo changes never check or
  change the recipe `version`, so an edit open elsewhere is not made outdated. A text edit and a
  photo change can both set `updated_at`; the later one's time wins, which is correct.
- **Deletion race**: the photo change locks the row **before** writing any file, so if a deletion
  committed first the change finds no recipe (404) and writes nothing.
- **Alternatives considered**: `POST` for add and `PUT` for replace: one idempotent "set the photo"
  operation is simpler for the client. Changing photos through the recipe edit endpoint: rejected by
  the owner (spec Clarifications).

## R10. Serving photos and caching (FR-013, FR-015, FR-023)

- **Decision**: `GET /api/v1/photos/{photoId}/{variant}` with `variant` being `display` or
  `thumbnail`. It is open to everyone (new `permitAll` for `GET /api/v1/photos/**`); the service
  uses the signed-in principal when there is one. One query joins `recipe_photo` to `recipe` for
  the owner and visibility. Served when the recipe is `PUBLIC`, or when the caller is its owner;
  otherwise, and for a malformed ID, an unknown variant or a missing file, the answer is the same 404
  `PHOTO_NOT_FOUND`.
- **Headers**: `Content-Type: image/webp`, `Content-Length`, `X-Content-Type-Options: nosniff` (Spring
  Security default) and:
  - public recipe: `Cache-Control: private, max-age=300`;
  - private recipe (owner only): `Cache-Control: private, no-store`.

  `private` keeps every shared cache from storing any photo (FR-023). No `ETag` or `Last-Modified`
  is sent: each photo version has its own address and never changes. Spring Security only adds its
  own no-cache headers when the response has none, so the controller's value stands; an integration
  test checks the headers as sent.
- **Finding during implementation (T053)**: the cache headers were kept as set, but an image request
  that arrived without the `XSRF-TOKEN` cookie got a `Set-Cookie` for it. The SPA CSRF handler
  (`csrf.spa()`) loads the token on every request, and the cookie repository then saves a new one.
  The CSRF token repository is now wrapped by `shared/security/ImageRequestsCsrfTokenRepository`,
  which never saves the token for `GET /api/v1/photos/**`. Those GETs are never CSRF-checked, and the
  SPA still gets the cookie from `GET /api/v1/session`, so nothing else changes.
- **Addresses** (FR-013): the photo ID is a random version-4 UUID (122 random bits), generated anew
  for every upload, so a replaced photo's address stops working and addresses cannot be guessed. The
  access check runs on every request anyway.
- **What is exposed** (FR-015): the response is image bytes only. The original file name is never
  stored; upload time, owner ID and submission are never sent.
- **Alternatives considered**: Serving files as static resources: no access check. Signed,
  expiring URLs: more moving parts; the session cookie already identifies the owner and public photos
  need no identity.

## R11. Removing files after recipe and account deletion (FR-016, FR-017)

- **Decision**:
  - **Recipe deletion**: a `@TransactionalEventListener(phase = AFTER_COMMIT)` on the existing
    `RecipeDeleted` event removes `{root}/{ownerId}/{recipeId}/`.
  - **Account deletion**: `AccountService.delete` publishes a new `AccountDeleted(userId)` event in
    its transaction after the account row is deleted; an after-commit listener in `photo` removes
    `{root}/{userId}/`.
  - Only files and folders matching the storage layout are removed (R12). A failure is logged as
    `PHOTO_FILES_DELETE_FAILED` with the IDs only and never reaches the caller; the sweep retries.
- **Rationale**: The database cascade removes the rows in the deleting transaction; files go only
  after commit (BR-05, BR-06, ADR-0011). Folder-per-owner and folder-per-recipe make both cases a
  single folder removal without reading rows that the cascade already removed.
- **Alternatives considered**: Collecting photo IDs before the delete: needs a "before delete"
  event and a query. Relying on the sweep alone: FR-016 asks for removal after the operation
  completes, and the sweep waits for its grace period.

## R12. Orphan sweep (FR-018, Constitution VI)

- **Decision**: `PhotoSweeper`, scheduled with a fixed delay of 1 hour and an initial delay of
  10 minutes, uses a **1-hour grace period** (constants, not settings; Constitution II). It walks
  `{root}` to depth 3 and considers only names matching the layout (`{uuid}/{uuid}/{uuid}-display.webp`,
  `-thumbnail.webp` or a `.tmp` of those). A file older than the grace period is removed when it is a
  `.tmp`, or when no `recipe_photo` row has that photo ID with that recipe ID and that owner. Empty
  owner and recipe folders older than the grace period are removed. Anything not matching the layout
  is never touched, so a wrongly configured root cannot lose unrelated files. It logs one
  `PHOTO_SWEEP` line with counts. The sweep method takes the current time, so tests call it directly.
- **Rationale**: ADR-0011 and Constitution VI require automatic cleanup for failed after-commit
  removals, interrupted uploads and rolled-back saves. One hour is far longer than any upload.
- **Alternatives considered**: A database table of pending deletions: more state for the same
  result at local scale.

## R13. Upload limits and error mapping (FR-006, FR-008)

- **Decision**:
  - `spring.servlet.multipart.max-file-size: 5MB` (Spring reads `MB` as 1,048,576 bytes, so
    exactly 5 MiB is accepted) and `max-request-size: 6MB` (room for the draft JSON next to a
    photo).
  - `server.tomcat.max-swallow-size: 8MB`, so for slightly too large uploads Tomcat still reads the
    rest of the request and the client receives the 413 problem, not a reset connection. The
    browser checks the size before uploading, so only non-browser clients send more.
  - `ApiExceptionHandler` maps `MaxUploadSizeExceededException` to 413 `PHOTO_TOO_LARGE`.
- **Error codes** (all RFC 9457 problem details with `code`, ADR-0014):

  | Status | Code | When |
  |---|---|---|
  | 413 | `PHOTO_TOO_LARGE` | More than 5 MiB |
  | 415 | `PHOTO_UNSUPPORTED_TYPE` | Declared type or content not JPEG, PNG or WebP; mismatch; animated |
  | 400 | `PHOTO_INVALID_IMAGE` | Corrupted, truncated or undecodable |
  | 400 | `PHOTO_DIMENSIONS_TOO_LARGE` | Over 12,000 px a side or 40 MP |
  | 400 | `VALIDATION_FAILED` | `photo` part missing on `PUT` (field `photo`, `REQUIRED`) |
  | 404 | `PHOTO_NOT_FOUND` | Photo address not available to the caller |
  | 404 | `RECIPE_NOT_FOUND` | Existing: recipe unknown or not the caller's |

  400 matches the project's existing use for request content errors; 413 and 415 are the standard
  statuses for size and media type.

## R14. Bounding image work

- **Decision**: At most **2** photos are decoded and encoded at the same time (a fair semaphore in
  `PhotoProcessor`, a constant). Others wait their turn, for at most **30 s** (a constant); a job
  still waiting then is refused with 503 `PHOTO_PROCESSING_BUSY`, nothing stored, and the client
  offers to try again. Ownership (and, for a draft, that the submission is ready) is checked with a
  read-only lookup before an upload is processed, so only the owner's uploads ever take a slot.
- **Rationale**: Worst-case decode memory is about 160 MB (R3). Two at once keeps the backend
  within a default local JVM heap. Uploads are rare, so a short wait is acceptable, but an unbounded
  wait would let a burst of uploads hold server threads indefinitely.
- **Alternatives considered**: A queue with asynchronous processing: the owner chose a synchronous,
  all-or-nothing save.

## R15. API responses gain an optional `photo` (FR-011, FR-012)

- **Decision**: A new record `recipe.dto.RecipePhoto { thumbnailUrl, displayUrl, width, height }`
  (width and height of the display version, so the client can reserve space). It is `null` when
  there is no photo. Added to `RecipeResponse`, `RecipeSummary` (My Recipes), `PublicRecipeSummary`
  (Explore, Saved, profile lists) and `PublicRecipeResponse`. Every list query adds
  `LEFT JOIN recipe_photo p ON p.recipe_id = r.id`; paging and ordering are unchanged. These are
  additive fields; existing clients ignore them.
- **Rationale**: Cards need only the thumbnail address (FR-011, FR-012). Building the address on
  the server keeps the URL format in one place.

## R16. Logging (FR-021, NFR-SEC-08)

- **Decision**: A `PhotoEventLog` in the style of the other capabilities, with events
  `PHOTO_ADDED`, `PHOTO_REPLACED`, `PHOTO_REMOVED` (recipe ID, owner ID, photo ID),
  `PHOTO_REJECTED` (code and byte size only), `PHOTO_FILES_DELETE_FAILED` (IDs and exception class)
  and `PHOTO_SWEEP` (counts). Never logged: image bytes, metadata, the original file name, recipe
  content.

## R17. Frontend design

- **Decision**:
  - `api/client.ts` gains a multipart send: same CSRF header and error handling, with a `FormData`
    body and no `Content-Type` header (the browser sets the boundary).
  - New `components/photo/`: `PhotoPicker` (labelled file input limited to the three types, checks
    type and size before upload, previews with an object URL, Change and Remove actions),
    `RecipePhotoImage` (display version with `width`/`height` and alt text "Photo of {name}"),
    `PhotoThumbnail` (card image, `alt=""`, lazy loaded, or a placeholder) and `photoMessages.ts`
    (accepted formats, limit text, one message per error code).
  - **Review screen**: `PhotoPicker` below the editor; Save sends multipart when a photo is chosen,
    JSON otherwise. A photo error shows next to the picker and keeps every edit.
  - **Recipe details (owner)**: new `PhotoSection` with Add photo, Replace photo and Remove photo; an
    in-app `RemovePhotoDialog`; uploading and error states announced through a live region.
  - **Cards**: `RecipeCard`, `ExploreCard`, `SavedCard` and profile cards show `PhotoThumbnail` in a
    fixed 4:3 frame (`object-fit: cover`), so cards keep one shape (FR-011).
  - **Public recipe view**: shows `RecipePhotoImage` when the recipe has a photo.
- **Upload progress**: `fetch` reports no upload progress, so the UI shows an indeterminate
  "Uploading photo…" status and disables photo actions and Save until the request finishes.
- **Alternatives considered**: `XMLHttpRequest` for a progress bar: a second request path for
  little benefit at 5 MB on local networks.

## R18. Test fixtures

- **Decision**: Most images are generated in tests with ImageIO and the WebP writer (sizes, alpha,
  noise for realistic file sizes). Byte-level cases are built by a test helper: EXIF with an
  orientation tag and GPS data, a truncated JPEG, a mismatched declaration and a renamed PDF.
  Animated PNG and WebP are small binary files committed under
  `backend/src/test/resources/photo/`, already handled as binary by `.gitattributes`. The e2e tests
  use two small committed JPEGs under `frontend/e2e/fixtures/`.
