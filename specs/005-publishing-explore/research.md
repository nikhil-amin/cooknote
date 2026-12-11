# Research: Publishing and Explore

Decisions for [plan.md](plan.md). Each entry gives the decision, why, and what else was
considered. "Spec" means [spec.md](spec.md); "004 R*n*" means
[004 research](../004-recipe-management/research.md).

## R1. Where the code lives

- **Decision**: Everything stays in the existing `recipe` capability. Visibility is a property of
  a recipe, and Explore is a read model of recipes. New classes are named for their role:
  `RecipeVisibility` (enum), `PublicRecipeController` (anonymous reads), `ExploreQuery`,
  `ExploreCursor`, and the public DTOs. `RecipeService` gains `changeVisibility`; public reads go
  through a small `PublicRecipeService`, so the owner and public paths cannot be mixed up by
  accident.
- **Rationale**: Constitution I (capability packages). A separate `explore` package would only
  read `recipe` tables, which makes it a layer, not a capability.
- **Alternatives considered**: A new `explore` package: it would need `recipe`'s table knowledge
  and the same total-time rule, so it would split one capability in two.

## R2. Storing visibility and published time

- **Decision**: Migration `V7__recipe_visibility.sql` adds two columns to `recipe`:
  - `visibility varchar(10) NOT NULL DEFAULT 'PRIVATE'`, checked `IN ('PRIVATE', 'PUBLIC')`;
  - `published_at timestamptz NULL`.

  A check constraint ties them together:
  `(visibility = 'PUBLIC') = (published_at IS NOT NULL)`. The default makes every existing recipe
  Private (spec FR-001) without a data update.
- **Rationale**: Requirements §5 lists both fields. The constraint makes FR-003 ("no published
  time while Private") a database fact, not only a service rule (Constitution VI).
- **Alternatives considered**:
  - A boolean `is_public`: requirements and BR-03 name the two values `PRIVATE` and `PUBLIC`, and
    the API uses the same words.
  - Keep the old published time while Private: rejected by the owner (spec Clarifications, Q1).

## R3. Changing visibility without touching content or version

- **Decision**:
  - `PUT /api/v1/recipes/{id}/visibility` with `{"visibility": "PUBLIC" | "PRIVATE"}`.
  - One transaction (ADR-0011 "Make private"):
    1. Lock the owner's row with the existing `findByIdAndOwnerIdForUpdate`; another user's or an
       unknown ID is 404 `RECIPE_NOT_FOUND`.
    2. If the recipe already has the requested visibility, change nothing (spec FR-003, Edge
       Cases).
    3. Otherwise run one SQL `UPDATE recipe SET visibility = :v, published_at = :t WHERE id = :id
       AND owner_id = :owner` through `JdbcClient`. `:t` is the clock's time truncated to
       microseconds when making Public, `NULL` when making Private.
  - In the `Recipe` entity, `visibility` and `publishedAt` are mapped with `updatable = false`.
    Hibernate then leaves them out of the `UPDATE` it writes for an edit, so an edit can never
    overwrite a visibility change (spec FR-004). `Recipe.create` sets `PRIVATE`.
  - The response is `RecipeVisibilityResponse {id, visibility, publishedAt}`, built from the
    values just written.
- **Rationale**: The owner decided a visibility change is not an update (spec Clarifications, Q3).
  The SQL statement does not change `version` or `updated_at`, so an edit open in another tab
  still saves (FR-004), and My Recipes' "recently updated" order does not move. The row lock is
  what ADR-0011 prescribes. It orders a visibility change after a concurrent delete, and the
  bookmark feature will add its bookmark removal inside the same transaction.
- **Alternatives considered**:
  - Setting the fields on the entity and saving: `@Version` would increase, so an open edit
    would become a 409. This contradicts Q3.
  - A JPQL bulk update: whether Hibernate honours `updatable = false` there is unclear, and plain
    SQL is explicit.
  - `PATCH /api/v1/recipes/{id}`: a partial-update endpoint invites more fields later. A
    dedicated sub-resource keeps the rule "visibility is not content" visible in the API.
  - Two action endpoints (`/publish`, `/unpublish`): `PUT` with the target value is idempotent
    by definition, which matches FR-003.

## R4. No event for making private yet

- **Decision**: Making a recipe private publishes no event now.
- **Rationale**: BR-04 bookmark removal belongs to the bookmark feature. That feature either adds
  a listener for an event it introduces or deletes bookmarks inside the same transaction.
  Publishing an event that nothing handles would be a speculative extension point
  (Constitution II).
- **Alternatives considered**: A `RecipeMadePrivate` event now, as 004 did with `RecipeDeleted`.
  But 004 had a real listener (the source submission).

## R5. Public read endpoints and security

- **Decision**: The public endpoints live under `/api/v1/public/recipes`:
  - `GET /api/v1/public/recipes`: Explore;
  - `GET /api/v1/public/recipes/{id}`: the public view.

  `SecurityConfig` permits `GET /api/v1/public/**` without authentication. Every query filters on
  `visibility = 'PUBLIC'` in SQL. The responses carry `Cache-Control: no-store`, like every API
  response, so a recipe made private is never served from a cache (FR-006). The owner endpoints
  under `/api/v1/recipes` stay owner-only.
- **Rationale**:
  - A single, visible URL prefix makes the anonymous surface easy to review and to test: one
    permit rule, one test class.
  - The public DTOs cannot carry owner-only fields (`version`, `createdAt`, `updatedAt`, the
    owner ID), so FR-009 holds by construction.
- **Alternatives considered**:
  - Make `GET /api/v1/recipes/{id}` anonymous and return different shapes for the owner and
    others: one endpoint with two meanings, and every change to it risks leaking owner fields.
  - `/api/v1/explore`: the detail view is not only for Explore. Shared links use it too.
  - HTTP caching for public responses: no requirement asks for it, and it would delay privacy
    changes.

## R6. The creator's username

- **Decision**: Public queries join `user_account` and read only `username`. The join is in SQL in
  `RecipeQueryRepository`, read-only. No other account column is selected.
- **Rationale**:
  - FR-PRF-04 and spec FR-009 need the current username. A join reads it with the recipe, with
    no N+1 queries (NFR-PERF-02).
  - The recipe package already depends on `account` for `AccountPrincipal`, and `account` does
    not depend on `recipe`. A read of one column is the smallest coupling.
- **Alternatives considered**:
  - Copy the username onto the recipe: it would go stale when the username changes (FR-PRF-04).
  - Call an account service per page: an extra query and an API to keep in step.

## R7. Explore paging: keyset cursor, not offsets

- **Decision**: Explore pages by a keyset cursor on `(published_at DESC, id DESC)`:
  - The response carries `nextCursor`, which is `null` at the end.
  - The next request sends `cursor=<nextCursor>`.
  - The cursor is base64url of `<published_at in epoch microseconds>.<id>`. It is opaque to
    clients and validated on the server (a bad cursor is 400 `cursor` `INVALID`).
  - The SQL condition is `(r.published_at, r.id) < (:afterTime, :afterId)`. The query reads one
    more row than the page size to know whether more exist.
- **Rationale**:
  - Spec US2 scenario 4 and SC-004 require that every recipe public throughout is shown exactly
    once while others are published or made private during paging.
  - With offsets, a recipe made private on an earlier page shifts every later row up, so one
    recipe is skipped. A keyset cursor is unaffected.
  - A recipe published during paging has a newer time than the cursor, so it does not appear in
    the current scroll, and reloading shows it (spec Edge Cases).
  - Keyset pages also stay fast deep into the list.
- **Alternatives considered**:
  - Offsets with client-side de-duplication: fixes repeats but not skips.
  - Snapshot or "as of" queries: more state, and no benefit.

## R8. Explore search and indexes (NFR-PERF-02, 004 owner decision 3)

- **Decision**: Migration `V7` also adds:
  - `CREATE EXTENSION IF NOT EXISTS pg_trgm;`. It ships with the official `postgres:18-alpine`
    image used by Compose and Testcontainers, and it is a trusted extension, so the database
    owner may create it.
  - `recipe_public_published_idx ON recipe (published_at DESC, id DESC) WHERE visibility =
    'PUBLIC'`: the Explore order and the keyset condition.
  - `recipe_public_name_trgm_idx ON recipe USING gin (lower(name) gin_trgm_ops) WHERE visibility
    = 'PUBLIC'`: name search across all users.

  Search uses `lower(r.name) LIKE lower(:pattern) ESCAPE '\'`. `ExploreQuery` builds `:pattern`
  as `%` + the search text with `\`, `%` and `_` each prefixed by `\` + `%`. Lower-casing
  happens in SQL on both sides, so PostgreSQL's case folding is used throughout (as in 004 R3);
  `lower()` leaves `\`, `%` and `_` unchanged. Text rules are
  as in My Recipes: stripped, 200 code points at most, U+0000 refused, and every character
  matches itself (spec Edge Cases).
- **Rationale**:
  - 004 deferred the trigram index to Explore by owner decision (004 plan, "Owner decisions",
    item 3), because Explore is where search spans all users. `strpos` cannot use a trigram
    index, but `LIKE` can.
  - The partial indexes cover only public rows, so private recipes cost nothing to maintain
    there.
  - The planner chooses between the ordered index (no search or common terms) and the trigram
    index (rare terms).
  - SC-003 is measured at 10,000 public and 10,000 private recipes.
- **Alternatives considered**:
  - `strpos` as in My Recipes: correct, but it scans every public row on a search, which
    NFR-PERF-02 forbids for discovery.
  - Full-text search: it matches words, not partial names (FR-EXP-02).
  - An index on `classification`: the filter has two values and is checked on rows reached
    through the order index.

## R9. Public view and not-found

- **Decision**: `GET /api/v1/public/recipes/{id}` answers 404 `RECIPE_NOT_FOUND` for a private,
  unknown or malformed ID (FR-006, FR-010). This holds for every caller, including the owner,
  because the owner uses the owner endpoint. The body has the same code and message as the owner
  endpoint's 404, so it reveals nothing more.
- **Rationale**: Spec US1 scenario 7 and NFR-SEC-10.
- **Alternatives considered**: 403 for private recipes: it would reveal that the recipe exists.

## R10. One link per recipe; the details screen picks the view

- **Decision**:
  - The shared link is the existing route `/recipes/:id` (BR-02, spec FR-010).
  - The route moves out of the signed-in-only group into an "open" group that works for
    everyone.
  - `RecipePage` decides what to show:
    - Signed in: it loads the owner endpoint first. On `RECIPE_NOT_FOUND` it loads the public
      endpoint and shows the public view.
    - Signed out: it loads the public endpoint only.
    - If both are not found: the "no longer available" state with a link to Explore (FR-020).
  - The owner view is the existing `RecipeDetailsPage` content plus the visibility controls. The
    public view is a new read-only `PublicRecipeView` that reuses the recipe facts, ingredient and
    step markup (extracted from `RecipeDetailsPage` into `RecipeBody`).
- **Rationale**:
  - The owner and recipients use the same link, and the owner keeps their controls.
  - A second request happens only for a signed-in non-owner. It costs one round trip.
- **Alternatives considered**:
  - A separate public URL (`/r/:id`): two links for one recipe, and owners would share the wrong
    one.
  - Asking the server "am I the owner?": that would be a third endpoint for the same answer.

## R11. Layouts, the home address and navigation

- **Decision**:
  - A new `OpenLayout` route element wraps `/explore` and `/recipes/:id`:
    - While the session is loading, it shows the loading state.
    - Signed in: it renders `SignedInLayout`, with the main navigation.
    - Signed out: it renders `PublicLayout`. This has a skip link and a header with "CookNote",
      Explore, Log in and Register (spec FR-025). Log in carries `returnTo` for the current page.
  - `AppNav` gains **Explore** (`/explore`), giving: My Recipes, Explore, Add Recipe (raised
    centre action), Account (FR-NAV-01; Saved and Profile come later).
  - Home address: in `RequireAuth`, a signed-out visitor on `/` whose session did not just end is
    sent to `/explore` (replace) instead of Login (spec Clarifications Q2, FR-025). An ended
    session on `/` still goes to Login with the "session ended" notice, as today.
  - The Log in and Registration pages get a "Browse public recipes" link to `/explore`.
  - `safeReturnTo` allows `/explore`, with or without a query.
  - Logging out still goes to Login (spec Clarifications, note).
- **Rationale**: The open routes must render for both audiences without duplicating screens.
  Choosing the frame by session state keeps one Explore and one recipe screen.
- **Alternatives considered**: Rendering Explore at `/` for anonymous visitors: one address
  would have two meanings, and the Explore query string would sit on `/`. A redirect keeps
  `/explore?q=…` addresses shareable (FR-019).

## R12. Explore screen: query in the URL, infinite scroll with Load more

- **Decision**:
  - `/explore?q=…&type=veg|nonveg`: the same URL parameters and pattern as My Recipes (004 R10), with
    `useSearchParams` and the existing `useDebouncedValue` (300 ms).
  - The list keeps the loaded pages and the `nextCursor` in state. Going back to Explore from a
    recipe reloads the first page for the same query (FR-019 keeps the query, not the scroll
    position).
  - A visible **Load more** button is always shown while `nextCursor` is set. On widths of 640 px
    and below, an `IntersectionObserver` sentinel below the list triggers the same load when it
    comes into view (FR-017).
  - Loads never overlap: the sentinel is ignored while a load is in flight.
  - A polite live region announces "N more recipes loaded" and finally "You've reached the end".
    Focus stays where it is.
  - Explore cards are a new `ExploreCard`: name, classification badge, total time, "by
    *username*".
- **Rationale**: FR-EXP-07 asks for infinite scrolling "on mobile where it helps, with an
  accessible fallback". The button is the fallback and also the desktop control.
  `IntersectionObserver` is built into browsers, so no dependency is needed.
- **Alternatives considered**: An infinite-scroll library: not needed for one sentinel
  (Constitution II).

## R13. Visibility controls, make-private dialog and share

- **Decision**: On the owner's details screen:
  - **Visibility**: a status line reads "Private — only you can see this recipe" or "Public —
    published *date*; anyone with the link can see it". A button offers the opposite action.
    - **Make public**: no confirmation (spec Clarifications, Q4). On success, a `role="status"`
      message: "This recipe is now public. Anyone with the link can see it, and it appears in
      Explore."
    - **Make private**: opens `MakePrivateDialog`, a native `<dialog>` built like
      `DeleteRecipeDialog` (004 R11). It shows the exact FR-PUB-05 sentence, with **Make private**
      and **Cancel** buttons, and focus returns to the opener on Cancel. On success: "This recipe
      is now private."
    - The button is disabled while the request runs (FR-027).
  - **Share** (`ShareRecipe`), shown only when the recipe is Public, on both the owner view and
    the public view. The link is `${location.origin}/recipes/${id}`. There are two controls
    (FR-011: copy with one action, *or* the share sheet where available):
    1. **Copy link**, always shown: `navigator.clipboard.writeText`, then "Link copied." in a
       status region. If copying fails, a read-only, labelled text field with the link,
       selected, and "Copy the link above."
    2. **Share…**, shown only when `navigator.share` exists: opens the device share sheet. A
       user cancelling the sheet is silent.

    Desktop Chrome and Edge on Windows also offer `navigator.share`, so the share sheet must
    never replace copying (speckit-analyze finding I1).
  - My Recipes cards gain a "Public" or "Private" label in words (FR-007). The owner details
    response includes `visibility` and `publishedAt`.
- **Rationale**: In-app dialogs only (§6.5); the same dialog pattern as delete keeps one tested
  behaviour. Share works on every browser with a manual fallback (spec Edge Cases).
- **Alternatives considered**: A visibility toggle switch: a switch implies an instant, reversible
  setting, but making private needs a confirmation step. A button with a dialog is clearer.

## R14. Logging

- **Decision**: `RecipeEventLog.Event` gains:
  - `RECIPE_PUBLISHED`;
  - `RECIPE_MADE_PRIVATE`;
  - `RECIPE_VISIBILITY_UNCHANGED` (a request for the visibility the recipe already had).

  Each is logged with the recipe ID and the user ID only (FR-023). Public reads are not logged.
  `ExploreQuery.toString()` omits the search text, like `RecipeListQuery`.
- **Rationale**: The existing logger cannot take content (004 R9). The event name carries the new
  visibility and the outcome.
- **Alternatives considered**: Logging each Explore request: no requirement, and the search text
  would be at risk.

## R15. Dependencies

- **Decision**: No new Maven or npm dependencies. The only new infrastructure item is the
  `pg_trgm` extension (R8). It is part of PostgreSQL's standard distribution, it is already in
  the pinned image, and it needs no configuration or settings.
- **Rationale**: Constitution II. `pg_trgm` is the index that 004's owner decision deferred to
  this feature. It is listed for owner confirmation in the plan.
