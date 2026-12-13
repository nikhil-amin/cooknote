# Feature Specification: Recipe Photos

**Feature Branch**: `008-recipe-photos`

**Created**: 2026-12-13

**Status**: Draft

**Input**: User description: "Recipe photos: one optional finished-dish photo per recipe (FR-PHO-01 to FR-PHO-06)"

**Traces to**: FR-PHO-01 to FR-PHO-06; FR-AI-16 step 7 (deferred by feature 003); FR-REC-05 (photo
part, worded by feature 004); FR-AUTH-17 (photo part); FR-REC-03; FR-PUB-04, FR-PUB-06; FR-BMK-02;
BR-05, BR-06, BR-10; requirements §5 (Photo: at most one), §6.5 (natural food photography, photo
upload errors), §9 (local photo storage); NFR-SEC-03, NFR-SEC-04, NFR-SEC-07, NFR-SEC-08,
NFR-SEC-10; NFR-PERF-01; NFR-A11Y-01; Constitution principles II, III, IV, VI; ADR-0004, ADR-0011,
ADR-0014. Resolves open decision OD-08 (thumbnail sizes and output format).

## Scope

**In scope**: adding one optional finished-dish photo while reviewing a draft; adding, replacing and
removing the photo of a saved recipe; server-side validation of every uploaded file; showing the
photo on recipe details (owner view and public view) and a thumbnail on every recipe card (My
Recipes, Explore, Saved, public profiles); keeping photos exactly as private as their recipe;
removing photo files when a photo is replaced or removed, when its recipe is deleted and when its
owner's account is deleted, with automatic clean-up of any file left behind.

**Out of scope for this feature** (delivered by later features):

- Admin area (§3.10): administrators get no photo view or photo actions here.
- Production photo storage (requirements §9): photos stay on local storage.

**Never built** (requirements §8): more than one photo per recipe; photo galleries or step photos;
image-based AI recipe extraction (a photo is never sent to the analyzer and never changes the draft);
profile-picture uploads; photo captions, filters, cropping or editing tools; likes, comments or
reporting of photos.

## Clarifications

### Session 2026-12-13

- Q: When is a photo chosen during draft review stored, and what happens if the server rejects it?
  → A: It is stored only together with saving the recipe, as one all-or-nothing step. If the photo
  is rejected, nothing is saved; the review screen keeps the edits and the creator picks another
  file or removes the photo and saves again (FR-002).
- Q: OD-08 — thumbnail sizes and output format? → A: Every upload is re-encoded to WebP in two
  versions: a card thumbnail at most 400 px and a display version at most 1600 px, each on its
  longest side and never enlarged. The uploaded file itself is not kept (FR-010).
- Q: May browsers keep a copy of a public recipe's photo, or must every view check with the server?
  → A: Each photo version has its own address; public photos may be kept by the browser for at most
  5 minutes; private photos are never kept (FR-023).
- Q: When a creator changes a photo in two tabs at once, should the later change win or be refused?
  → A: The later change wins by design; each change replaces the photo whole and the other change's
  files are removed. Photo changes are not checked against an earlier view (FR-005).
- Q: Where does a creator add, replace or remove the photo of a saved recipe? → A: On the recipe's
  details page (owner view), each action taking effect immediately; the edit page has no photo
  controls (FR-003).

## User Scenarios & Testing *(mandatory)*

Actors: a **creator**, the signed-in owner of a draft or recipe; a **signed-in user** browsing other
users' public recipes; an **anonymous visitor**, who is not signed in.

### User Story 1 - Add a photo while reviewing a draft (Priority: P1)

A creator has an analysed draft open for review. After checking the name, ingredients and steps,
they choose a photo of the finished dish from their device, see a preview of it in the review
screen, and save. The new recipe has that photo.

**Why this priority**: FR-AI-16 step 7 places photo upload in the review workflow; it is the
primary way a recipe gets its photo (FR-PHO-04).

**Independent Test**: Create a recipe through analysis, choose a valid JPEG during review, save, and
confirm the recipe details show the photo and the My Recipes card shows its thumbnail. Repeat
without choosing a photo and confirm the recipe saves normally with no photo.

**Acceptance Scenarios**:

1. **Given** a draft under review, **When** the creator chooses a JPEG, PNG or WebP file of at most
   5 MB, **Then** a preview of it is shown in the review screen with actions to choose a different
   photo or to remove it (FR-PHO-01, FR-PHO-02).
2. **Given** a draft with a chosen photo, **When** the creator saves, **Then** the recipe is saved
   with that photo as its finished-dish photo (FR-PHO-04).
3. **Given** a draft with no chosen photo, **When** the creator saves, **Then** the recipe is saved
   without a photo; a photo is never required (FR-AI-13, FR-PHO-01).
4. **Given** a draft under review, **When** the creator chooses a file that is obviously too large or
   of the wrong type, **Then** they are told at once which limit was broken and the file is not
   attached; the draft and its edits are unaffected (FR-PHO-02).
5. **Given** a draft with a chosen photo, **When** the creator saves and the server rejects the photo
   (for example its content is not a valid image), **Then** nothing is saved — no recipe and no photo
   — the review screen keeps every edit, and the creator sees why the photo was rejected and can
   choose another file or remove the photo and save again (FR-PHO-03).
6. **Given** a draft, **When** the creator chooses a photo, **Then** the draft's name, ingredients,
   steps and other content are unchanged; the photo is never analysed (requirements §8).
7. **Given** a draft with a chosen photo, **When** the creator leaves the review screen without
   saving, **Then** the photo is discarded with the other unsaved edits; nothing of it is stored.

---

### User Story 2 - Add, replace or remove the photo of a saved recipe (Priority: P1)

A creator opens one of their recipes. If it has no photo, they add one; if it has one, they replace
it with a better shot or remove it. The change shows straight away, everywhere the recipe appears.

**Why this priority**: FR-PHO-04 requires replace and remove "later"; it is also the only way to give
a photo to recipes saved before this feature.

**Independent Test**: Open a recipe without a photo, add one, and confirm it appears on details and
card; replace it and confirm the new photo is shown everywhere and the old one can no longer be
fetched; remove it and confirm details and card fall back to the no-photo look.

**Acceptance Scenarios**:

1. **Given** the creator's recipe without a photo, **When** they add a valid photo from the recipe's
   owner view, **Then** it becomes the recipe's photo and its thumbnail appears on the recipe's cards
   (FR-PHO-04, FR-PHO-05).
2. **Given** the creator's recipe with a photo, **When** they replace it with a valid photo, **Then**
   the new photo is shown on details and cards, and the old photo is no longer available to anyone
   (FR-PHO-01).
3. **Given** the creator's recipe with a photo, **When** they choose Remove photo and confirm,
   **Then** the recipe has no photo and every view shows the no-photo look.
4. **Given** an invalid file chosen for add or replace, **When** the server rejects it, **Then** the
   creator sees which limit was broken and the existing photo, if any, stays unchanged.
5. **Given** a public recipe, **When** its creator adds, replaces or removes its photo, **Then**
   Explore, the public view, the creator's profile and other users' Saved cards show the change at
   their next load (FR-REC-03, FR-BMK-02).
6. **Given** a recipe open for text editing in another tab, **When** the creator changes its photo,
   **Then** that edit can still be saved; a photo change does not make it outdated.

---

### User Story 3 - See photos when browsing and reading recipes (Priority: P1)

Anyone browsing recipes sees each dish at a glance: cards in My Recipes, Explore, Saved and public
profiles show a small thumbnail, and recipe details show the photo larger. Recipes without a photo
look tidy too.

**Why this priority**: The photo only has value where people see it (FR-PHO-05, §6.5 "natural food
photography"); thumbnails keep lists fast on mobile.

**Independent Test**: With one public recipe with a photo and one without, check each card list and
both detail views (owner and public, signed out) and confirm thumbnails, full photo and the no-photo
look; confirm the cards load thumbnails, not full photos.

**Acceptance Scenarios**:

1. **Given** a recipe with a photo, **When** it appears on any recipe card (My Recipes, Explore,
   Saved, public profile), **Then** the card shows its thumbnail, not the full photo (FR-PHO-05).
2. **Given** a recipe with a photo, **When** its details are opened by the owner, or its public view
   by anyone allowed to see it, **Then** the photo is shown at a size suited to the screen.
3. **Given** a recipe without a photo, **When** it is shown on a card or on details, **Then** a
   neutral placeholder in the Warm Cookbook style keeps cards a consistent shape, without suggesting
   an error.
4. **Given** a screen-reader user, **When** they reach a photo, **Then** it is described with the
   recipe's name (for example "Photo of Paneer Masala"); on cards, where the name is already read,
   the thumbnail is not announced a second time.

---

### User Story 4 - Photos stay as private as their recipe (Priority: P1)

A creator's private recipe has a photo. Nobody else can see that photo — not through Explore, not
through a profile, not by guessing or reusing its address. When the creator publishes the recipe,
the photo becomes visible with it; when they make it private again, the photo disappears with it.

**Why this priority**: A photo that outlived its recipe's privacy would break FR-PUB-06 and
NFR-SEC-10; privacy wins over the photo.

**Independent Test**: As A, add a photo to a private recipe and note the photo's address. As B and
signed out, fetch the photo and thumbnail and confirm both are refused in the same way as a photo
that does not exist. Publish the recipe and confirm both load; make it private and confirm both are
refused again.

**Acceptance Scenarios**:

1. **Given** a private recipe with a photo, **When** anyone other than its owner requests the photo
   or its thumbnail, by any address, **Then** the request is refused exactly as for a photo that does
   not exist (FR-PUB-06, NFR-SEC-10).
2. **Given** a public recipe with a photo, **When** anyone, signed in or not, views it, **Then** the
   photo and thumbnail are shown (FR-PUB-04).
3. **Given** a public recipe whose photo a visitor has already loaded, **When** the creator makes the
   recipe private, **Then** any later request for that photo that reaches the server is refused, and
   the visitor's browser keeps its own copy for at most 5 minutes after it was loaded (FR-023).
4. **Given** a replaced or removed photo, **When** anyone, including the owner, requests its old
   address, **Then** the request is refused.

---

### User Story 5 - Photos are removed with their recipe or account (Priority: P2)

A creator deletes a recipe that has a photo, or deletes their whole account. The photos go with
them; nothing of them remains to be fetched, and no stray files pile up.

**Why this priority**: FR-PHO-06, FR-AUTH-17 and BR-05/BR-06 require it; the delete confirmation
already promises the photo will be deleted (FR-REC-05).

**Independent Test**: Delete a recipe with a photo and confirm its photo and thumbnail can no longer
be fetched and their stored files are gone; delete an account with several photos and confirm the
same for all of them. Simulate a failed file removal and confirm the recipe stays deleted and the
file is cleaned up later automatically.

**Acceptance Scenarios**:

1. **Given** a recipe with a photo, **When** its owner deletes the recipe, **Then** the photo and
   its thumbnail are no longer available and their stored files are removed (FR-PHO-06, BR-05).
2. **Given** a user with photos on several recipes, **When** they delete their account, **Then** all
   of their photos and thumbnails are no longer available and their stored files are removed
   (FR-AUTH-17, BR-06).
3. **Given** a recipe deletion, account deletion, replacement or removal, **When** removing a stored
   file fails, **Then** the recipe or account deletion or the photo change still stands, and the
   leftover file is removed later by an automatic clean-up (BR-05).
4. **Given** a file that was stored but whose upload did not complete (for example the server stopped
   mid-request), **When** the automatic clean-up runs after a grace period, **Then** the file is
   removed.

---

### Edge Cases

- **Exactly 5 MB**: accepted; one byte more is rejected (FR-PHO-02). The size limit applies to the
  uploaded file as sent.
- **Renamed file**: a file whose name or declared type says JPEG but whose content is not a JPEG, PNG
  or WebP image (for example a renamed PDF or script) is rejected (FR-PHO-03).
- **Declared type and content disagree** (a real PNG declared as JPEG): rejected, with the same
  message as any other unsupported file (FR-PHO-03).
- **Corrupted or truncated image**: rejected; no partial photo is stored.
- **Unsupported formats** such as HEIC, GIF, SVG, BMP or TIFF: rejected with a message listing the
  accepted formats. SVG is never accepted because it can carry scripts.
- **Animated PNG or WebP**: rejected as unsupported; only still images are accepted.
- **Extremely large pixel dimensions** in a small file (a "decompression bomb"): rejected before the
  image is fully processed, with a message that the image's dimensions are too large.
- **Very small images**: accepted; they are never enlarged beyond their own size.
- **Phone photos taken sideways**: shown the right way up, following the orientation recorded by the
  camera.
- **Location and camera data** inside a photo (for example GPS coordinates): never served to anyone;
  served photos and thumbnails carry no embedded metadata.
- **Two photo changes at the same time** (two tabs): each is a whole replacement; the one completed
  last is the recipe's photo, and the other's files are removed. The recipe never ends with two
  photos or a photo whose files are missing.
- **Photo change while the recipe is being deleted**: the deletion wins; no photo file of the deleted
  recipe remains after clean-up.
- **Photo change while the recipe is being made private**: the photo follows the recipe's visibility
  at the moment of each request.
- **Upload interrupted by a network failure**: the creator sees a friendly error with a way to try
  again; the existing photo, if any, is unchanged. During draft review nothing is saved and the edits
  stay on screen, so saving again is safe and never creates two recipes (NFR-REL-02).
- **Transparent PNG or WebP**: transparency is kept in both WebP versions.
- **Slow uploads**: the creator sees that the upload is in progress and cannot start a second upload
  for the same recipe from the same screen until it finishes (NFR-REL-02 by analogy).
- **Someone else's recipe**: add, replace and remove are refused for anyone but the owner, including
  signed-in users who saved it (FR-BMK-04, BR-10).
- **Recipes saved before this feature**: have no photo; their owners can add one (User Story 2).

## Requirements *(mandatory)*

### Functional Requirements

**Adding and changing the photo**

- **FR-001** (FR-PHO-01, requirements §5): A recipe MUST have at most one photo at any time. A photo
  MUST be optional; a recipe without one is complete.
- **FR-002** (FR-PHO-04, FR-AI-16 step 7): While reviewing a draft, the creator MUST be able to
  choose one photo, see a preview, choose a different one or remove it, and save the recipe with or
  without it. The photo MUST be uploaded separately from the recipe text that was analysed and MUST
  never be sent to the analyzer or change the draft (FR-PHO-01). A photo chosen during review MUST be
  stored only together with saving the recipe, as one all-or-nothing operation: if the photo is
  rejected or cannot be stored, no recipe is saved, the submission stays ready for review, and the
  screen keeps the creator's edits. Nothing of a photo chosen in a review that is never saved is
  kept.
- **FR-003** (FR-PHO-04, FR-REC-03): The owner of a saved recipe MUST be able to add a photo when it
  has none, replace its photo with another, and remove its photo after a confirmation, from the
  recipe's details page (owner view); the recipe edit page MUST NOT offer photo controls. Each
  action takes effect on its own, immediately, and is visible to everyone
  who can see the recipe at their next load.
- **FR-004** (FR-REC-03): A photo change MUST update the recipe's last-updated time, so that "recently
  updated" in My Recipes reflects it, and MUST NOT make an edit already open elsewhere outdated.
- **FR-005**: When a photo is replaced or removed, the previous photo and its thumbnail MUST stop
  being available immediately and their stored files MUST be removed. Simultaneous photo changes to
  the same recipe MUST be applied one after the other, never interleaved: the change completed last
  is the recipe's photo, by design, and no change is refused as out of date. The recipe MUST never
  end with more than one photo or with a photo whose files are missing.

**Validation**

- **FR-006** (FR-PHO-02): The server MUST accept only JPEG, PNG and WebP still images of at most
  5 MB (5 × 1024 × 1024 bytes).
- **FR-007** (FR-PHO-03, Constitution IV): The server MUST check both the declared type and the
  file's actual content, and MUST reject a file whose content is not a valid image of an accepted
  format, whose content does not match its declared type, that is corrupted or truncated, that is
  animated, or whose pixel dimensions exceed a safe maximum set at planning. Validation MUST NOT rely
  on the file name or on checks in the browser.
- **FR-008** (FR-PHO-03, ADR-0014): Each rejection MUST use the project's standard error format with
  a stable error code per reason (for example too large, unsupported type, invalid image, dimensions
  too large), and the creator MUST see a friendly message that says what was wrong and what is
  accepted. The browser MAY check type and size before uploading to save time, but the server's
  check decides.
- **FR-009** (NFR-SEC-08, privacy): Photos and thumbnails MUST be served without any metadata embedded
  in the uploaded file (including location and camera details), and MUST be shown upright according
  to the orientation recorded in the file.

**Thumbnails and display**

- **FR-010** (FR-PHO-05, OD-08): For every accepted upload the system MUST produce two WebP versions:
  a **thumbnail** at most 400 px and a **display version** at most 1600 px, each measured on the
  longest side, keeping the aspect ratio and never enlarging a smaller image. Recipe cards MUST use
  the thumbnail; recipe details and the public view MUST use the display version. The uploaded file
  itself MUST NOT be kept once both versions are stored.
- **FR-011** (FR-PHO-05, §6.5): Cards in My Recipes, Explore, Saved and public profiles MUST show the
  recipe's thumbnail when it has a photo and a consistent placeholder when it has none. Recipe
  details (owner view) and the public view MUST show the photo when there is one. Cards MUST keep a
  consistent shape whether or not a photo is present.
- **FR-012** (NFR-PERF-01): Showing photos MUST NOT change how lists are paged or ordered, and
  loading a list page MUST NOT require loading full-size photos.

**Privacy and authorization**

- **FR-013** (FR-PUB-06, NFR-SEC-10, BR-10): A photo and its thumbnail MUST be available only to those
  who may see the recipe at the moment of the request: the owner always; anyone else only while the
  recipe is public. Requests by anyone else MUST be refused in the same way as for a photo that does
  not exist, without revealing that the recipe or photo exists. Photo addresses MUST NOT be guessable
  from other data and MUST NOT by themselves grant access.
- **FR-023** (FR-PUB-06, NFR-SEC-10, FR-PHO-05): Each stored version of a photo MUST have its own
  address, so a replaced photo is never shown in place of its successor. Photos of a public recipe
  MAY be kept by browsers for at most 5 minutes; photos of a private recipe, served to their owner,
  MUST NOT be kept by browsers. No shared cache (between different users) may keep any photo.
- **FR-014** (NFR-SEC-03, FR-BMK-04, BR-10): Only the recipe's owner MUST be able to add, replace or
  remove its photo; all checks MUST happen on the server.
- **FR-015** (FR-PUB-04, NFR-SEC-10): Public views of a photo MUST NOT reveal the owner's internal
  identifier, the original file name, the upload time or the submission.

**Deletion and clean-up**

- **FR-016** (FR-PHO-06, BR-05, ADR-0011): Deleting a recipe MUST delete its photo record in the same
  all-or-nothing operation as the recipe; its stored files MUST be removed after that operation
  completes. A failed file removal MUST NOT restore or block the deletion.
- **FR-017** (FR-AUTH-17, BR-06, ADR-0011): Deleting an account MUST delete the photo records of all
  of the user's recipes in the same all-or-nothing operation as the account; their stored files MUST
  be removed after it completes, as in FR-016.
- **FR-018** (BR-05, Constitution VI, ADR-0011): An automatic clean-up MUST periodically remove stored
  photo files that no recipe refers to, after a grace period long enough not to touch uploads in
  progress. Files still referred to MUST never be removed.
- **FR-019** (FR-REC-05): The existing recipe delete confirmation already states that the photo will
  be deleted; its wording is unchanged.

**Errors, logging, design and accessibility**

- **FR-020** (§6.5): The review screen and the recipe's owner view MUST show distinct states for
  uploading, upload rejected (with the reason), network or server failure (with a way to try again),
  and photo removed. No browser alert dialogs are used; the remove confirmation is an in-app dialog.
- **FR-021** (NFR-SEC-07, NFR-SEC-08): Logs MUST NOT contain photo content, file contents or embedded
  metadata. Rejections MAY be logged with the reason and size only.
- **FR-022** (NFR-A11Y-01, §6.5): The photo controls and displays MUST use the Warm Cookbook design,
  work on mobile and desktop widths, and meet WCAG 2.2 AA: the file chooser has a visible label and
  states the accepted formats and size limit; upload progress and errors are announced to assistive
  technology; photos on details have a text alternative naming the recipe; thumbnails on cards are not
  announced again where the recipe name is already read; keyboard access and visible focus; touch
  targets of at least 44 CSS px; no information by colour alone.

### Key Entities

- **Recipe photo**: the single finished-dish photo of one recipe — belongs to exactly one recipe and,
  through it, to the recipe's owner; has a display version and a thumbnail; has an unguessable
  identity used in its address; records the display version's pixel dimensions (the format is always
  WebP, and byte sizes are not kept). Created by upload, replaced
  as a whole, removed by the owner or with its recipe or account. Visible exactly when its recipe is.
- **Stored photo file**: the stored image data for a photo's two WebP versions (thumbnail and
  display), kept on local storage (requirements §9); the uploaded original is not kept. Written before the photo record is saved and removed after the record is gone;
  any file with no record is removed by the clean-up.
- **Recipe** (existing, features 003 to 005): gains an optional photo; its owner, visibility and
  deletion decide who can see the photo and when it is removed.
- **User account** (existing, feature 002): its deletion now also removes its recipes' photos.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A creator can add a photo to a draft or to a saved recipe in under 30 seconds and with
  no more than three actions after choosing the file.
- **SC-002**: On a local machine, a valid 5 MB photo is accepted, processed and visible on the recipe
  within 5 seconds of the upload finishing in 95% of runs.
- **SC-003**: A list page of 20 cards with photos loads no full-size photos, and the thumbnails for a
  page together weigh at most one tenth of the full photos they represent.
- **SC-004**: In automated tests, 100% of rejected files — oversize, wrong type, mismatched declared
  type, renamed non-images, corrupted, animated and oversized-dimension images — are refused with the
  matching error code and leave no photo attached and no file stored after clean-up.
- **SC-005**: In automated tests, a private recipe's photo and thumbnail are refused to every other
  user and to anonymous visitors, before and after publishing and making private again, and the
  refusal cannot be told apart from that for a photo that never existed. Public photo responses allow
  browser caching of at most 5 minutes and private photo responses allow none.
- **SC-006**: In automated tests, after a recipe or account is deleted, or a photo is replaced or
  removed, none of the affected photos or thumbnails can be fetched, and after the clean-up runs no
  file without a recipe remains.
- **SC-007**: In automated tests, no served photo or thumbnail contains location or camera metadata
  present in the uploaded file.
- **SC-008**: Automated accessibility checks report zero WCAG 2.2 AA violations on the review screen
  with and without a photo, the recipe owner view with and without a photo, and a card list with
  photos; adding, replacing and removing a photo can be done using only the keyboard.

## Assumptions

- **Photo change counts as an update**: unlike a visibility change (feature 005), a new or removed
  photo changes what readers see of the recipe's content, so it updates the last-updated time.
- **No caption or user-written description**: the text alternative is generated from the recipe name;
  no requirement asks for captions.
- **Accepted file content**: only still JPEG, PNG and WebP; HEIC (common on iPhones) is not accepted,
  as FR-PHO-02 lists the formats exactly; most phones offer JPEG when sharing to a browser.
- **No minimum image size**: small photos are accepted and never enlarged.
- **No upload quota or rate limit** beyond the 5 MB per-file limit and one photo per recipe: no
  requirement asks for one, and the number of photos per user is bounded by their recipes.
- **Grace period for clean-up**: long enough (for example at least one hour) that an upload in
  progress is never cleaned up; the exact value and run interval are chosen at planning.
- **Storage**: local storage behind an abstraction, as ADR-0004 and requirements §9 already decide;
  no new ADR is expected for storage itself.
- **Administrators**: get no photo access here; the admin area (FR-ADM-06) never edits recipes,
  including photos.
- **Draft photos and admin retry**: a photo belongs to the creator's review only; an admin retry of a
  failed submission (later feature) never adds a photo.
