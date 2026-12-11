# Feature Specification: Saved Recipes (Bookmarks)

**Feature Branch**: `006-saved-recipes`

**Created**: 2026-12-11

**Status**: Draft

**Input**: User description: "006-saved-recipes: Saved recipes (bookmarks)"

**Traces to**: FR-BMK-01 to FR-BMK-04; FR-PUB-05, FR-PUB-06 (bookmark part, deferred by feature
005); FR-REC-05 (bookmark part); FR-AUTH-17 (bookmark part); FR-NAV-01, FR-NAV-02 (Saved
destination); FR-NAV-03 screen 10; FR-PRF-04 (attribution part); BR-01, BR-02, BR-04, BR-05,
BR-06, BR-10; requirements §2 (`USER` manages bookmarks); NFR-SEC-03, NFR-SEC-04, NFR-SEC-07,
NFR-SEC-08, NFR-SEC-10; NFR-PERF-01, NFR-PERF-02; NFR-A11Y-01; NFR-REL-02; requirements §6.5;
requirements §7 journeys 3, 4, 5 and 6; Constitution principles II, III, IV, VI; ADR-0011,
ADR-0014.

## Scope

**In scope**: saving (bookmarking) another user's public recipe and removing that bookmark; the
Saved screen listing the signed-in user's bookmarked recipes; the Saved destination in the
signed-in navigation; keeping bookmarks a live reference to the original recipe; removing every
bookmark to a recipe when it is made private, deleted, or its owner deletes their account, in the
same all-or-nothing operation (BR-04, BR-05, BR-06); removing a user's own bookmarks when they
delete their account.

**Out of scope for this feature** (delivered by later features):

- Public user profiles (§3.9): the creator's username on Saved cards stays plain text until the
  profile feature links it (FR-PRF-03).
- Recipe photos (§3.5): Saved cards show no thumbnail until the photo feature adds one.
- Admin area (§3.10).

**Never built** (requirements §8): custom recipe collections or folders; save counts, likes,
ratings, reviews or comments; followers or feeds; notifications (including telling a user that a
saved recipe was removed); recipe duplication or remixing (a bookmark is never a copy); AI
recommendations.

## Clarifications

### Session 2026-12-11

- Q: Should people be able to save a recipe straight from its card in Explore, or only from the
  recipe's own page? → A: Only from the recipe's page; Explore cards are unchanged (FR-005).
- Q: Should the Saved screen offer name search and a Veg / Non-veg filter, or just the list? → A:
  Just the list, newest saved first; no search, filter or other sort (FR-006).
- Q: When a signed-out visitor chooses "Log in to save" and logs in, is the recipe saved
  automatically? → A: No; they return to the recipe and choose Save themselves (FR-005).
- Q: Does Remove from Saved happen at once, ask for confirmation, or offer Undo? → A: At once,
  with an in-app message; no confirmation dialog and no Undo (FR-004).

## User Scenarios & Testing *(mandatory)*

Actors: a **signed-in user** (`USER` role) who browses other users' public recipes (feature 005);
a **creator**, the signed-in owner of a public recipe; and an **anonymous visitor**, who is not
signed in.

### User Story 1 - Save a public recipe and find it in Saved (Priority: P1)

A signed-in user finds a recipe they like in Explore, opens it and chooses **Save**. The control
now shows that the recipe is saved. Later they open **Saved** from the main navigation and see the
recipe there, open it and read it in full.

**Why this priority**: Bookmarking is the core of this feature and critical user journey 3
(requirements §7). Everything else depends on bookmarks existing.

**Independent Test**: As user B, open user A's public recipe, save it, open Saved and confirm the
recipe is listed with A's username and opens the recipe; remove it and confirm Saved is empty.

**Acceptance Scenarios**:

1. **Given** a signed-in user on another user's public recipe, **When** they choose Save, **Then**
   the recipe is bookmarked, the control changes to show it is saved (in words, not by colour
   alone), and an in-app message confirms it was added to Saved (FR-BMK-01).
2. **Given** a saved recipe, **When** the user opens Saved, **Then** it is listed with its name,
   Veg or Non-veg in words, total time or "Not specified", and the creator's current username, and
   opening it shows the recipe's public view.
3. **Given** several saved recipes, **When** the user opens Saved, **Then** they are ordered by
   when they were saved, most recent first.
4. **Given** a signed-in user on their own recipe, public or private, **When** the recipe is shown,
   **Then** no Save control is offered (FR-BMK-01: other users' recipes only).
5. **Given** an anonymous visitor on a public recipe, **When** the recipe is shown, **Then** they
   are offered a way to log in to save it; after logging in they return to the same recipe, which
   is not saved until they choose Save.
6. **Given** a user with no saved recipes, **When** they open Saved, **Then** a friendly empty state
   explains how to save recipes from Explore and offers a link to Explore.
7. **Given** more saved recipes than fit on one page, **When** the user reaches the end of the
   list, **Then** more are loaded from the server in the same way as Explore (automatic on mobile
   widths, with an always-available Load more control).

---

### User Story 2 - Remove a saved recipe (Priority: P1)

The user no longer wants a recipe in Saved. They choose **Remove from Saved**, either on the
recipe itself or on its card in Saved, and it disappears from their list. Nobody else's bookmarks
change.

**Why this priority**: Users must control their own collection (FR-BMK-02, last row); without
removal Saved only grows.

**Independent Test**: Users B and C both save A's recipe; B removes it; confirm it is gone from B's
Saved and still in C's, and that the recipe itself is unchanged.

**Acceptance Scenarios**:

1. **Given** a saved recipe's view, **When** the user chooses Remove from Saved, **Then** the
   bookmark is removed, the control shows Save again, and an in-app message confirms it.
2. **Given** a card in Saved, **When** the user chooses its Remove from Saved control, **Then** the
   card disappears from the list, focus moves to a sensible place (the next card, or the empty state
   when none remain), and an in-app message confirms it.
3. **Given** two users who saved the same recipe, **When** one removes their bookmark, **Then** only
   that bookmark is removed; the other user's Saved and the recipe are unchanged (FR-BMK-02).
4. **Given** a removed bookmark, **When** the recipe is still public, **Then** the user can save it
   again later.

---

### User Story 3 - Saved recipes follow the original (Priority: P1)

A creator edits a public recipe that others have saved, or changes their username. The users who
saved it see the updated recipe and the new username in Saved without doing anything.

**Why this priority**: A bookmark being a live reference, never a copy, is the defining rule of
the feature (FR-BMK-02) and critical user journey 4.

**Independent Test**: B saves A's recipe; A edits its name and steps and changes A's username;
confirm B's Saved card and recipe view show the new name, steps and username.

**Acceptance Scenarios**:

1. **Given** a saved recipe, **When** its creator edits it, **Then** the next time the saving user
   opens Saved or the recipe they see the edited content (FR-BMK-02).
2. **Given** a saved recipe, **When** its creator changes their username, **Then** Saved and the
   recipe view show the new username (FR-PRF-04).
3. **Given** a saved recipe, **When** the saving user views it, **Then** they cannot edit, delete or
   change the visibility of it (FR-BMK-04).

---

### User Story 4 - Unavailable recipes leave Saved (Priority: P1)

A creator makes a saved recipe private, deletes it, or deletes their account. The recipe
disappears from the Saved collection of everyone who had saved it, at once.

**Why this priority**: Privacy and deletion must win over bookmarks (FR-PUB-06, BR-04, BR-05,
BR-06, FR-BMK-03); these are critical user journeys 5 and 6.

**Independent Test**: B and C save three of A's recipes; A makes one private, deletes another and
then deletes A's account; after each step confirm the affected recipe is absent from B's and C's
Saved, its bookmarks no longer exist, and making the private one public again does not bring its
bookmarks back.

**Acceptance Scenarios**:

1. **Given** a recipe saved by other users, **When** its creator makes it private and confirms,
   **Then** every bookmark to it is removed in the same all-or-nothing operation; it no longer
   appears in anyone's Saved (FR-PUB-06, BR-04).
2. **Given** a recipe whose bookmarks were removed because it was made private, **When** it is made
   public again, **Then** the bookmarks do not return; users must save it again.
3. **Given** a recipe saved by other users, **When** its creator deletes it, **Then** the recipe and
   every bookmark to it are removed in the same all-or-nothing operation (BR-05).
4. **Given** a creator whose recipes are saved by others, **When** the creator deletes their
   account, **Then** every bookmark to their recipes is removed in the same all-or-nothing operation
   as the rest of the account (BR-06, FR-AUTH-17).
5. **Given** a user with saved recipes, **When** they delete their own account, **Then** all of
   their bookmarks are removed with it, and the saved recipes themselves are unchanged.
6. **Given** a recipe that was in the user's already loaded Saved list, **When** it has since become
   unavailable and the user opens it, **Then** they are told it is no longer available and are
   offered a way back to Saved (FR-BMK-03).
7. **Given** any moment, **When** a user's Saved list is loaded, **Then** it never contains a
   private or deleted recipe (FR-BMK-03).

---

### Edge Cases

- **Save pressed twice, or in two tabs**: saving a recipe that is already saved succeeds without
  creating a second bookmark; removing a bookmark that no longer exists succeeds without changing
  anything.
- **Save at the same moment the creator makes the recipe private or deletes it**: either the save
  is refused as "no longer available", or it succeeds and the bookmark is then removed with the
  privacy change or deletion; a bookmark to a private or deleted recipe never remains.
- **Saving a private, deleted or non-existent recipe, or one's own recipe** (for example through a
  crafted request): refused without creating a bookmark; a recipe the user cannot see is answered
  as "not found" without revealing whether it exists.
- **Saving after the session ended**: refused as signed out; nothing is saved.
- **Recipe made private while open in another user's tab**: their next Save is answered as "no
  longer available", and the recipe is no longer shown. A Remove succeeds, because the bookmark is
  already gone.
- **Removing the last card on a page of Saved**: the list stays consistent; no recipe is repeated or
  skipped when more are loaded.
- **Many saved recipes**: there is no limit on how many recipes a user can save; the list is paged
  on the server.
- **Saved times identical**: ordered by a stable tie-break so paging never repeats or skips a recipe.
- **Administrator**: has no access to anyone's Saved collection and gains no access to private
  recipes through bookmarks (NFR-SEC-10).
- **Long names and usernames**: wrap on small screens without hiding text or causing horizontal
  scrolling.
- **Network failure while saving or removing**: a friendly error is shown, the control keeps its
  previous state, and the user can try again.

## Requirements *(mandatory)*

### Functional Requirements

**Bookmarking**

- **FR-001** (FR-BMK-01, BR-10): A signed-in user MUST be able to save a public recipe owned by
  another user. Saving MUST be refused, without creating a bookmark, for the user's own recipes and
  for recipes that are private, deleted or do not exist; recipes the user cannot see MUST be
  answered as "not found". All checks MUST happen on the server.
- **FR-002** (FR-BMK-02): A bookmark MUST be a reference to the original recipe, never a copy of its
  content. Each user MUST have at most one bookmark per recipe; saving an already saved recipe MUST
  succeed without creating another.
- **FR-003** (FR-BMK-02, BR-01): A bookmark MUST be tied to the saving user by their immutable
  internal identifier, and to the recipe by its stable identifier, and MUST record when it was
  saved.
- **FR-004** (FR-BMK-02): A signed-in user MUST be able to remove their own bookmark, from the
  recipe's view and from its card in Saved. Removal MUST happen at once, without a confirmation
  dialog or Undo, and MUST be confirmed by an in-app message. Removing MUST affect only that bookmark; removing a
  bookmark that does not exist MUST succeed without changing anything. A user MUST NOT be able to
  see or remove another user's bookmarks.
- **FR-005** (FR-BMK-01): The public view of another user's recipe MUST show signed-in users whether
  they have saved it and offer Save or Remove from Saved accordingly, in words and not by colour
  alone. The owner MUST NOT be offered Save on their own recipe. Anonymous visitors MUST be offered
  a way to log in to save, which returns them to the same recipe after logging in without saving
  it; they then choose Save themselves. Explore cards
  MUST NOT gain a save control or saved indicator.

**Saved collection**

- **FR-006** (FR-NAV-03 screen 10, FR-BMK-03): A signed-in user MUST be able to open a Saved screen
  listing the recipes they have saved, ordered by saved time, most recent first, with a stable
  tie-break. No search, filter or other sort is offered. It MUST only ever list recipes that are currently public; private and deleted recipes
  MUST never appear.
- **FR-007** (FR-BMK-02, FR-PRF-04): Each Saved card MUST show the recipe's current name,
  classification in words, total time or "Not specified", and the creator's current username, and
  MUST open the recipe's public view.
- **FR-008** (NFR-PERF-01, NFR-PERF-02): Ordering and paging of Saved MUST happen on the server; the
  screen MUST never load the whole collection. More recipes MUST load automatically at the end of
  the list on mobile widths, with an always-available Load more control that works with keyboard and
  assistive technology, as in Explore.
- **FR-009** (§6.5): Saved MUST show distinct states for loading, no saved recipes (with a link to
  Explore), the end of the list, and errors.
- **FR-010** (FR-BMK-03): Opening a recipe from Saved that is no longer available MUST show a
  friendly "no longer available" message with a way back to Saved.

**Removal with privacy changes and deletion**

- **FR-011** (FR-PUB-06, BR-04): Making a recipe private MUST remove every bookmark to it in the
  same all-or-nothing operation as the visibility change. Making it public again MUST NOT restore
  them. The FR-PUB-05 confirmation wording is unchanged.
- **FR-012** (FR-REC-05, BR-05): Deleting a recipe MUST remove every bookmark to it in the same
  all-or-nothing operation as the deletion. The FR-REC-05 confirmation wording is unchanged.
- **FR-013** (FR-AUTH-17, BR-06): Deleting an account MUST remove, in the same all-or-nothing
  operation as the rest of the account, every bookmark the user made and every bookmark other users
  made to the user's recipes.
- **FR-014** (BR-04, FR-BMK-03): A bookmark to a private or deleted recipe MUST never exist after any
  operation completes, including when a save and a privacy change or deletion happen at the same
  time, and regardless of which screen or path made the change.

**Authorization, errors and logging**

- **FR-015** (BR-10, NFR-SEC-03, NFR-SEC-10, FR-BMK-04): Every bookmark operation and the Saved
  screen MUST require a signed-in user and act only on that user's own bookmarks. Bookmarking MUST
  grant no right to edit, delete or change the visibility of the recipe. Administrators MUST have no
  access to other users' Saved collections.
- **FR-016** (NFR-SEC-04, ADR-0014): All input, including recipe identifiers and paging parameters,
  MUST be validated on the server. Errors MUST use the project's standard error format with a stable
  error code per failure (for example recipe not found, cannot save own recipe, invalid paging).
- **FR-017** (NFR-SEC-07, NFR-SEC-08): Recipe content MUST NOT be written to logs. Saving and
  removing MUST be logged with the recipe identifier, the internal user identifier, the action and
  the outcome. Bulk removal on a privacy change MUST be logged with the recipe identifier and the
  number of bookmarks removed. Removal on recipe deletion or account deletion is covered by the
  existing recipe-deleted and account-deleted log entries; no separate count is logged.

**Screens and navigation**

- **FR-018** (FR-NAV-01, FR-NAV-02, FR-NAV-03 screen 10): Saved MUST be added as a destination of
  the signed-in navigation, after Explore, following the FR-NAV-01 pattern on mobile widths.
- **FR-019** (§6.5, NFR-A11Y-01): The Saved screen and the Save / Remove controls MUST use the Warm
  Cookbook design, in-app messages instead of browser alert dialogs, and work on mobile and desktop
  widths. They MUST meet WCAG 2.2 AA: labelled controls whose accessible name includes the recipe
  name where several appear together, saved state conveyed in words and exposed to assistive
  technology, changes announced, keyboard access and visible focus, touch targets of at least 44 CSS
  px, and no information by colour alone.
- **FR-020** (NFR-REL-02): While a save or remove is in progress its control MUST be disabled to
  prevent duplicate requests.

### Key Entities

- **Bookmark** (new): a signed-in user's reference to another user's public recipe — the saving
  user (internal identifier), the recipe (stable identifier) and the saved time. At most one per
  user and recipe. Holds no recipe content. Exists only while the recipe is public and both the
  recipe and the saving user exist.
- **Recipe** (existing, features 003 to 005): unchanged; its visibility change, deletion and its
  owner's account deletion now also remove its bookmarks.
- **Saved collection**: a user's bookmarks shown with each recipe's current public view, newest
  saved first. Derived; not stored.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A signed-in user can save a recipe from its view in one action and see it in Saved
  within 5 seconds.
- **SC-002**: On a local machine with 1,000 bookmarks for one user among 100,000 bookmarks in total,
  each Saved page appears within 1 second of the request in 95% of runs.
- **SC-003**: In automated tests, immediately after a saved recipe is made private, deleted, or its
  creator's account is deleted, 0 bookmarks to it remain and it appears in no user's Saved list.
- **SC-004**: In automated tests that run saves concurrently with making the same recipe private or
  deleting it, 0 bookmarks to a private or deleted recipe remain afterwards.
- **SC-005**: In automated tests, no request can save one's own, a private or a missing recipe,
  create a duplicate bookmark, or read or remove another user's bookmark.
- **SC-006**: Automated end-to-end tests pass for critical journeys 3, 4, 5 and 6: bookmark a public
  recipe from another account, see an edit to the original reflected, see the bookmark disappear
  when the original is made private, and confirm bookmarks are removed when the recipe is deleted.
- **SC-007**: A search of all log output produced by the full automated test suite finds zero
  occurrences of any test recipe name.
- **SC-008**: Automated accessibility checks report zero WCAG 2.2 AA violations on the Saved screen
  (with recipes and empty) and on a recipe view with the Save control, and each task in User Stories
  1 and 2 can be completed using only the keyboard.

## Assumptions

- **Own recipes cannot be saved**: FR-BMK-01 says "public recipes owned by other users"; owners
  already have their recipes in My Recipes.
- **Where to save** (confirmed by the owner on 2026-12-11): Save and Remove from Saved are on the recipe's view (and Remove also on Saved
  cards). Explore cards get no save control or saved indicator, to keep cards simple; no
  requirement asks for one.
- **No confirmation for removing a bookmark** (confirmed by the owner on 2026-12-11): it is easily undone by saving again while the recipe
  is public, so it happens at once with an in-app message.
- **Saved order and tools** (confirmed by the owner on 2026-12-11): newest saved first only. No search, filter or other sort is added to
  Saved, because no requirement asks for them; they can be added later if requested.
- **Paging**: Saved pages like Explore (20 per page, automatic loading on mobile, Load more
  control).
- **Removed bookmarks are not restored**: a recipe made private and public again starts with no
  bookmarks; restoring them would need bookmarks to a private recipe to be kept, which BR-04
  forbids.
- **No notification** when a saved recipe is removed from Saved by its creator's action; notifications
  are excluded (requirements §8). The recipe simply no longer appears.
- **Save counts are not shown** to creators or anyone else; they would be a social metric akin to
  likes (requirements §8).
- **Anonymous save** (confirmed by the owner on 2026-12-11): logging in from the recipe returns the visitor to it; the recipe is not saved
  automatically, so nothing is changed without an explicit action.
- **No limit** on the number of saved recipes; paging keeps the screen fast.
- **Bulk-removal logging** (amended at plan time and approved by the owner on 2026-12-11): only
  make-private logs a bookmark count; deletions remove bookmarks by database cascade and are covered
  by the existing deletion log entries (FR-017, plan "Owner decisions" item 2).
- **Account deletion warning**: the existing warning that deletion is permanent stays as is; no
  requirement asks it to list bookmarks.
