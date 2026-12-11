# Feature Specification: Publishing and Explore

**Feature Branch**: `005-publishing-explore`

**Created**: 2026-12-11

**Status**: Draft

**Input**: User description: "Publishing and Explore: owners can make a recipe public or private
(with confirmation when making it private), and anyone, without logging in, can browse, search,
filter and open public recipes and share their links. Covers FR-PUB-01 to FR-PUB-06 and FR-EXP-01
to FR-EXP-08. Bookmarks and public profile pages are separate later features."

**Traces to**: FR-PUB-01 to FR-PUB-06 and FR-EXP-01 to FR-EXP-08 (profile and bookmark parts
partial, see Scope); FR-REC-03, FR-REC-05; FR-NAV-01, FR-NAV-02 (Explore destination); FR-NAV-03
screen 9; FR-AUTH-07; FR-PRF-04 (attribution part); FR-ADM-06; BR-01, BR-02, BR-03, BR-04, BR-10;
requirements §2 (anonymous visitor), §5 (visibility, published time); NFR-SEC-03, NFR-SEC-04,
NFR-SEC-07, NFR-SEC-08, NFR-SEC-10; NFR-PERF-01, NFR-PERF-02; NFR-A11Y-01; requirements §6.5;
requirements §7 journey 2; Constitution principles II, III, IV, VI; ADR-0011, ADR-0014.

## Scope

**In scope**: a recipe's visibility (Private or Public) and the owner's control to change it, with
the FR-PUB-05 confirmation when making a recipe private; the time a recipe was published; the
Explore screen (browse, name search, Veg / Non-veg filter, newest-published order, server-side
paging, infinite scrolling with an accessible fallback); a public recipe details view that anyone
can open without signing in; sharing a public recipe's link; showing each recipe's visibility to
its owner; the Explore navigation destination for signed-in users and a way for anonymous visitors
to reach Explore, sign in and register.

**Out of scope for this feature** (delivered by later features):

- Public user profiles (§3.9): the profile screen, appearance of public recipes on it (FR-PUB-03,
  profile part), viewing it without signing in (FR-PUB-04, profile part), removal from it on
  becoming private (FR-PUB-06, profile part) and "visit creator profiles" (FR-EXP-08, profile
  part). This feature shows the creator's username on public recipes as plain text; the profile
  feature turns it into a link (FR-PRF-03) and adds the Profile destination.
- Bookmarks (§3.8): the Saved destination, bookmarking, and removal of bookmarks when a recipe
  becomes private (FR-PUB-06, BR-04, bookmark part). The make-private confirmation already shows
  the full FR-PUB-05 wording (see FR-005); the bookmark feature adds bookmark removal to the same
  all-or-nothing visibility change.
- Recipe photos (§3.5): Explore cards show no thumbnail until the photo feature adds one.
- Admin area (§3.10).

**Never built** (requirements §8): ratings, reviews, comments or likes; followers or feeds;
recipe duplication or remixing; AI recommendations; ingredient-based search; categories beyond
Veg / Non-veg; content reporting or moderation; notifications.

## Clarifications

### Session 2026-12-11

- Q: When a recipe is made private and later public again, does Explore use a new published time
  or the first one? → A: A new published time each time it becomes public; it moves to the top of
  Explore (FR-003).
- Q: Where does an anonymous visitor opening the home address go? → A: To Explore; signed-in users
  still get My Recipes there (FR-025).
- Q: Does changing visibility count as an update to the recipe? → A: No; the last-updated time and
  the edit-conflict check are unchanged, and the recipe keeps its place in My Recipes (FR-004).
- Q: Does making a recipe public need a confirmation? → A: No; it happens at once with a message
  that anyone with the link can see it and that it appears in Explore (FR-005).

## User Scenarios & Testing *(mandatory)*

Actors: a **signed-in user** (`USER` role), who owns recipes saved through AI recipe creation
(feature 003); and an **anonymous visitor**, who is not signed in. A signed-in user can also use
Explore and open other users' public recipes, with the same rights as an anonymous visitor for
recipes they do not own.

### User Story 1 - Publish a recipe and share it (Priority: P1)

A signed-in user opens one of their recipes, sees that it is Private, and chooses **Make public**.
The recipe now shows as Public. They choose **Share** and copy the recipe's link, send it to a
friend, and the friend opens it in a browser where they are not signed in and sees the full
recipe with the owner's username.

**Why this priority**: Publishing is the precondition for every other part of this feature and is
critical user journey 2 (requirements §7). Without it Explore is always empty.

**Independent Test**: Make a private recipe public, copy its link, open the link in a separate
browser with no session, and confirm the recipe is shown in full with its creator's username and
published date; confirm a private recipe's link opened the same way is answered as "not found".

**Acceptance Scenarios**:

1. **Given** a newly saved recipe, **When** its owner opens it, **Then** it shows as Private
   (FR-PUB-01), in words and not by colour alone; its card in My Recipes shows the same.
2. **Given** the owner on a private recipe's details, **When** they choose Make public, **Then** the
   recipe becomes Public immediately, without a confirmation step, its published time is set to now,
   the details show Public, and an in-app message confirms that anyone with the link can now see it
   and that it appears in Explore.
3. **Given** a public recipe, **When** the owner chooses Share, **Then** they can copy the recipe's
   link with one action and see an in-app confirmation that it was copied; on devices that offer a
   system share sheet they can use it instead.
4. **Given** a public recipe's link, **When** an anonymous visitor opens it, **Then** they see the
   recipe's name, classification, ingredients with quantities and units as saved, numbered steps,
   preparation, cooking and total time (or "Not specified"), servings when specified, the creator's
   current username, and when it was published, and they see no edit, delete or visibility controls.
5. **Given** a public recipe's link, **When** a signed-in user who is not the owner opens it,
   **Then** they see the same public view as an anonymous visitor, with no owner controls.
6. **Given** a public recipe's link, **When** its owner opens it, **Then** they see their usual
   recipe details with Edit, Delete, Share and visibility controls.
7. **Given** a private recipe, or a recipe that does not exist, **When** anyone other than its owner
   opens its link, **Then** they are answered as "not found", without revealing whether it exists.
8. **Given** a public recipe, **When** the owner edits it, **Then** the next view of it by anyone
   shows the changes (FR-REC-03), and it stays Public with its published time unchanged.
9. **Given** a public recipe, **When** the owner changes their username, **Then** the recipe's
   public view shows the new username and its link still works (FR-PRF-04, BR-02).

---

### User Story 2 - Browse and open public recipes in Explore (Priority: P1)

A visitor, signed in or not, opens Explore and sees cards for public recipes from all users, most
recently published first. Each card shows the recipe name, Veg or Non-veg, total time when known,
and the creator's username. They scroll and more recipes appear. They open one and see its public
details, and can share its link from there.

**Why this priority**: Discovering recipes shared by others is a core product promise (requirements
§1) and the second half of critical journey 2.

**Independent Test**: With public and private recipes from several users, open Explore without
signing in, confirm that exactly the public recipes appear newest-published first, page through to
the end, open one and share its link.

**Acceptance Scenarios**:

1. **Given** public and private recipes from several users, **When** anyone opens Explore, **Then**
   they see only public recipes, from all users including the viewer's own, ordered by most recently
   published first (FR-EXP-01, FR-EXP-04).
2. **Given** an Explore card, **When** it is shown, **Then** it shows the recipe name, Veg or Non-veg
   in words, total time or "Not specified", and the creator's username, and opens the recipe's
   public details.
3. **Given** more public recipes than fit on one page, **When** the visitor scrolls to the end of the
   list on a mobile width, **Then** the next page loads automatically from the server; a visible
   **Load more** control is always available as an alternative that works with keyboard and
   assistive technology (FR-EXP-05, FR-EXP-07).
4. **Given** paging through Explore, **When** the visitor reaches the end, **Then** every public
   recipe that was public throughout has been shown exactly once, and the end of the list is
   indicated.
5. **Given** no public recipes exist, **When** anyone opens Explore, **Then** a friendly empty state
   explains that no recipes have been shared yet; for a signed-in user it also explains how to
   publish one of their own.
6. **Given** a public recipe's details opened from Explore, **When** the visitor chooses Share,
   **Then** they can copy its link as in User Story 1 (FR-EXP-08).
7. **Given** a recipe that was public when Explore loaded, **When** it is made private or deleted and
   then a visitor opens it from the already loaded list, **Then** they are told the recipe is no
   longer available and are offered a way back to Explore.

---

### User Story 3 - Make a public recipe private again (Priority: P2)

The owner decides a public recipe should be private again. On its details they choose **Make
private**, read a confirmation explaining that this removes it from the Saved collections of
everyone who bookmarked it, and confirm. The recipe disappears from Explore and its shared link no
longer opens for anyone else.

**Why this priority**: Owners must stay in control of their content (FR-PUB-02, FR-PUB-06), but
it is used less often than publishing.

**Independent Test**: Make a public recipe private through the confirmation, then confirm it is
absent from Explore, its link is "not found" for an anonymous visitor and another user, and it is
still fully available to its owner; cancel a second attempt and confirm nothing changed.

**Acceptance Scenarios**:

1. **Given** the owner on a public recipe's details, **When** they choose Make private, **Then** an
   in-app confirmation (not a browser dialog) shows the wording "Making this recipe private will
   remove it from the Saved collections of everyone who bookmarked it." (FR-PUB-05).
2. **Given** the confirmation, **When** the owner cancels, **Then** the recipe stays Public and
   nothing changes.
3. **Given** the confirmation, **When** the owner confirms, **Then** the recipe becomes Private, the
   details show Private, and an in-app message confirms the change.
4. **Given** a recipe that was just made private, **When** anyone other than the owner opens its
   link or searches Explore for it, **Then** the link is answered as "not found" and Explore does not
   list it (FR-PUB-06).
5. **Given** a recipe that was just made private, **When** its owner views, edits or deletes it,
   **Then** everything works as before.
6. **Given** a recipe made private and later made public again, **When** Explore is shown, **Then**
   it is listed by its new published time.

---

### User Story 4 - Find a public recipe by name and classification (Priority: P2)

A visitor in Explore types part of a recipe name and narrows the list to Veg. The list updates as
they type and shows a clear message when nothing matches.

**Why this priority**: Browsing works without it while there are few public recipes; search and
filter matter as the collection grows (FR-EXP-02, FR-EXP-03, FR-EXP-06).

**Independent Test**: With public recipes "Paneer Butter Masala" (Veg), "Butter Chicken" (Non-veg)
and "Dal Tadka" (Veg) and a private Veg recipe "Butter Naan", search "butter", filter Veg, and
confirm only "Paneer Butter Masala" is shown.

**Acceptance Scenarios**:

1. **Given** the recipes above, **When** the visitor searches "BUTTER", **Then** "Paneer Butter
   Masala" and "Butter Chicken" are shown and "Butter Naan" is not (case-insensitive, partial match
   anywhere in the name, public only).
2. **Given** the search "butter", **When** the visitor also filters Veg, **Then** only "Paneer Butter
   Masala" is shown; Non-veg shows only "Butter Chicken"; All shows both.
3. **Given** the visitor is typing a search, **When** they pause briefly, **Then** the list updates
   without a page reload and without sending a request for every keystroke.
4. **Given** a search or filter with no matches, **When** the list is shown, **Then** a clear "no
   recipes match" message is shown with a way to clear the search and filter, distinct from the
   empty state when nothing has been shared (FR-EXP-06).
5. **Given** a search or filter is applied, **When** the visitor opens a recipe and comes back,
   **Then** the same search and filter are still applied and are kept in the page address, so
   sharing or reloading that address shows the same results.

---

### Edge Cases

- **Visibility changed in two tabs**: setting a recipe to the visibility it already has succeeds
  without changing anything, so its published time is not reset by a repeated Make public.
- **Visibility changed while the recipe is open for editing in another tab**: the visibility change
  does not alter the recipe's content, does not make the open edit outdated, and a later save of the
  edit does not change the visibility.
- **Make private confirmed after the session ended**: refused as signed out; the recipe stays public
  until the owner signs in and confirms again.
- **Recipe deleted while public**: it disappears from Explore and its link is "not found", as for any
  deleted recipe; the FR-REC-05 delete confirmation is unchanged.
- **Account deleted**: all of the user's recipes, public ones included, disappear from Explore and
  their links are "not found" (FR-AUTH-17, unchanged by this feature).
- **Recipes published at the same moment**: ordered by a stable tie-break so paging never repeats or
  skips a recipe.
- **Recipe published or made private while a visitor is paging**: the list may shift; no recipe
  appears twice on the same page, a recipe that is no longer public is never opened, and reloading
  shows the current list.
- **Search text with only spaces**: treated as no search. Search text is limited to 200 characters;
  characters with special meaning in patterns (for example `%`, `_`) are matched literally.
- **Copying the link is not possible** (for example the browser blocks clipboard access): the link
  is shown in a selectable field with a message to copy it manually.
- **Anonymous visitor reaches a signed-in screen** (for example Add Recipe or Account settings):
  they are sent to sign in as today; the home address, Explore and public recipe links never require
  signing in.- **Signed-in visitor opens their own recipe from Explore**: they see their owner details with
  controls, not the public view.
- **Administrator**: has no special visibility of private recipes and cannot change any recipe's
  visibility (NFR-SEC-10, FR-ADM-06).
- **Long names and usernames**: wrap on small screens without hiding text or causing horizontal
  scrolling.
- **Network failure while changing visibility**: a friendly error is shown, the recipe keeps its
  previous visibility, and the owner can try again.

## Requirements *(mandatory)*

### Functional Requirements

**Visibility and publishing**

- **FR-001** (FR-PUB-01, BR-03): Every recipe MUST have a visibility of Private or Public. New
  recipes MUST be Private, and every recipe saved before this feature MUST become Private.
- **FR-002** (FR-PUB-02, BR-03, BR-10, FR-ADM-06): Only a recipe's owner MUST be able to change its
  visibility, from the recipe's details. The change MUST be authorized on the server; a request to
  change another user's recipe, or one that does not exist, MUST be answered as "not found" and
  change nothing.
- **FR-003** (requirements §5, FR-EXP-04): Each time a recipe becomes Public, including after a
  period as Private, its published time MUST be set to the current time. While a recipe is Private it MUST NOT have a published time. Setting a
  recipe to the visibility it already has MUST succeed without changing anything.
- **FR-004**: Changing visibility MUST NOT change the recipe's content, identifier, owner, creation
  time or last-updated time, and MUST NOT make an edit in progress outdated. Editing a recipe MUST
  NOT change its visibility or published time.
- **FR-005** (FR-PUB-05): Before a public recipe is made private, the owner MUST see an in-app
  confirmation (not a browser dialog) with the wording "Making this recipe private will remove it
  from the Saved collections of everyone who bookmarked it." The change happens only after the owner
  confirms. Making a recipe public needs no confirmation; its message MUST state that anyone with
  the link can see it and that it appears in Explore.
- **FR-006** (FR-PUB-06, BR-04, NFR-SEC-10): Once a recipe is Private it MUST be inaccessible to
  everyone except its owner: absent from Explore and its search results, and its link answered as
  "not found" for anonymous visitors, other users and administrators. The change MUST take effect
  in one all-or-nothing operation, so no one can see the recipe as public after the change is
  confirmed to the owner.
- **FR-007** (FR-PUB-02): The owner MUST see each recipe's visibility, in words and not by colour
  alone, on its details and on its card in My Recipes. While a recipe is Public its details MUST
  also show its published date.

**Public recipe view and sharing**

- **FR-008** (FR-PUB-04, BR-02): Anyone, without signing in, MUST be able to open a public recipe at
  an address based on its stable identifier and see: name; classification; ingredients in order with
  name, quantity and unit as saved; numbered steps in order; preparation minutes, cooking minutes and
  total time (FR-REC-04 rules, "Not specified" when unknown); servings when specified; the creator's
  current username; and the published date.
- **FR-009** (BR-01, FR-AUTH-07, FR-PRF-04): The public view MUST identify the creator only by their
  current username and MUST NOT expose any other account information, the internal user identifier,
  the original submission text, the recipe's version, or its creation and last-updated times.
- **FR-010** (BR-02): Each recipe MUST have a single stable link that the owner and everyone else use.
  The owner opening it sees their recipe details with controls; anyone else sees the public view when
  the recipe is Public and "not found" otherwise.
- **FR-011** (FR-PUB-04, FR-EXP-08): Owners on their public recipe's details, and anyone on a public
  recipe's public view, MUST be able to share the recipe's link: copy it with one action with an
  in-app confirmation, or use the device's share sheet where available; when copying is not possible
  the link MUST be shown in a selectable field. Sharing MUST NOT be offered for a private recipe.

**Explore**

- **FR-012** (FR-EXP-01, FR-PUB-03, FR-PUB-04): Anyone, without signing in, MUST be able to open
  Explore and see public recipes from all users, including the viewer's own, and never a private
  recipe.
- **FR-013** (FR-EXP-04): Explore MUST order recipes by most recently published first, with a stable
  tie-break so paging never repeats or skips a recipe. No other sort is offered.
- **FR-014** (FR-EXP-01, FR-EXP-08): Each Explore card MUST show the recipe name, classification in
  words (not by colour alone), total time or "Not specified", and the creator's username, and MUST
  open the recipe's public view (or the owner's details, for the owner).
- **FR-015** (FR-EXP-02, FR-EXP-03): Visitors MUST be able to search public recipes by name
  (case-insensitive, partial match anywhere in the name, applied after a short pause in typing),
  filter by All, Veg or Non-veg, and combine search and filter.
- **FR-016** (FR-EXP-05, NFR-PERF-01, NFR-PERF-02): Search, filtering, ordering and paging MUST
  happen on the server; the screen MUST never load the full set of public recipes.
- **FR-017** (FR-EXP-07, NFR-A11Y-01): On mobile widths the next page MUST load automatically when
  the visitor reaches the end of the list. A visible Load more control MUST always be available as
  an alternative that works with keyboard and assistive technology, and newly loaded recipes MUST be
  announced to assistive technology. Focus MUST stay where it is while more recipes remain; when
  the last page is loaded and Load more disappears, focus MUST move to the end-of-list message so
  it is not lost.
- **FR-018** (FR-EXP-06, §6.5): Explore MUST show distinct states for loading, nothing shared yet,
  no matches for the current search or filter (with a way to clear them), the end of the list, and
  errors.
- **FR-019**: The current search and filter MUST be kept when the visitor opens a recipe and returns
  to Explore, and MUST be reflected in the page address so back, reload and shared Explore addresses
  keep them.
- **FR-020**: Opening a recipe from Explore that is no longer public or no longer exists MUST show a
  friendly "no longer available" message with a way back to Explore.

**Authorization, errors and logging**

- **FR-021** (BR-10, NFR-SEC-03, NFR-SEC-04): Explore and the public recipe view MUST be available
  without signing in and MUST only ever return public recipes. Every other operation of this feature
  MUST require a signed-in owner.
- **FR-022** (NFR-SEC-04, ADR-0014): All input, including visibility values, search text (at most 200
  characters), filter values and paging parameters, MUST be validated on the server. Errors MUST use
  the project's standard error format with a stable error code per failure (for example invalid
  visibility, invalid filter, invalid paging).
- **FR-023** (NFR-SEC-07, NFR-SEC-08): Recipe content and search text MUST NOT be written to logs.
  Visibility changes MUST be logged with the recipe identifier, the internal user identifier, the new
  visibility and the outcome.

**Screens and navigation**

- **FR-024** (FR-NAV-03 screen 9, FR-NAV-01, FR-NAV-02): The feature MUST provide the Explore screen
  and the public recipe view. Explore MUST be added as a destination of the signed-in navigation,
  following the FR-NAV-01 pattern on mobile widths.
- **FR-025** (requirements §2): Anonymous visitors on Explore and the public recipe view MUST see a
  simple header with the CookNote name, Explore, Log in and Register. The Log in and Registration
  screens MUST link to Explore. An anonymous visitor opening the home address MUST be shown Explore;
  a signed-in user opening it MUST still be shown My Recipes.
- **FR-026** (§6.5, NFR-A11Y-01): The screens and controls MUST use the Warm Cookbook design,
  consistent loading, empty, no-results and error states, in-app messages instead of browser alert
  dialogs, and work on mobile and desktop widths. They MUST meet WCAG 2.2 AA: labelled fields and
  controls, visibility and classification conveyed in words, status changes announced to assistive
  technology, keyboard access and visible focus (including inside the make-private confirmation,
  which returns focus where it was opened when cancelled), touch targets of at least 44 CSS px, and
  no information by colour alone.
- **FR-027** (NFR-REL-02): While a visibility change is in progress its action MUST be disabled to
  prevent duplicate requests.

### Key Entities

- **Recipe** (existing, features 003 and 004): gains a **visibility** (Private or Public, Private by
  default) and a **published time** (present only while Public, set each time the recipe becomes
  Public). Visibility and published time are not part of the editable content.
- **Public recipe view**: what anyone may see of a public recipe — its content, total time, the
  creator's current username and the published time. Derived; not stored.
- **Explore query**: what a visitor asked to see — search text, classification filter and page. Not
  stored.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: An owner can make a recipe public and copy its link in under 10 seconds from its
  details.
- **SC-002**: A person who receives a public recipe link can open and read the full recipe without
  signing in, in one step.
- **SC-003**: On a local machine with 10,000 public recipes from 100 users and 10,000 private
  recipes, each Explore page (with or without search and filter) appears within 1 second of the
  request in 95% of runs.
- **SC-004**: In automated tests for every filter (All, Veg, Non-veg), with and without a search
  term, paging through Explore returns every matching public recipe exactly once, newest published
  first, and never a private recipe.
- **SC-005**: Immediately after a recipe is made private, 100% of requests for it by anonymous
  visitors, other users and administrators in automated tests are answered as "not found", and it
  appears in no Explore results.
- **SC-006**: In automated tests, no request by anyone other than the owner can change a recipe's
  visibility, and no public response contains a private recipe, an internal user identifier or
  submission text.
- **SC-007**: An automated end-to-end test passes for critical journey 2: create a recipe through AI
  analysis, publish it, find it in Explore without signing in, open it, and see it disappear for
  anonymous visitors after it is made private.
- **SC-008**: A search of all log output produced by the full automated test suite finds zero
  occurrences of any test recipe name or Explore search text.
- **SC-009**: Automated accessibility checks report zero WCAG 2.2 AA violations on Explore, the
  public recipe view and the open make-private confirmation, and each task in User Stories 1 to 4
  can be completed using only the keyboard.

## Assumptions

- **Profiles and bookmarks**: deferred by the owner to later features (feature description). The
  creator's username is plain text until the profile feature links it. The make-private confirmation
  shows the full FR-PUB-05 wording now; while bookmarks do not exist it is trivially true, and the
  bookmark feature adds bookmark removal to the same all-or-nothing change (BR-04), needing no change
  to the wording. This mirrors how feature 004 handled the FR-REC-05 delete confirmation.
- **Republishing** (confirmed by the owner on 2026-12-11): a recipe made public again gets a new
  published time, so it reappears at the top of Explore. Requirements §5 defines published time
  only "when public", so keeping an old one after a private period has no basis.
- **No confirmation for making public** (confirmed by the owner on 2026-12-11): FR-PUB-05 asks for confirmation only when making a recipe
  private; making it public is easily reversed. The success message states the consequence instead.
- **Visibility is not content** (confirmed by the owner on 2026-12-11): changing it does not count as an update for My Recipes' "recently
  updated" order and does not conflict with an edit open in another tab.
- **Owner's own recipes in Explore**: shown, like everyone else's; Explore lists all public recipes.
- **Share mechanism**: copy to clipboard, plus the device's share sheet where the browser offers it.
  The shared link is the recipe's stable address; no separate share token or expiring link.
- **Anonymous home** (confirmed by the owner on 2026-12-11): the home address shows Explore to
  anonymous visitors and My Recipes to signed-in users, so a new visitor sees recipes at once.
- **Page size**: 20 recipes per Explore page, as in My Recipes.
- **Published date display**: the public view and owner details show the published date; Explore
  cards do not, to keep cards simple.
- **My Recipes**: gains the visibility label only; no visibility filter is added (no requirement asks
  for one).
- **Search scope**: name only (FR-EXP-02); ingredient-based search is excluded (requirements §8).
- **Search engines and previews**: no search-engine indexing or link-preview metadata work is
  included; hosting is out of scope for the current stage (requirements §9).
- **Search performance**: discovery and visibility queries are indexed so SC-003 holds (NFR-PERF-02);
  the method is chosen at planning.
