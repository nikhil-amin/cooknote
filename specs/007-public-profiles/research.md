# Research: Public User Profiles

Decisions for [plan.md](plan.md). Each entry gives the decision, why, and what else was considered.
"Spec" means [spec.md](spec.md); "005 R*n*" and "006 R*n*" mean the research of
[feature 005](../005-publishing-explore/research.md) and [feature 006](../006-saved-recipes/research.md).

## R1. Where the code lives

- **Decision**: A new capability package `com.nikhilamin.cooknote.profile`: controller, service,
  query repository (`JdbcClient`), validated list query, errors and DTOs. It reads `user_account` and
  `recipe` in SQL, as `recipe` (Explore) and `bookmark` (Saved) already do, and reuses
  `recipe.dto.PublicRecipeSummary` for cards and `shared/web/KeysetCursor` for paging. It uses
  `account.UsernamePolicy.isValid` for the address check (R3). Dependencies point one way:
  `profile` → `recipe`, `account`; nothing depends on `profile`. It publishes and handles no events.
- **Rationale**: Constitution I (capability packages); §3.9 is its own capability. Profiles are
  read-only and derived (spec Key Entities), so the package owns no table.
- **Alternatives considered**: Inside `recipe` next to `PublicRecipeService`: `recipe` would start
  looking up accounts by username, which is account knowledge. Inside `account`: `account` would
  start listing recipes, and `account` → `recipe` would create a cycle with the existing SQL join the
  other way.

## R2. API shape

- **Decision**: Two anonymous, read-only endpoints
  ([contracts/profiles-api.md](contracts/profiles-api.md)):
  - `GET /api/v1/public/profiles/{username}` → `{ username, publishedRecipeCount }`;
  - `GET /api/v1/public/profiles/{username}/recipes?cursor&size` → `{ items, nextCursor }`, the
    Explore page shape (005 R7).

  The screen calls both in parallel on first load and only the second one for more pages.
- **Rationale**: Mirrors Explore, so paging, cursor errors and the frontend infinite-scroll code are
  reused unchanged. The count is not recomputed for every page. Both live under `/api/v1/public/**`,
  which `SecurityConfig` already permits for `GET` only (005 R5), so no security change is needed and
  unsafe methods stay closed.
- **Alternatives considered**: One endpoint returning the summary plus the first page, with a cursor
  for the rest: two response shapes for one URL and a count recomputed on every page. Adding an
  `owner` filter to the Explore endpoint: Explore would accept usernames, and the profile would still
  need a separate count and "not found" answer.

## R3. Finding the user from the address

- **Decision**: The `{username}` path value is first checked with `UsernamePolicy.isValid`
  (`^[A-Za-z0-9_]{3,30}$`). A value that fails is answered 404 `PROFILE_NOT_FOUND` without a
  database query. Otherwise the user is found with `lower(u.username) = lower(:username)`, which uses
  the existing unique index `user_account_username_lower_uq` (002). Unknown usernames, deleted
  accounts, reserved names (they can never exist, FR-AUTH-05) and malformed values all get the same
  404 body (spec FR-007, SC-004). The response carries the username as stored, so `/cooks/ASHA` shows
  "asha" (spec Edge Cases).
- **Rationale**: Case-insensitive uniqueness is already the account rule (FR-AUTH-04). Answering
  malformed values the same way as unknown ones gives no hint about which case applies and stops
  odd input before SQL. Usernames are already discoverable through the availability check
  (FR-AUTH-06), so a public 404/200 reveals nothing new (spec Assumptions).
- **Alternatives considered**: 400 for malformed values: tells visitors the value can't be a
  username, which is harmless but differs from the spec's single "not found" state. Redirecting to
  the canonical letter case: an extra round trip for no user benefit.

## R4. Which accounts have a profile

- **Decision**: The lookup also requires `u.role = 'USER'`. Today that is every account (V2 allows
  only `USER`), so behaviour is unchanged; when the admin feature adds `ADMIN`, administrator
  accounts answer `PROFILE_NOT_FOUND` until that feature decides otherwise (spec Assumptions).
- **Rationale**: Safe by default (Constitution IV): a later role cannot get a public page by
  accident. One predicate, no new data.
- **Alternatives considered**: No role filter: administrator usernames would become publicly
  confirmable the day the admin feature lands, before anyone decided that.

## R5. The published-recipe count

- **Decision**: One statement finds the user and counts their public recipes:
  `SELECT u.username, (SELECT count(*) FROM recipe r WHERE r.owner_id = u.id AND r.visibility =
  'PUBLIC') ...`. The count is read at load time; the list is paged separately (spec Edge Cases:
  "the count is correct when the profile loads").
- **Rationale**: Nothing stored, so publishing, making private, deleting and account deletion can
  never leave a stale count (spec FR-011, FR-012). With R6's index the count is an index-only scan
  over one user's public rows.
- **Alternatives considered**: A stored counter on `user_account`: must be kept in step by every
  visibility change and deletion path, a second source of truth for no measurable gain at MVP scale.

## R6. Index for the profile list and count

- **Decision**: Migration `V9__recipe_owner_public_index.sql` adds
  `recipe_owner_public_published_idx ON recipe (owner_id, published_at DESC, id DESC) WHERE
  visibility = 'PUBLIC'` ([data-model.md](data-model.md)).
- **Rationale**: NFR-PERF-02 and SC-002. The list is "one owner's public recipes, newest published
  first, after a cursor"; this index answers it directly and serves the count. It is partial, so it
  holds only public rows.
- **Alternatives considered**: `recipe_public_published_idx` (005) filtered by owner: scans every
  public recipe newer than the cursor across all users, slow for a small creator among many
  recipes. `recipe_owner_updated_idx` (004): wrong order and includes private rows.

## R7. Paging

- **Decision**: Keyset paging exactly as Explore: `cursor` from `KeysetCursor` (`published_at`, `id`),
  `size` default 20, 1 to 50, one extra row fetched to know whether there is a next page. A
  validated `ProfileRecipesQuery` record rejects a bad cursor or size with 400 `VALIDATION_FAILED`
  naming the field (ADR-0014). Order `published_at DESC, id DESC` (stable tie-break).
- **Rationale**: Recipes published, made private or deleted while a visitor pages never cause a
  repeat or a skip (spec Edge Cases), which offset paging cannot promise. Same codec, same limits,
  same frontend hook as Explore and Saved.
- **Alternatives considered**: Offset paging like My Recipes: repeats or skips rows under change.

## R8. Username changes

- **Decision**: Nothing is stored about old usernames. After a rename, both endpoints answer 404 for
  the old name and work for the new one; a visitor paging an old address sees the "profile not
  found" state on the next page (spec FR-001, Clarifications). Creator links everywhere are built
  from the current username returned with each recipe (005 FR-009), so they follow a rename at the
  next load (FR-PRF-04).
- **Rationale**: Owner decision Q1 in the spec. No history table, no redirect.
- **Alternatives considered**: See spec Clarifications.

## R9. Avatar

- **Decision**: Generated in the browser by an `Avatar` component, nothing stored or served:
  - character: the username's first character, upper-cased (usernames are ASCII, so this is one
    character, a letter, digit or `_`);
  - colour: one of three Warm Cookbook pairs chosen by `(sum of the lowercase username's character
    codes) mod 3`, so the same username always gets the same colour:
    Forest Green `#244C3B` on Muted Sage `#DDE7D9`, Warm Ivory `#F8F6EF` on Forest Green `#244C3B`,
    Warm Ivory `#F8F6EF` on Charcoal `#343A35`; measured 7.60, 8.94 and 10.77 to 1, all above
    4.5:1. Muted Sage is only 1.18:1 against the Warm Ivory page, so the sage avatar gets a 1 px
    Forest Green border to keep its edge visible (the avatar is decorative, so this is for looks,
    not a WCAG 1.4.11 requirement);
  - `aria-hidden="true"`, because the username is the page's heading right next to it (spec
    FR-002, FR-018).
- **Rationale**: FR-PRF-01 asks only for a generated avatar from the first character; profile
  pictures are excluded (§8). A pure function is trivially testable (determinism and contrast are unit
  tested).
- **Alternatives considered**: Server-generated SVG: an extra endpoint and image handling for a
  letter in a circle. Colours outside the palette: §6.5 asks for the Warm Cookbook palette.

## R10. Screen addresses

- **Decision**: Public profile at **`/cooks/:username`** (under `OpenLayout`, like `/explore`).
  Personal profile at **`/profile`** (signed in only, under `SignedInLayout`). A `:username` value
  that fails the username rule shows the not-found state without calling the API.
- **Rationale**: The prefix keeps every username clear of every screen name (spec Clarifications).
  "Cooks" suits the cookbook voice and reads naturally in a shared link.
- **Alternatives considered**: `/u/:username`: terse and unclear to non-technical users.
  `/users/:username`: generic. `/profile/:username`: confusingly close to the personal `/profile`.

## R11. Personal profile

- **Decision**: `/profile` renders the same `ProfileView` as `/cooks/:username`, for the session's
  username, using the same public endpoints, plus an "Account settings" link (`/account`) and a
  **Log out** button. The log-out logic moves out of `AccountSettingsPage` into a shared
  `useLogOut` hook used by both screens; `/account` keeps its own Log out (spec FR-014: existing
  behaviour kept). The username comes from the auth context, which a username change already updates
  (`signedIn(newName)` in `AccountSettingsPage`).
- **Rationale**: Using the public endpoints guarantees the owner sees exactly what others see and
  nothing owner-only (spec FR-013, Clarifications Q2). No new API.
- **Alternatives considered**: A signed-in `/api/v1/profile` endpoint: a second code path that could
  drift from the public one, for no extra data. Redirecting `/profile` to `/cooks/<name>`: the
  account links and Log out would have to appear on the public screen conditionally.

## R12. Creator links

- **Decision**: A `CreatorLink` component renders `by <a href="/cooks/{username}">{username}</a>`
  with the accessible name "{username}, view profile" (contains the visible text, WCAG 2.5.3). It
  replaces the plain username on `PublicRecipeView`, `ExploreCard` and `SavedCard`. Cards already make
  only the recipe name a link, so the creator link is a separate control with no nesting (spec
  FR-009).
- **Rationale**: One component keeps the three places consistent and testable.
- **Alternatives considered**: Making whole cards clickable: would nest links and change Explore and
  Saved behaviour, which the spec keeps.

## R13. Ways back

- **Decision**: Profile cards open recipes with router state `{ fromProfile: username }`.
  `PublicRecipeView` then offers "Back to {username}'s profile", and `RecipeUnavailable` the same
  (spec FR-008, US4 scenario 5), next to the existing "Back to Saved" / "Back to Explore" logic. The
  owner opening their own recipe from `/profile` lands on their recipe details as from any other link
  (005 FR-010); that screen is unchanged.
- **Rationale**: Same pattern as Saved (006 `fromSaved`).

## R14. Navigation and login return

- **Decision**: In `AppNav`, the Account entry becomes **Profile** → `/profile`, in the same last
  position (My Recipes, Explore, Saved, Add Recipe, Profile). It shows as current on `/profile`,
  `/account` and `/account/*`. `PublicLayout` (signed out) is unchanged. `safeReturnTo` allows
  `/profile` and `/cooks/<valid username>`, so "Log in" from a profile returns to it.
- **Rationale**: FR-NAV-01 (four destinations plus Add Recipe) and spec FR-014.

## R15. Caching, logging, settings

- **Decision**: Both endpoints answer `Cache-Control: no-store`, like Explore (005), so a recipe made
  private leaves the profile at once. No new log events: profile reads are not logged (spec FR-017);
  DTO and query `toString` methods hold no recipe content. No new settings, libraries, extensions or
  `SecurityConfig` changes. Account deletion needs no code: the profile is derived and disappears
  with the account row (spec FR-012).
- **Rationale**: NFR-SEC-08, Constitution II.
