# Feature Specification: Recipe Management

**Feature Branch**: `004-recipe-management`

**Created**: 2026-12-10

**Status**: Draft

**Input**: User description: "Feature 004: recipe management (requirements §3.4 FR-REC-01..FR-REC-05).
A signed-in user sees their own saved recipes in My Recipes, searches them by name, filters by Veg /
Non-veg and sorts them; opens a recipe's details; edits it; and permanently deletes it after a
confirmation. Decisions taken by the owner on 2026-12-10: OD-07: My Recipes offers four sorts —
recently updated (default), newest created, oldest created, and name A–Z. Deleting a recipe also
deletes the submission it was created from, with its analysis attempts. The delete confirmation
shows the full FR-REC-05 wording now, even though Explore, Saved collections and photos do not exist
yet."

**Traces to**: FR-REC-01 to FR-REC-05; FR-NAV-01, FR-NAV-02 (partial, see Scope); FR-NAV-03
screens 3, 7, 8; FR-BMK-04; BR-01, BR-02, BR-05, BR-09, BR-10; requirements §5 (recipe data);
NFR-SEC-03, NFR-SEC-04, NFR-SEC-07, NFR-SEC-08, NFR-SEC-10; NFR-PERF-01, NFR-PERF-02; NFR-A11Y-01;
requirements §6.5; Constitution principles II, III, IV, VI; ADR-0011, ADR-0014. Resolves open
decision OD-07.

## Scope

**In scope**: the My Recipes screen (list, name search, Veg / Non-veg filter, sort, server-side
paging), the Recipe details screen, the Edit recipe screen, permanent deletion of a recipe with
confirmation, removal of the recipe's source submission and its attempts in the same deletion, the
signed-in navigation needed to reach these screens, and linking the existing "recipe saved"
confirmation to the new recipe's details.

**Out of scope for this feature** (delivered by later features):

- Recipe photos: upload, replace, remove, thumbnails on cards and photo deletion (§3.5). The delete
  confirmation already mentions the photo (see FR-014); removing photo files is added with photos.
- Publishing, privacy changes, Explore, bookmarks and public profiles (§3.6 to §3.9). Every recipe
  stays private; no visibility setting, published time or bookmark data is added. The delete
  confirmation already mentions Explore and Saved collections (see FR-014); removing bookmarks is
  added with bookmarks.
- The Explore, Saved and Profile navigation destinations (FR-NAV-01): each is added by the feature
  that builds its screen.
- Admin area (§3.10).

**Never built** (requirements §8): manual structured recipe creation, ingredient-based search,
categories beyond Veg / Non-veg, custom collections, recipe duplication, cooking mode, step
navigation, ingredient checklists, timers, nutrition, difficulty, ratings or comments.

## Clarifications

### Session 2026-12-10

- Q: Which sort options does My Recipes offer (OD-07)? → A: Recently updated (default), newest
  created, oldest created, and name A–Z (FR-004).
- Q: What happens to a recipe's source submission when the recipe is deleted? → A: It is deleted
  with the recipe, together with its analysis attempts, in the same all-or-nothing operation
  (FR-015).
- Q: The FR-REC-05 confirmation mentions Explore, Saved collections and the photo, which do not
  exist yet. What does this feature show? → A: The full FR-REC-05 wording, unchanged (FR-014).

## User Scenarios & Testing *(mandatory)*

Actors: a **signed-in user** (`USER` role), who owns the recipes they saved through AI recipe
creation (feature 003). Anonymous visitors and other users cannot use any part of this feature for
recipes they do not own.

### User Story 1 - See my recipes and open one (Priority: P1)

A signed-in user opens My Recipes and sees cards for all their saved recipes, most recently updated
first. Each card shows the recipe name, Veg or Non-veg in words, and the total time when known. They
open a recipe and see its details: name, classification, ingredients with quantities and units as
written, numbered steps, preparation, cooking and total time, and servings.

**Why this priority**: Users cannot see a recipe at all after saving it until this exists; it is
the core of a personal recipe notebook (FR-REC-01).

**Independent Test**: For a user with three saved recipes and another user with one, open My
Recipes, confirm exactly the first user's three recipes appear in the default order, open one, and
confirm every saved field is shown correctly.

**Acceptance Scenarios**:

1. **Given** a signed-in user with saved recipes, **When** they open My Recipes, **Then** they see
   only their own recipes, most recently updated first, each card showing name, Veg or Non-veg in
   words, and total time or "Not specified".
2. **Given** a user with no saved recipes, **When** they open My Recipes, **Then** they see a
   friendly empty state with a prominent link to Add Recipe.
3. **Given** more recipes than fit on one page, **When** the user moves through the list, **Then**
   further recipes are loaded page by page from the server.
4. **Given** a recipe with preparation 10 and cooking 20 minutes, **When** its details are shown,
   **Then** preparation shows 10 minutes, cooking 20 minutes, and total time 30 minutes.
5. **Given** a recipe with preparation 10 minutes and cooking unspecified, **When** its details are
   shown, **Then** cooking shows "Not specified" and total time shows "Not specified".
6. **Given** a recipe with neither duration specified, **When** its details are shown, **Then**
   preparation, cooking and total time each show "Not specified".
7. **Given** a recipe's details, **When** they are shown, **Then** ingredients appear in their saved
   order with quantity and unit exactly as saved, steps are numbered in their saved order, and
   servings appear as saved or are omitted when not specified.
8. **Given** another user's recipe, or a recipe that has been deleted, **When** the user requests
   its details directly, **Then** they are answered as "not found" without revealing whether it
   exists.
9. **Given** a user has just saved a recipe from a draft, **When** the confirmation is shown,
   **Then** it links to the new recipe's details and to My Recipes.

---

### User Story 2 - Edit a recipe (Priority: P1)

The user opens one of their recipes, chooses **Edit**, corrects the name, changes an ingredient's
quantity, adds a step, and saves. They return to the details and see the changes, and the recipe
moves to the top of My Recipes because it was updated most recently.

**Why this priority**: AI drafts and the user's own cooking change over time; FR-REC-01 and
FR-REC-03 require editing at any time.

**Independent Test**: Open a saved recipe, edit every kind of field (including adding, removing and
reordering ingredients and steps), save, and confirm the details show exactly the new values and
the update time has changed; then try invalid values and confirm nothing is saved.

**Acceptance Scenarios**:

1. **Given** the owner on a recipe's details, **When** they choose Edit, **Then** they see every
   field prefilled with the saved values: name, classification, ingredients (name, quantity, unit),
   steps, preparation minutes, cooking minutes, servings.
2. **Given** the edit screen, **When** the owner changes any field, adds, removes or reorders
   ingredients or steps, and saves, **Then** the recipe holds exactly the new values, its update
   time changes, its creation time and identifier do not, and the details screen is shown.
3. **Given** the edit screen, **When** the owner clears the name, removes every ingredient or every
   step, leaves an ingredient name or step blank, enters minutes that are negative, fractional or
   above the limit, or exceeds a length limit, **Then** saving is refused with a message next to the
   field and the recipe is unchanged.
4. **Given** the edit screen, **When** the owner clears preparation minutes, cooking minutes or
   servings, **Then** the save succeeds and those fields show "Not specified" or are omitted.
5. **Given** the edit screen, **When** the owner chooses Cancel, **Then** they return to the details
   and the recipe is unchanged.
6. **Given** the owner has the same recipe open for editing in two tabs, **When** they save in the
   first tab and then in the second, **Then** the second save is refused with a message that the
   recipe was changed elsewhere, the first tab's changes are kept, and the second tab offers to
   reload the latest version.
7. **Given** another user's recipe, **When** a user sends an edit for it directly, **Then** it is
   answered as "not found" and nothing changes (FR-BMK-04).

---

### User Story 3 - Find a recipe quickly (Priority: P2)

A user with many recipes types part of a name into the search field on My Recipes, narrows the list
to Veg, and switches the sort to name A–Z. The list updates as they type and shows a clear message
when nothing matches.

**Why this priority**: The list is usable without it for small collections; search, filter and sort
matter as the collection grows (FR-REC-02).

**Independent Test**: For a user with recipes "Paneer Butter Masala" (Veg), "Butter Chicken"
(Non-veg) and "Dal Tadka" (Veg), search "butter", filter Veg, and confirm only "Paneer Butter
Masala" is shown; try each sort and confirm the order.

**Acceptance Scenarios**:

1. **Given** the recipes above, **When** the user searches "BUTTER", **Then** both butter recipes
   are shown (case-insensitive, partial match anywhere in the name).
2. **Given** the search "butter", **When** the user also filters Veg, **Then** only "Paneer Butter
   Masala" is shown; filtering Non-veg shows only "Butter Chicken"; "All" shows both.
3. **Given** the user is typing a search, **When** they pause briefly, **Then** the list updates
   without a page reload and without sending a request for every keystroke.
4. **Given** each sort option, **When** the user selects it, **Then** recipes are ordered by
   recently updated (newest change first), newest created, oldest created, or name A–Z
   (case-insensitive) respectively, and paging continues in that order.
5. **Given** a search or filter with no matches, **When** the list is shown, **Then** a clear "no
   recipes match" message is shown with a way to clear the search and filter, distinct from the
   empty state of a user with no recipes.
6. **Given** a search, filter or sort is applied, **When** the user opens a recipe and comes back,
   **Then** the same search, filter and sort are still applied.

---

### User Story 4 - Delete a recipe (Priority: P2)

The user decides they no longer want a recipe. On its details they choose **Delete**, read a
confirmation that explains the deletion is permanent, and confirm. The recipe disappears from My
Recipes, together with the original description it was created from.

**Why this priority**: Users must be able to remove recipes (FR-REC-01), but it is used less often
than viewing and editing.

**Independent Test**: Delete a recipe through the confirmation and confirm the recipe, its
ingredients and steps, its source submission and that submission's attempts are all gone, its
details link answers "not found", and the user's other recipes are untouched; cancel a second
deletion and confirm nothing changed.

**Acceptance Scenarios**:

1. **Given** the owner on a recipe's details, **When** they choose Delete, **Then** an in-app
   confirmation states that the recipe will be permanently deleted, will disappear from Explore,
   will be removed from all Saved collections, will have its photo deleted, and that this cannot be
   undone.
2. **Given** the confirmation, **When** the owner cancels, **Then** nothing is deleted and they stay
   on the details.
3. **Given** the confirmation, **When** the owner confirms, **Then** the recipe and its source
   submission with its attempts are removed in one all-or-nothing operation, the user sees My
   Recipes with a message that the recipe was deleted, and the recipe no longer appears there.
4. **Given** a deleted recipe, **When** anyone requests it or its source submission, **Then** they
   are answered as "not found".
5. **Given** the owner confirms deletion twice (double click or two tabs), **When** both requests
   are handled, **Then** the recipe is deleted once and the second request is answered as "not
   found" without an error screen beyond a friendly message.
6. **Given** another user's recipe, **When** a user sends a delete for it directly, **Then** it is
   answered as "not found" and nothing is deleted.

---

### Edge Cases

- **Recipe deleted while being edited in another tab**: saving the edit is answered as "not found";
  the user is told the recipe no longer exists and is offered My Recipes.
- **Session ends while editing**: saving is refused as signed out; after signing in again the user
  can reopen the recipe (unsaved edits are lost).
- **Search text with only spaces**: treated as no search. Search text is limited to 200 characters;
  characters with special meaning in patterns (for example `%`, `_`) are matched literally.
- **Names that differ only in case**: name A–Z ordering ignores case; recipes with equal names keep a
  stable order (by creation time) so paging never repeats or skips a recipe.
- **Recipe changes while paging** (for example edited in another tab): the list may shift; no recipe
  is shown twice on the same page, and reloading shows the current order.
- **Durations of 0 minutes**: shown as "0 minutes" (specified), not "Not specified"; total time is
  shown when both are specified, including when one or both are 0.
- **Long names, ingredients and steps**: wrap on small screens without hiding text or causing
  horizontal scrolling.
- **Network failure while saving or deleting**: a friendly error is shown, the edit screen keeps the
  user's values, and the user can try again.
- **Recipe from a draft saved before this feature**: shown, edited and deleted like any other;
  deleting it also deletes its source submission.
- **Account deletion**: still removes all of the user's recipes, submissions and attempts (feature
  003 FR-029), unchanged by this feature.

## Requirements *(mandatory)*

### Functional Requirements

**My Recipes list**

- **FR-001** (FR-REC-01, NFR-SEC-10): A signed-in user MUST be able to see a list of their own saved
  recipes, and only their own.
- **FR-002** (FR-REC-01, FR-REC-04): Each list entry MUST show the recipe name, its classification
  in words (Veg or Non-veg, not by colour alone), and its total time, or "Not specified" when total
  time cannot be derived. Each entry opens the recipe's details.
- **FR-003** (FR-REC-02, NFR-PERF-01, NFR-PERF-02): The user MUST be able to search by recipe name
  (case-insensitive, partial match anywhere in the name, applied after a short pause in typing),
  filter by All, Veg or Non-veg, and combine search, filter and sort. Search, filtering, sorting and
  paging MUST happen on the server; the screen never loads the full collection.
- **FR-004** (FR-REC-02, OD-07): The sort options MUST be: recently updated (default), newest
  created, oldest created, and name A–Z (case-insensitive). Every order MUST be stable, so paging
  never repeats or skips a recipe.
- **FR-005** (§6.5): The list MUST show distinct states for loading, a user with no recipes (with a
  link to Add Recipe), no matches for the current search or filter (with a way to clear them), and
  errors.
- **FR-006**: The current search, filter and sort MUST be kept when the user opens a recipe and
  returns to the list, and MUST be reflected in the page address so the browser's back and reload
  keep them.

**Recipe details**

- **FR-007** (FR-REC-01, BR-02): The owner MUST be able to open a recipe's details at an address
  based on the recipe's stable identifier, showing: name; classification; ingredients in order with
  name, quantity and unit as saved; numbered steps in order; preparation minutes; cooking minutes;
  total time; servings when specified; and when the recipe was created and last updated.
- **FR-008** (FR-REC-04, BR-09): Total time MUST be shown as the sum of preparation and cooking
  minutes only when both are specified; otherwise it is "Not specified". Any unspecified duration
  MUST be shown as "Not specified". Total time is derived, never stored.

**Edit**

- **FR-009** (FR-REC-01, FR-REC-03): The owner MUST be able to edit a recipe at any time: every
  field listed in FR-007 except the times, including adding, removing and reordering ingredients and
  steps.
- **FR-010** (FR-REC-03, BR-09, NFR-SEC-04): Saving an edit MUST apply the same rules as saving a
  draft in feature 003 (its FR-022): name required, at most 200 characters; classification Veg or
  Non-veg; 1 to 100 ingredients, each with a name (required, at most 200 characters) and optional
  quantity and unit (each at most 100 characters); 1 to 100 steps of 1 to 2,000 characters each;
  preparation and cooking minutes each optional, a whole number from 0 to 10,080; servings optional
  free text, at most 100 characters. Invalid input MUST be refused with the problem identified per
  field, and MUST leave the recipe unchanged.
- **FR-011** (FR-REC-03): A successful edit MUST replace the recipe's content in one all-or-nothing
  operation, update its last-updated time, and keep its identifier, owner, creation time and source
  link unchanged. The changes MUST be visible immediately on the next view of the list or details.
- **FR-012** (Constitution VI): An edit based on an outdated version of the recipe (for example
  saved from a second tab after the recipe changed) MUST be refused with a message that the recipe
  was changed elsewhere, and MUST NOT overwrite the newer content.

**Delete**

- **FR-013** (FR-REC-01): The owner MUST be able to permanently delete a recipe from its details.
- **FR-014** (FR-REC-05): Before deletion the owner MUST see an in-app confirmation (not a browser
  dialog) stating that the recipe will be permanently deleted, will disappear from Explore, will be
  removed from all Saved collections, will have its photo deleted, and that this cannot be undone.
  Deletion happens only after the owner confirms.
- **FR-015** (BR-05, ADR-0011): Deleting a recipe MUST remove, in one all-or-nothing operation, the
  recipe with its ingredients and steps, its source submission, and that submission's analysis
  attempts. After deletion none of them can be retrieved.
- **FR-016**: After deletion the user MUST be taken to My Recipes with a confirmation that the
  recipe was deleted. A repeated or late delete of the same recipe MUST be answered as "not found".

**Authorization, errors and logging**

- **FR-017** (BR-10, NFR-SEC-03, NFR-SEC-10, FR-BMK-04): Every operation of this feature MUST
  require a signed-in user and MUST be authorized on the server against ownership. A request to
  view, edit or delete another user's recipe, or a recipe that does not exist, MUST be answered as
  "not found" without revealing whether it exists.
- **FR-018** (NFR-SEC-04, ADR-0014): All input, including search text (at most 200 characters),
  filter and sort values and paging parameters, MUST be validated on the server. Errors MUST use the
  project's standard error format with a stable error code per failure (for example field invalid,
  recipe changed elsewhere, invalid sort or filter), and field-level problems MUST identify the
  field.
- **FR-019** (NFR-SEC-07, NFR-SEC-08): Recipe content and search text MUST NOT be written to logs.
  Edits and deletions MUST be logged with the recipe identifier, the internal user identifier and
  the outcome.

**Screens and navigation**

- **FR-020** (FR-NAV-03 screens 3, 7, 8): The feature MUST provide the My Recipes, Recipe details
  and Edit recipe screens. My Recipes MUST become the signed-in user's home screen.
- **FR-021** (FR-NAV-01, FR-NAV-02): Signed-in screens MUST share a navigation with My Recipes and
  Account settings as destinations, a link to Pending AI submissions, and a prominent Add Recipe
  action that is not itself a destination; on mobile widths the navigation follows the FR-NAV-01
  pattern and on desktop widths a responsive layout. Explore, Saved and Profile are added to this
  navigation by their own features.
- **FR-022**: The confirmation shown after saving a draft (feature 003) MUST link to the new
  recipe's details and to My Recipes.
- **FR-023** (§6.5, NFR-A11Y-01): The screens MUST use the Warm Cookbook design, consistent loading,
  empty, no-results and error states, in-app messages instead of browser alert dialogs, and work on
  mobile and desktop widths. They MUST meet WCAG 2.2 AA: labelled fields and controls, errors shown
  next to and linked with their field and announced to assistive technology, list updates and
  confirmations announced to assistive technology, keyboard access and visible focus (including
  inside the delete confirmation, which returns focus where it was opened when cancelled), touch
  targets of at least 44 CSS px, and no information by colour alone.
- **FR-024** (NFR-REL-02): While a save or delete is in progress, its action MUST be disabled to
  prevent duplicate requests.

### Key Entities

- **Recipe** (existing, from feature 003): a structured recipe the owner saved. Attributes:
  stable identifier; owner (internal user identifier); name; classification (Veg or Non-veg);
  ordered ingredients (name, quantity text, unit text); ordered numbered steps; preparation and
  cooking minutes (each optional; total time derived, not stored); servings text (optional);
  creation and last-updated times; a version used to detect edits based on outdated content; source
  submission. This feature adds no new attributes.
- **Submission** and **Analysis attempt** (existing, from feature 003): the original description a
  recipe was created from and its analysis runs. This feature only removes them when their recipe is
  deleted.
- **Recipe list query**: what the user asked to see — search text, classification filter, sort
  option and page. Not stored.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A user with 50 saved recipes can find a known recipe by typing part of its name and
  open its details in under 15 seconds.
- **SC-002**: On a local machine with 1,000 recipes for one user, each page of My Recipes (with or
  without search, filter and any sort) appears within 1 second of the request in 95% of runs.
- **SC-003**: In automated tests for every combination of filter (All, Veg, Non-veg), each sort
  option and a search term, paging through the whole list returns every matching recipe exactly
  once, in the expected order.
- **SC-004**: In automated tests, total time is shown correctly for all four combinations of
  specified and unspecified durations, including 0-minute values.
- **SC-005**: When two edits based on the same version of a recipe are saved at the same time,
  exactly one succeeds and the other is refused as outdated, in 100% of test runs.
- **SC-006**: After deletion, none of the recipe, its ingredients, its steps, its source submission
  or that submission's attempts remain, and the user's other recipes and submissions are unchanged,
  in 100% of test runs.
- **SC-007**: No user can view, edit or delete another user's recipe: 100% of cross-user requests in
  automated tests are answered as "not found" and change nothing.
- **SC-008**: An automated end-to-end test passes for: create a recipe through AI analysis, find it
  in My Recipes by search, edit it, see the change in its details, delete it, and see it gone.
- **SC-009**: A search of all log output produced by the full automated test suite finds zero
  occurrences of any test recipe name or search text.
- **SC-010**: Automated accessibility checks report zero WCAG 2.2 AA violations on the new screens
  (including the open delete confirmation), and each task in User Stories 1 to 4 can be completed
  using only the keyboard.

## Assumptions

- **Recording decisions**: the owner chose the OD-07 answer on 2026-12-10; it is recorded as
  resolved in requirements §10.
- **Deleting the source submission**: BR-07 protects the original text from analysis, retries,
  edits and saving; it does not stop the owner from deleting it. Because a saved submission is not
  shown anywhere, keeping it after its recipe is deleted would leave text the user believes deleted
  and cannot see or remove. Deleting it matches "permanently deleted" in FR-REC-05.
- **Confirmation wording**: the full FR-REC-05 wording is shown now. While publishing, bookmarks and
  photos do not exist the statements about Explore, Saved and the photo are trivially true, and the
  text needs no change when those features arrive; those features add the matching removals to the
  same deletion (BR-05).
- **Default sort**: recently updated first, so a just-saved or just-edited recipe is at the top.
- **List page size**: 20 recipes per page, loaded with a "Load more" action or by paging; the exact
  control is chosen at planning, with an accessible fallback (as FR-EXP-07 asks for Explore).
- **List card content**: no photo thumbnail until the photo feature (FR-PHO-05) adds one.
- **Unsaved edits**: leaving the edit screen without saving (Cancel, navigation, closing the tab)
  discards the edits without a prompt; no browser "leave page" dialog is used (§6.5).
- **Original text not shown**: no requirement asks to show the source description on the recipe
  details, so it is not shown.
- **Search scope**: name only (FR-REC-02); ingredient-based search is excluded (requirements §8).
- **Home screen**: My Recipes replaces the current signed-in landing page; Add Recipe and Pending AI
  submissions stay reachable from the navigation.
- **Account settings as a destination**: until the Profile feature adds the personal profile
  (screen 12), the navigation offers Account settings directly.
- **Concurrent edits**: detected with the recipe's existing version value; no merging of changes is
  offered.
- **Search performance**: name search is indexed so SC-002 holds as collections grow (NFR-PERF-02);
  the method is chosen at planning.
