---

description: "Task list for feature 007 — Public User Profiles"
---

# Tasks: Public User Profiles

**Input**: Design documents from `specs/007-public-profiles/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/profiles-api.md](contracts/profiles-api.md),
[contracts/ui-screens.md](contracts/ui-screens.md), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III).
- Each story starts with its tests, and they must fail before that story's implementation tasks
  are done.
- Backend integration tests use Testcontainers (`test` profile) and `MutableTestClock`, as in
  features 003–006. Never use `@DirtiesContext`.

**Organization**: Tasks are grouped by user story (spec.md):
- **US1**: view a creator's public profile (P1)
- **US2**: reach a profile from a recipe (P1)
- **US4**: profiles stay accurate (P1)
- **US3**: my own profile and the Profile destination (P2)

Phases follow priority, so US4 (P1) comes before US3 (P2).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (a different file, and no dependency on an unfinished task).
- **[Story]**: The user story the task belongs to.
- Paths are from the repository root. Two abbreviations are used:
  - `…/cooknote/` means `backend/src/main/java/com/nikhilamin/cooknote/`;
  - `…/cooknote-test/` means `backend/src/test/java/com/nikhilamin/cooknote/`.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm a green baseline on the feature branch. There are no new dependencies or
settings (research R15).

- [X] T001 On branch `007-public-profiles`, run:
  - `.\mvnw verify` in `backend/`;
  - `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`.

  Record any pre-existing failure verbatim before changing code.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Every story needs these:
- the V9 index;
- the `profile` package skeleton (errors, DTOs, list query, query repository);
- test helpers;
- the frontend API module and the `fromProfile` navigation state.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

### Tests for the foundation

- [X] T002 [P] Extend `…/cooknote-test/shared/config/FlywayMigrationIT.java`: the schema is at
  version 9; index `recipe_owner_public_published_idx` exists on `recipe` with columns
  `owner_id, published_at DESC, id DESC` and the partial predicate `visibility = 'PUBLIC'`
  (data-model.md "Migration V9").
- [X] T003 [P] Create `…/cooknote-test/profile/ProfileRecipesQueryTest.java`: data-model.md
  `ProfileRecipesQuery.size` (default 20; 0 and 51 refused with a `size` `OUT_OF_RANGE` field error;
  1 and 50 accepted) and `ProfileRecipesQuery.cursor` (absent accepted; garbage refused with a
  `cursor` `INVALID` field error; a cursor from `KeysetCursor.encode` round-trips); both errors
  reported together; `toString` holds no user data.

### Implementation for the foundation

- [X] T004 Create `backend/src/main/resources/db/migration/V9__recipe_owner_public_index.sql` per
  data-model.md "Migration V9" (`recipe_owner_public_published_idx`). Header comment in the style of
  V7 (feature, data-model reference, research R6).
- [X] T005 [P] Create `…/cooknote/profile/ProfileErrors.java` with `ProfileNotFoundException` (404,
  `PROFILE_NOT_FOUND`, "This profile could not be found.") extending `ApiProblemException`
  (contracts/profiles-api.md "Error codes", style of `RecipeErrors`).
- [X] T006 [P] Create DTO records `…/cooknote/profile/dto/ProfileSummary.java` with data-model.md
  `ProfileSummary.username` and `ProfileSummary.publishedRecipeCount` (`long`), and
  `…/cooknote/profile/dto/ProfileRecipesPage.java` (`List<PublicRecipeSummary> items`, nullable
  `nextCursor`) per contracts/profiles-api.md. `toString` without recipe content.
- [X] T007 [P] Create `…/cooknote/profile/ProfileRecipesQuery.java` (record `@Nullable KeysetCursor
  cursor`, `int size`; `static of(String cursor, Integer size)`) implementing data-model.md
  `ProfileRecipesQuery.cursor` and `ProfileRecipesQuery.size` with `ValidationFailedException`,
  as `ExploreQuery` does (research R7).
- [X] T008 Create `…/cooknote/profile/ProfileQueryRepository.java` (`JdbcClient`, package-private):
  - `Optional<ProfileRow> find(String username)`: one statement returning the user's ID, data-model.md
    `ProfileSummary.username` and `ProfileSummary.publishedRecipeCount` (scalar sub-select), matched
    by `lower(u.username) = lower(:username) AND u.role = 'USER'` (research R3, R4, R5);
  - `List<ProfileRecipeRow> recipesPage(UUID ownerId, ProfileRecipesQuery query)`: data-model.md
    `ProfileRecipeCard` rows (`owner_id = :owner AND visibility = 'PUBLIC'`, keyset
    `(published_at, id) < (:afterTime, :afterId)`, `ORDER BY published_at DESC, id DESC LIMIT
    size + 1`), with `Recipe.totalMinutes` for the total and the published time for the cursor.
    Bind times as in `RecipeQueryRepository.explorePage`. Make `Recipe.totalMinutes` public if it
    is not.
- [X] T009 Create `…/cooknote-test/profile/ProfileTestSupport.java` (reusing `RecipeTestSupport`):
  register a user, create a public or private recipe for them with a given `published_at`, rename a
  user, delete an account, and call both profile endpoints without a session.
- [X] T010 [P] Create `frontend/src/features/profile/profileApi.ts` with `getProfile(username)` and
  `listProfileRecipes(username, cursor?)` (size 20) and types per contracts/profiles-api.md, using the
  existing API client and outcome style of `exploreApi.ts`; `PROFILE_NOT_FOUND` mapped to a
  `not-found` outcome. Create `frontend/src/features/profile/profileApi.test.ts`: URLs with the
  username encoded, 200, 404 `PROFILE_NOT_FOUND`, 400, network failure.
- [X] T011 [P] Create `frontend/src/features/profile/fromProfile.ts` (state `{ fromProfile:
  username }`, `openedFromProfile(state): string | null`, validating the value against the username
  rule) and `frontend/src/features/profile/testData.ts` (summaries and cards for tests), in the style
  of `features/saved/fromSaved.ts` and `testData.ts`.

**Checkpoint**: `.\mvnw verify` and `npm test` pass.

---

## Phase 3: User Story 1 - View a creator's public profile (Priority: P1) 🎯 MVP

**Goal**: Anyone opens `/cooks/{username}` and sees the username, avatar, published-recipe count and
public recipes, newest first, with paging and every state.

**Independent Test**: A publishes two recipes and keeps one private; signed out, A's profile shows
"2 published recipes" and exactly those two, newest first; an unknown username shows "Profile not
found".

### Tests for User Story 1 ⚠️ (write first; they must fail)

- [X] T012 [P] [US1] Create `…/cooknote-test/profile/ProfileApiIT.java` per quickstart SC-004 and
  SC-005:
  - summary without a session → 200 with exactly `username` and `publishedRecipeCount`; a path in
    different letter case returns the stored case;
  - 404 `PROFILE_NOT_FOUND` on both endpoints for an unknown username, malformed values (`ab`,
    31 characters, `a-b`, `a.b`), a reserved name (`admin`) and a deleted account; every such body
    has the same members and the same `status`, `code`, `title` and `detail`, and only `instance`
    (the request path) differs (data-model.md I-3);
  - a path with an encoded null (`%00`): refused with a 4xx before or at the controller, never 200,
    and the body contains no profile data (whatever layer rejects it; assert the status class, not
    the code);
  - list: items have exactly the `PublicRecipeSummary` members; no response body contains the
    user's internal ID or a private recipe's ID or name;
  - bad `cursor`/`size` → 400 `VALIDATION_FAILED` for an existing profile, 404 for a missing one;
  - `Cache-Control: no-store`;
  - `POST`/`PUT`/`DELETE` on both paths without a session or CSRF token → 403 (CSRF is checked
    first), and the recipe and account rows are unchanged.
- [X] T013 [P] [US1] Create `…/cooknote-test/profile/ProfileListIT.java` (order and paging parts):
  only public recipes listed and counted; order `published_at DESC, id DESC` with ties broken by ID;
  `size=3` pages return every public recipe exactly once; `nextCursor` null on the last page; a user
  with only private recipes → count 0 and no items; other users' recipes never listed.
- [X] T014 [P] [US1] Create `…/cooknote-test/profile/ProfilePerformanceIT.java` per quickstart
  SC-002: 100,000 recipes, 1,000 public for one user; summary and first, middle and last pages under
  1 s at the 95th percentile of 20 runs; `EXPLAIN` of the list uses
  `recipe_owner_public_published_idx`.
- [X] T015 [P] [US1] Create `frontend/src/features/profile/Avatar.test.tsx`: data-model.md
  `Avatar.character` (upper-cased first character for a letter, a digit and `_`); data-model.md
  `Avatar.colourPair` (same username → same pair across renders; letter case of the username does
  not change it); `aria-hidden="true"`; each of the three pairs has contrast ≥ 4.5:1 computed in
  the test (research R9).
- [X] T016 [P] [US1] Create `frontend/src/features/profile/ProfileView.test.tsx`: loading text;
  header with avatar, `h1` showing the API's username (not the address's letter case) and count
  wording for 0, 1 and many; cards with name link carrying `fromProfile` state, classification in
  words, total time, and no creator line; empty-state text; Load more, polite "{n} more recipes
  loaded" announcement and end-of-list message; error with Try again keeping loaded cards; a 404 on
  either request shows "Profile not found" with Go to Explore (contracts/ui-screens.md).
- [X] T017 [P] [US1] Create `frontend/src/features/profile/PublicProfilePage.test.tsx`: reads
  `:username`; a value breaking the username rule shows not found without any request; page title
  "{username} — CookNote".
- [X] T018 [P] [US1] Extend `frontend/src/auth/returnTo.test.ts`: `/cooks/asha_k` allowed;
  `/cooks/a`, `/cooks/a-b`, `/cooks/asha/x` and `/cooks/` refused.

- [X] T019 [P] [US1] Create `…/cooknote-test/profile/ProfileServiceTest.java` (Mockito, no Spring
  context): for malformed values (`ab`, 31 characters, `a-b`, empty) both `summary` and `recipes`
  throw `ProfileNotFoundException` and never call `ProfileQueryRepository` (research R3); a valid
  username with no row throws the same exception; `recipes` builds `nextCursor` from the last row of
  a `size + 1` result and returns `null` when there is no extra row.

### Implementation for User Story 1

- [X] T020 [US1] Create `…/cooknote/profile/ProfileService.java` (read-only transactions):
  `summary(String username)` and `recipes(String username, ProfileRecipesQuery query)`. Both first
  check `UsernamePolicy.isValid` and throw `ProfileNotFoundException` without a query when it fails
  (research R3), then `find`; `recipes` builds `nextCursor` from the last row's published time and ID
  as `PublicRecipeService.explore` does.
- [X] T021 [US1] Create `…/cooknote/profile/ProfileController.java` at
  `/api/v1/public/profiles`: `GET /{username}` and `GET /{username}/recipes` (`cursor`, `size`) with
  `Cache-Control: no-store`; resolve the profile before validating paging (404 before 400); OpenAPI
  `@Tag(name = "Profiles")` and `@Operation` summaries saying no sign-in is needed. No
  `SecurityConfig` change (contracts/profiles-api.md).
- [X] T022 [P] [US1] Create `frontend/src/features/profile/Avatar.tsx` implementing data-model.md
  `Avatar.character` and `Avatar.colourPair` (research R9), and `frontend/src/features/profile/profile.css`
  (Warm Cookbook; avatar circle with the 1 px Forest Green border on the sage pair; header layout;
  wrapping long usernames and names; 44 px targets).
- [X] T023 [US1] Create `frontend/src/features/profile/ProfileView.tsx` (props: `username`,
  optional `emptyText`, optional `children` rendered under the header): loads `getProfile` and
  `listProfileRecipes` in parallel, pages with Load more and `components/useInfiniteScroll`, focus and
  announcements as `ExplorePage`, every state in contracts/ui-screens.md "Public profile".
- [X] T024 [US1] Create `frontend/src/features/profile/PublicProfilePage.tsx` (`/cooks/:username`,
  username-rule check before rendering `ProfileView`, page title) and wire it: route under
  `OpenLayout` in `frontend/src/App.tsx`; `/cooks/<username>` pattern in
  `frontend/src/auth/returnTo.ts` (research R14).

**Checkpoint**: US1 works on its own; T012–T019 pass.

---

## Phase 4: User Story 2 - Reach a profile from a recipe (Priority: P1)

**Goal**: The creator's username on the public recipe view, Explore cards and Saved cards links to
the profile; recipes opened from a profile offer a way back.

**Independent Test**: A publishes a recipe, B saves it; A's username on the recipe view, the Explore
card and the Saved card each opens A's profile; the card name still opens the recipe.

### Tests for User Story 2 ⚠️ (write first; they must fail)

- [X] T025 [P] [US2] Create `frontend/src/features/profile/CreatorLink.test.tsx`: renders "by" and a
  link to `/cooks/{username}` with accessible name "{username}, view profile" (contains the visible
  text); username with `_` encoded correctly.
- [X] T026 [P] [US2] Extend `frontend/src/features/explore/ExplorePage.test.tsx` and
  `frontend/src/features/saved/SavedPage.test.tsx`: each card has a separate creator link to the
  creator's profile, and the name link still opens the recipe.
- [X] T027 [P] [US2] Extend `frontend/src/features/recipes/PublicRecipeView.test.tsx`: creator link
  present; with state `{ fromProfile: 'asha' }` the way back is "Back to asha's profile" →
  `/cooks/asha`; Saved and Explore ways back unchanged.
- [X] T028 [P] [US2] Extend `frontend/src/features/recipes/RecipeUnavailable.test.tsx`: "Back to
  {username}'s profile" when opened from a profile; Saved and Explore cases unchanged (spec US4
  scenario 5).

### Implementation for User Story 2

- [X] T029 [P] [US2] Create `frontend/src/features/profile/CreatorLink.tsx` per research R12 and
  contracts/ui-screens.md "Creator links" (44 px target via padding, not by enlarging the text).
- [X] T030 [US2] Use `CreatorLink` in `frontend/src/features/explore/ExploreCard.tsx`,
  `frontend/src/features/saved/SavedCard.tsx` and `frontend/src/features/recipes/PublicRecipeView.tsx`
  in place of the plain username.
- [X] T031 [US2] Add the profile way back to `frontend/src/features/recipes/PublicRecipeView.tsx` and
  `frontend/src/features/recipes/RecipeUnavailable.tsx` using `openedFromProfile` (research R13),
  checked before the Saved and Explore cases.

**Checkpoint**: US1 and US2 work; T025–T028 pass.

---

## Phase 5: User Story 4 - Profiles stay accurate (Priority: P1)

**Goal**: Publishing, making private, deleting, renaming and account deletion show on the profile at
the next load; nothing stale or private ever appears.

**Independent Test**: A publishes, makes private, deletes, renames and deletes the account; after
each step the profile's list and count match A's public recipes exactly, the old name is not found
after the rename, and the profile is not found after deletion.

### Tests for User Story 4 ⚠️ (write first; they must fail if anything were stored or cached)

- [X] T032 [P] [US4] Extend `…/cooknote-test/profile/ProfileListIT.java` per quickstart SC-003 and
  SC-006:
  - make-public adds the recipe first and raises the count; make-private and delete remove it and
    lower the count; making it public again lists it first with its new published time;
  - after a rename, both endpoints answer 404 for the old name and work for the new one, and
    `creatorUsername` on every item is the new name; recipe IDs are unchanged and
    `GET /api/v1/public/recipes/{id}` still answers 200;
  - a page loaded before a make-private, followed by the next page with its cursor, neither repeats
    nor skips a public recipe and never returns the private one.
- [X] T033 [P] [US4] Extend `…/cooknote-test/account/AccountDeletionIT.java`: after account deletion
  both profile endpoints answer 404 `PROFILE_NOT_FOUND` with the same members, `status`, `code`,
  `title` and `detail` as for a never-existing username; only `instance` differs (FR-012, SC-004,
  data-model.md I-3).

### Implementation for User Story 4

- [X] T034 [US4] Confirm no code change is needed: profiles are derived at read time (research R5,
  R8). If T032 or T033 fails, fix `…/cooknote/profile/ProfileQueryRepository.java` so both queries
  read live `user_account` and `recipe` rows; record the outcome in this task.
  **Outcome**: no code change needed; T032 and T033 passed against the read-time queries.

**Checkpoint**: T032–T033 pass.

---

## Phase 6: User Story 3 - My own profile and the Profile destination (Priority: P2)

**Goal**: Profile replaces Account in the signed-in navigation and opens `/profile`: the user's own
public profile plus Account settings and Log out.

**Independent Test**: Signed in as A, choose Profile: A's public profile with Account settings and Log
out; the navigation shows My Recipes, Explore, Saved, Add Recipe and Profile; signed-out navigation
has no Profile.

### Tests for User Story 3 ⚠️ (write first; they must fail)

- [X] T035 [P] [US3] Create `frontend/src/features/profile/PersonalProfilePage.test.tsx`: renders
  `ProfileView` for the auth context's username; Account settings link to `/account`; Log out signs
  out through `useLogOut` and shows its failure message on error; owner empty text "You haven't
  published any recipes yet."; page title "Your profile — CookNote"; after the auth username changes
  the view loads the new name.
- [X] T036 [P] [US3] Extend `frontend/src/components/AppNav.test.tsx` (Profile last, link to
  `/profile`, no Account entry; `aria-current="page"` on `/profile`, `/account`, `/account/password`
  and `/account/delete`) and `frontend/src/components/OpenLayout.test.tsx` (expects Profile, not
  Account, for signed-in users; signed-out navigation unchanged).
- [X] T037 [P] [US3] Extend `frontend/src/auth/returnTo.test.ts` (`/profile` allowed) and
  `frontend/src/features/account/AccountSettingsPage.test.tsx` (Log out still works and still
  reports failure, now through `useLogOut`).

### Implementation for User Story 3

- [X] T038 [US3] Create `frontend/src/features/account/useLogOut.ts` with the log-out logic and
  failure message moved out of `frontend/src/features/account/AccountSettingsPage.tsx`, and use it
  there with no visible change (research R11).
- [X] T039 [US3] Create `frontend/src/features/profile/PersonalProfilePage.tsx` per
  contracts/ui-screens.md "Personal profile": `ProfileView` for the auth username with the owner
  empty text, and below the header the Account settings link and the Log out button.
- [X] T040 [US3] Wire up: `/profile` under `RequireAuth` in `frontend/src/App.tsx`; Account → Profile
  (`/profile`, same icon, current on `/account*` too) in `frontend/src/components/AppNav.tsx` (update
  its doc comment); `/profile` in `frontend/src/auth/returnTo.ts`.

**Checkpoint**: All four stories work; T035–T037 pass.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Logging, API docs, end-to-end journeys, accessibility and documentation across stories.

- [X] T041 [P] Extend `…/cooknote-test/shared/security/SensitiveLoggingIT.java`: a unique marker in a
  public recipe's name is absent from logs while both profile endpoints are read (FR-017).
- [X] T042 [P] Extend `…/cooknote-test/shared/web/ApiDocsIT.java`: both profile operations are
  documented under the "Profiles" tag.
- [X] T043 Update `frontend/e2e/helpers.ts`: `'Profile'` replaces `'Account'` in `navLink`'s names;
  add `openAccountSettings(page)` (Profile → Account settings) and `openProfile(page, username)`.
  Update `frontend/e2e/account-journey.spec.ts` (three places) and `frontend/e2e/keyboard.spec.ts`
  to reach Account settings through Profile.
- [X] T044 Create `frontend/e2e/public-profiles.spec.ts` per quickstart SC-001 and SC-006: signed out,
  recipe → creator link → profile within 2 s (timed); creator links on an Explore card and a Saved
  card open the profile; a private recipe is not listed or counted; after a rename the old address
  shows "Profile not found" and the new one works; a recipe opened from a profile offers Back to the
  profile.
- [X] T045 Extend `frontend/e2e/accessibility.spec.ts` and `frontend/e2e/keyboard.spec.ts` per
  quickstart SC-007: zero axe violations on a profile with recipes, an empty profile, not found and
  `/profile`; keyboard-only: creator link → profile → recipe → back, Profile in the navigation →
  Account settings, Log out.
- [X] T046 [P] Update `README.md` (public profiles, routes, endpoints) and `CLAUDE.md` "Current state"
  (feature 007: `profile` package, endpoints, migration `V9`, `/cooks/:username` and `/profile`,
  `features/profile`, Profile replaces Account in the navigation, Log out also on `/profile`).
- [X] T047 Run everything in quickstart.md "Automated checks": `.\mvnw verify` (includes Spotless),
  `npm run lint`, `npm run format:check`, `npm test`, `npm run build`, and `npm run test:e2e` with
  the app running. Report results verbatim; fix failures before reporting done.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Setup; blocks every story. T004 before T008; T005–T008 before
  T009.
- **US1 (Phase 3)**: after Foundational.
- **US2 (Phase 4)**: after Foundational; links need the `/cooks/:username` route (T024) to be useful
  end to end, but component work and tests can start after Phase 2.
- **US4 (Phase 5)**: after US1 backend (T020–T021).
- **US3 (Phase 6)**: after US1 frontend (T023, `ProfileView`).
- **Polish (Phase 7)**: after all stories.

### Within each story

- Tests first; they must fail.
- Backend: query/validation → service → controller. Frontend: component → screen → wiring.

### Parallel Opportunities

- Phase 2: T002, T003, T005–T007, T010, T011 in parallel; then T004 → T008 → T009.
- US1: test tasks T012–T019 in parallel; T022 in parallel with the backend tasks T020–T021.
- US2: T025–T028 in parallel; T029 in parallel with them.
- US4: T032 and T033 in parallel.
- US3: T035–T037 in parallel; T038 in parallel with T035.
- Polish: T041, T042 and T046 in parallel.

---

## Parallel Example: User Story 1

```text
Task: "Create ProfileApiIT in …/cooknote-test/profile/ProfileApiIT.java"
Task: "Create ProfileListIT (order and paging) in …/cooknote-test/profile/ProfileListIT.java"
Task: "Create Avatar.test.tsx in frontend/src/features/profile/"
Task: "Create ProfileView.test.tsx in frontend/src/features/profile/"
```

## Parallel Example: User Story 2

```text
Task: "Create CreatorLink.test.tsx in frontend/src/features/profile/"
Task: "Extend ExplorePage.test.tsx and SavedPage.test.tsx with creator links"
Task: "Extend PublicRecipeView.test.tsx and RecipeUnavailable.test.tsx with Back to profile"
```

---

## Implementation Strategy

### MVP first (User Story 1)

1. Phase 1 and Phase 2.
2. Phase 3 (US1): profiles are viewable at `/cooks/{username}`.
3. Stop and validate US1 with its tests. US2 should ship in the same pull request, since without it
   profiles are reachable only by typing the address.

### Incremental delivery

1. Foundation → US1 (profile screen) → US2 (creator links) → US4 (accuracy, mostly tests) → US3
   (personal profile and navigation) → Polish.
2. Run the story's tests at each checkpoint; the feature is mergeable only after Phase 7 (T047).

---

## Notes

- [P] tasks touch different files and depend on no unfinished task.
- Every task traces to spec FRs through plan.md and research.md.
- Commit only when the owner asks.
- Never build excluded items: profile pictures, bios or other editable fields, followers, profile
  view counts, a profile sharing control, username history or redirects, search or filters on the
  profile.
