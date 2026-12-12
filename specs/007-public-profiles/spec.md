# Feature Specification: Public User Profiles

**Feature Branch**: `007-public-profiles`

**Created**: 2026-12-12

**Status**: Draft

**Input**: User description: "Feature 007: public user profiles"

**Traces to**: FR-PRF-01 to FR-PRF-04; FR-PUB-03, FR-PUB-04, FR-PUB-06 (profile parts, deferred by
feature 005); FR-EXP-08 (visit creator profiles, deferred by feature 005); FR-AUTH-07; FR-AUTH-17
(profile part); FR-NAV-01, FR-NAV-02 (Profile destination); FR-NAV-03 screens 11 and 12; BR-01,
BR-02, BR-06, BR-10; requirements §2 (anonymous visitors browse public profiles); NFR-SEC-03,
NFR-SEC-04, NFR-SEC-07, NFR-SEC-08, NFR-SEC-10; NFR-PERF-01, NFR-PERF-02; NFR-A11Y-01; requirements
§6.5; Constitution principles II, III, IV, VI; ADR-0014.

## Scope

**In scope**: a public profile for each user, open to everyone without signing in, showing the
username, a generated avatar, the number of published recipes and the list of published recipes;
links from the creator's username on public recipes, Explore cards and Saved cards to that profile;
the personal profile screen and the Profile destination of the signed-in navigation; keeping
profiles in step with publishing, making private, recipe deletion, username change and account
deletion.

**Out of scope for this feature** (delivered by later features):

- Recipe photos (§3.5): profile cards show no thumbnail until the photo feature adds one.
- Admin area (§3.10), including whether administrator accounts have a public profile.

**Never built** (requirements §8): profile-picture uploads; bios, links or any other editable profile
field (the username is the only public name, FR-AUTH-07); followers, following, messaging or feeds;
likes, ratings, reviews, comments or save counts on profiles; reporting or moderating profiles;
profile view statistics.

## Clarifications

### Session 2026-12-12

- Q: What identifies a profile in its address? → A: The current username; after a rename the old
  address stops working, with no redirect or username history (FR-001).
- Q: What does the Profile destination show the signed-in user? → A: Their own public profile exactly
  as others see it, plus links to Account settings and Log out; nothing owner-only (FR-013).
- Q: Should profile addresses sit under a fixed prefix (like `/cooks/ravi`) or at the top level
  (like `/ravi`)? → A: Under a fixed prefix, chosen at planning; the username rules and reserved
  names (FR-AUTH-05) are unchanged (FR-001).

## User Scenarios & Testing *(mandatory)*

Actors: an **anonymous visitor**, who is not signed in; a **signed-in user** (`USER` role) browsing
other users' public recipes; and a **creator**, the signed-in owner of recipes, some of them public.

### User Story 1 - View a creator's public profile (Priority: P1)

A visitor reads a public recipe they like and wants to see what else its creator has published.
They select the creator's username and arrive at the creator's profile: the username, an avatar
made from its first character, how many recipes the creator has published, and those recipes,
newest first. They open one and read it.

**Why this priority**: The profile screen is the core of the feature (FR-PRF-01, FR-NAV-03 screen
11); everything else links to it or keeps it accurate.

**Independent Test**: User A publishes two recipes and keeps one private. Without signing in, open
A's profile and confirm it shows A's username, an avatar with A's first character, "2 published
recipes", and exactly the two public recipes, newest published first; open one and see its public
view.

**Acceptance Scenarios**:

1. **Given** a user with public recipes, **When** anyone opens their profile, signed in or not,
   **Then** they see the username as the user typed it, a generated avatar showing its first
   character, the number of published recipes, and the published recipes (FR-PRF-01, FR-PUB-03,
   FR-PUB-04).
2. **Given** a profile's recipe list, **When** it is shown, **Then** each card shows the recipe's
   name, Veg or Non-veg in words, and total time or "Not specified", ordered by published time, most
   recent first, and selecting a card opens the recipe.
3. **Given** a user with private recipes, **When** anyone opens their profile, including the user
   themselves, **Then** the private recipes are neither listed nor counted (FR-PRF-02).
4. **Given** a user with no public recipes, **When** their profile is opened, **Then** it shows the
   username, avatar and "0 published recipes" with a friendly message that nothing has been published
   yet.
5. **Given** a user with more published recipes than fit on one page, **When** the visitor reaches
   the end of the list, **Then** more are loaded from the server in the same way as Explore
   (automatic on mobile widths, with an always-available Load more control).
6. **Given** a username that belongs to no account, **When** someone opens its profile address,
   **Then** they see a friendly "profile not found" message with a link to Explore.

---

### User Story 2 - Reach a profile from a recipe (Priority: P1)

Wherever a public recipe shows its creator's username — on the recipe's public view, on Explore
cards and on Saved cards — the username is a link to the creator's profile.

**Why this priority**: Profiles are found through recipes (FR-PRF-03, FR-EXP-08); without these
links nobody would reach a profile except by typing its address.

**Independent Test**: User A publishes a recipe; user B saves it. Select A's username on the recipe's
public view, on its Explore card and on its Saved card, and confirm each opens A's profile; confirm
the recipe card itself still opens the recipe.

**Acceptance Scenarios**:

1. **Given** a public recipe's public view, **When** a visitor selects the creator's username,
   **Then** the creator's profile opens (FR-PRF-03).
2. **Given** an Explore card or a Saved card, **When** the user selects the creator's username,
   **Then** the creator's profile opens; selecting the rest of the card still opens the recipe
   (FR-EXP-08).
3. **Given** a keyboard or screen-reader user on a card, **When** they move through it, **Then** the
   recipe link and the creator link are separate, each reachable and announced with a name that says
   where it goes.

---

### User Story 3 - My own profile and the Profile destination (Priority: P2)

A signed-in creator chooses **Profile** in the main navigation. They see their own public profile exactly
as others see it, and from there reach Account settings, Change password, Delete account and Log
out.

**Why this priority**: The Profile destination completes the four-destination navigation
(FR-NAV-01) and provides screen 12 (personal profile); it depends on the public profile existing.

**Independent Test**: Sign in as A, choose Profile in the navigation, confirm the personal profile
is shown and that Account settings, Change password, Delete account and Log out are each reachable
from it; confirm the navigation shows My Recipes, Explore, Saved and Profile plus the Add Recipe
action.

**Acceptance Scenarios**:

1. **Given** a signed-in user, **When** they look at the main navigation, **Then** it offers My
   Recipes, Explore, Saved and Profile as destinations, plus the Add Recipe action, which is not a
   destination (FR-NAV-01).
2. **Given** a signed-in user, **When** they choose Profile, **Then** their personal profile opens
   (FR-NAV-03 screen 12) as described in FR-013.
3. **Given** the personal profile, **When** the user wants to change account settings or log out,
   **Then** Account settings (with Change password and Delete account) and Log out are reachable
   from it.
4. **Given** an anonymous visitor, **When** they look at the navigation, **Then** no Profile
   destination is offered.

---

### User Story 4 - Profiles stay accurate (Priority: P1)

The creator publishes a recipe, makes one private, deletes one, changes their username, or deletes
their account. Their profile reflects each change straight away, for everyone.

**Why this priority**: A profile that showed a private recipe would break FR-PRF-02 and FR-PUB-06;
privacy must win over the profile.

**Independent Test**: As A, publish a recipe and confirm it appears on A's profile and the count
rises; make it private and confirm it disappears and the count falls; delete another; change A's
username and confirm the profile shows the new name and attribution links lead to it; delete A's
account and confirm the profile is not found.

**Acceptance Scenarios**:

1. **Given** a creator's profile, **When** they publish a recipe, **Then** it appears on their
   profile, first in the list, and the count rises by one (FR-PUB-03).
2. **Given** a recipe on a profile, **When** its creator makes it private or deletes it, **Then** the
   next load of the profile neither lists nor counts it (FR-PUB-06, FR-PRF-02).
3. **Given** a creator, **When** they change their username, **Then** their profile shows the new
   username and avatar, every attribution link on their recipes leads to the profile, and their
   recipe links keep working (FR-PRF-04, BR-02). The profile's address changes to the new username;
   the old address no longer opens it (FR-001).
4. **Given** a creator, **When** they delete their account, **Then** their profile is no longer found
   by anyone (FR-AUTH-17).
5. **Given** a recipe on a profile list that a visitor has already loaded, **When** it has since
   become private or been deleted and the visitor opens it, **Then** they are told it is no longer
   available and offered a way back.

---

### Edge Cases

- **Letter case in the address**: a profile address that differs from the username only in letter
  case opens the same profile, and the username is shown as the user typed it (FR-AUTH-04).
- **Username that matches a screen name** (for example `explore` or `saved`): its profile opens under
  the profile prefix like any other; the screen of the same name is unaffected.
- **Malformed address** (characters or a length a username cannot have): answered as "profile not
  found", the same as an unknown username.
- **Deleted account and never-existing username**: give the same "profile not found" response, so a
  visitor cannot tell which applies.
- **Username changed while a visitor is reading the profile**: loading more recipes is answered as
  "profile not found" (FR-001); already loaded recipes stay readable while they are public.
- **Count and list during paging**: the count is correct when the profile loads; if recipes are
  published, made private or deleted while the visitor pages, no recipe is repeated or skipped and no
  private recipe is shown.
- **Published times identical**: ordered by a stable tie-break so paging never repeats or skips a
  recipe.
- **Avatar character**: a username can start with a letter, a digit or an underscore; the avatar
  shows that character (letters in upper case). Two usernames with the same first character may have
  the same avatar; the username next to it tells them apart.
- **Owner opens a recipe from their own profile**: they get their recipe details with controls, as
  with every other link to their recipe (feature 005, FR-010).
- **Profile of a user who only has private recipes**: shown with "0 published recipes"; nothing
  reveals that private recipes exist.
- **Many published recipes**: no limit; the list is paged on the server.
- **Long usernames and recipe names**: wrap on small screens without hiding text or causing
  horizontal scrolling.
- **Network failure while loading a profile or more recipes**: a friendly error with a retry; already
  loaded recipes stay on screen.

## Requirements *(mandatory)*

### Functional Requirements

**Public profile**

- **FR-001** (FR-PRF-01, FR-PRF-04, FR-PUB-04, BR-01): Anyone, without signing in, MUST be able to
  open the public profile of any existing user at an address that identifies the user by their
  current username, placed under a fixed prefix that no other screen uses, so that no username can
  clash with an existing or future screen's address and the username rules and reserved names
  (FR-AUTH-03, FR-AUTH-05) stay unchanged. The address MUST NOT contain the internal user
  identifier. After a username
  change, the profile is found only under the new username; addresses using the old username are
  answered as "profile not found" (FR-007), or open the profile of whoever later takes that username.
  No history of old usernames is kept and no redirect is offered.
- **FR-002** (FR-PRF-01, FR-AUTH-07): The profile MUST show the user's current username as they
  typed it; a generated avatar showing the username's first character (letters in upper case) on a
  background chosen from the Warm Cookbook palette, the same every time for the same username; the
  number of published recipes, in words that read correctly for 0, 1 and many; and the list of
  published recipes. The avatar MUST NOT be the only place the username appears.
- **FR-003** (FR-PRF-02, FR-PUB-06, NFR-SEC-10): The profile MUST list and count only recipes that are
  public at the moment it is loaded. Private and deleted recipes MUST never be listed, counted or
  otherwise revealed — to visitors, to other users, or to the owner viewing their own public profile.
- **FR-004** (FR-PUB-03, NFR-PERF-01): The profile's recipes MUST be ordered by published time, most
  recent first, with a stable tie-break. Ordering and paging MUST happen on the server; more recipes
  MUST load automatically at the end of the list on mobile widths, with an always-available Load
  more control that works with keyboard and assistive technology, as in Explore. No search, filter
  or other sort is offered.
- **FR-005** (FR-PUB-04): Each profile card MUST show the recipe's current name, classification in
  words, and total time or "Not specified", and MUST open the recipe through its stable link
  (BR-02). Cards on a profile do not repeat the creator's username.
- **FR-006** (BR-01, NFR-SEC-10, FR-AUTH-07): A profile MUST NOT expose anything about the account
  beyond the username, avatar, published-recipe count and public recipes: no internal identifier,
  role, sign-up or last-active time, number of private recipes, saved recipes or submission data.
- **FR-007** (FR-AUTH-17, BR-06): A profile address for an unknown username, a deleted account or a
  malformed value MUST show the same friendly "profile not found" message with a link to Explore,
  without revealing which case applies.
- **FR-008** (§6.5): The profile MUST show distinct states for loading, no published recipes, the end
  of the list, a recipe that has become unavailable since the list loaded (with a way back), not
  found, and errors with a retry.

**Links to profiles**

- **FR-009** (FR-PRF-03, FR-EXP-08): The creator's username MUST be a link to the creator's profile on
  a public recipe's public view, on Explore cards and on Saved cards. On cards, the creator link and
  the recipe link MUST be separate controls; selecting the creator link MUST NOT open the recipe.
- **FR-010** (FR-PRF-04, BR-02): After a username change, the profile, every attribution and every
  creator link MUST show and use the current username; recipe links MUST keep working unchanged.

**Keeping profiles accurate**

- **FR-011** (FR-PUB-03, FR-PUB-06, FR-REC-05): Publishing, making private and deleting a recipe MUST
  be reflected on the creator's profile list and count at the next load of the profile, for every
  viewer; the profile MUST hold no copy of recipe data.
- **FR-012** (FR-AUTH-17, BR-06): Deleting an account MUST remove its public profile in the same
  all-or-nothing operation as the rest of the account; the profile MUST be "not found" afterwards. No
  profile data is stored separately from the account and its recipes.

**Personal profile and navigation**

- **FR-013** (FR-NAV-03 screen 12): Choosing Profile MUST open the signed-in user's personal profile,
  which MUST show the user's own public profile exactly as others see it (FR-002 to FR-005), plus
  links to Account settings and Log out. It MUST NOT show any information that only the owner can
  see, such as private recipes or their number.
- **FR-014** (FR-NAV-01, FR-NAV-02): Profile MUST be added as a destination of the signed-in
  navigation, after Saved, following the FR-NAV-01 pattern on mobile widths and replacing the current
  Account entry. Account settings, Change password, Delete account and Log out MUST stay reachable
  from the personal profile and keep their existing addresses and behaviour. The signed-out
  navigation gains no Profile destination.

**Authorization, errors and logging**

- **FR-015** (BR-10, NFR-SEC-03): Public profiles MUST be readable without signing in and MUST be
  read-only; viewing a profile, including one's own, MUST grant no right to change anything. The
  personal profile MUST require a signed-in user and show only that user's own information. All
  checks MUST happen on the server.
- **FR-016** (NFR-SEC-04, ADR-0014): All input, including the profile address and paging parameters,
  MUST be validated on the server. Errors MUST use the project's standard error format with a stable
  error code per failure (for example profile not found, invalid paging).
- **FR-017** (NFR-SEC-07, NFR-SEC-08): Recipe content MUST NOT be written to logs. Profile reads are
  not individually logged beyond the existing request handling.

**Design and accessibility**

- **FR-018** (§6.5, NFR-A11Y-01): The public profile, the personal profile and the creator links MUST
  use the Warm Cookbook design and work on mobile and desktop widths. They MUST meet WCAG 2.2 AA: the
  username as the page's main heading; the avatar hidden from assistive technology because the
  username is already given in text; avatar colours with sufficient contrast; creator links whose
  accessible name says they open the creator's profile; keyboard access and visible focus; touch
  targets of at least 44 CSS px; and no information by colour alone.

### Key Entities

- **Public profile**: a read-only view of one user — current username, generated avatar, number of
  published recipes and those recipes, newest published first. Derived from the user account and
  their public recipes; not stored.
- **Avatar**: the first character of the username on a background colour chosen consistently from
  the username. Derived; not stored; no image upload.
- **User account** (existing, feature 002): unchanged; its username change and deletion now also change or remove the profile.
- **Recipe** (existing, features 003 to 005): unchanged; its public recipes appear on its owner's
  profile.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: From a public recipe, a visitor reaches the creator's profile in one action, and the
  profile with its first recipes appears within 2 seconds.
- **SC-002**: On a local machine with 1,000 public recipes for one user among 100,000 recipes in
  total, each profile page appears within 1 second of the request in 95% of runs.
- **SC-003**: In automated tests, a profile never lists or counts a private or deleted recipe, before
  or after any publish, make-private, delete or username-change operation.
- **SC-004**: In automated tests, immediately after an account is deleted, its profile is "not found"
  and the response cannot be told apart from that for a username that never existed.
- **SC-005**: In automated tests, no profile response contains an internal user identifier, a
  private recipe, or any account field other than the username.
- **SC-006**: In automated tests, after a username change every creator link on the user's public
  recipes, Explore cards and Saved cards leads to their profile, and every recipe link still works.
- **SC-007**: Automated accessibility checks report zero WCAG 2.2 AA violations on a profile with
  recipes, an empty profile, the not-found state and the personal profile, and each task in User
  Stories 1 to 3 can be completed using only the keyboard.

## Assumptions

- **Every user has a profile**: FR-PRF-01 says "each user"; a user with nothing published still has a
  profile showing "0 published recipes". Usernames are already discoverable at registration
  (availability check, FR-AUTH-06), so a profile for every user reveals nothing new.
- **Profile list tools**: newest published first only, paged like Explore (20 per page, automatic
  loading on mobile, Load more control). No search, filter or other sort, because no requirement asks
  for them.
- **Avatar look**: an upper-case character on a colour picked consistently from the username out of a
  small set of Warm Cookbook colours that meet contrast; the exact set is chosen at planning.
- **No "member since" date or other account detail** on the profile, because FR-PRF-01 lists exactly
  what is shown and the public view already hides account timestamps (feature 005, FR-009).
- **Profile cards omit the creator's username**, because every card on a profile has the same
  creator.
- **Explore and Saved cards keep their content**; only the creator's username becomes a link.
- **Account screens unchanged**: Account settings, Change password and Delete account keep their
  addresses; only their entry point moves from the navigation to the personal profile.
- **Administrator profiles**: only the `USER` role exists today; whether administrator accounts get a
  profile is decided by the admin feature.
- **No profile sharing control**: no requirement asks for one (FR-PUB-04 covers recipe links); the
  profile address can still be copied from the browser.
- **No profile view counts or logging of who viewed a profile**: they would be social metrics or
  sensitive data (requirements §8, NFR-SEC-08).
