# Implementation Plan: Publishing and Explore

**Branch**: `005-publishing-explore` | **Date**: 2026-12-11 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/005-publishing-explore/spec.md`

## Summary

Owners can make a recipe public or private. Making it private needs the FR-PUB-05 confirmation.
Anyone, signed in or not, can browse Explore, search and filter it, open a public recipe at its
stable `/recipes/:id` link, and share that link. Signed-out visitors at `/` land on Explore.
Profiles and bookmarks are left to their own features.

**Backend** (in the existing `recipe` capability):
- **Migration `V7`**:
  - adds `visibility` (default `PRIVATE`) and `published_at`, tied together by a check
    constraint;
  - creates the `pg_trgm` extension;
  - adds two partial indexes on public rows: the Explore order, and a trigram index on
    `lower(name)` (research R2, R8).
- **`PUT /api/v1/recipes/{id}/visibility`** (research R3):
  - locks the owner's row and changes only `visibility` and `published_at`, with one SQL
    statement;
  - leaves `version` and `updated_at` untouched, so a visibility change is not an edit (spec
    Q3);
  - is idempotent for the current value.
- **`Recipe` entity**: maps the two columns `updatable = false`, so edits never revert them.
- **Anonymous `GET /api/v1/public/recipes`** (Explore) and **`GET /api/v1/public/recipes/{id}`**
  (public view) (research R5, R6, R7):
  - permitted in `SecurityConfig`;
  - filter `visibility = 'PUBLIC'` in SQL;
  - join `user_account` for the current username;
  - Explore pages by keyset cursor, so no recipe is repeated or skipped while others change.
- **No new settings and no Maven dependencies.**

**Frontend**:
- An `OpenLayout` serves `/explore` and `/recipes/:id`. It renders the signed-in layout or a new
  `PublicLayout` (header: CookNote, Explore, Log in, Register).
- `AppNav` gains Explore.
- `/` sends signed-out visitors to `/explore`.
- The Explore screen: query in the URL, Load more always available, and auto-loading on mobile
  widths through `IntersectionObserver` (research R11, R12).
- `RecipePage` chooses the owner view, the public view, or "not available" (R10).
- The owner view gains the visibility section, a native `<dialog>` for making private, and a
  Copy link button (clipboard, then a manual field) plus Share… where the browser offers a share
  sheet (R13).
- My Recipes cards show Public or Private.

**Tests**:
- **Unit**: visibility parsing, the Explore query and `LIKE` escaping, the cursor codec.
- **Testcontainers ITs**:
  - visibility transitions and races;
  - the public API surface and its field shape;
  - the Explore paging matrix with changes during paging;
  - performance at 10,000 public and 10,000 private recipes;
  - CSRF, logging, migration, account deletion.
- **Component tests** for every new or changed screen and component.
- **End to end**: e2e journey 2, plus axe and keyboard checks.

Decisions and the alternatives considered are in [research.md](research.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: **No new libraries** (research R15). Spring Boot 4.2 (MVC, Security,
Data JPA, `JdbcClient`), React 19, React Router 8. The browser APIs used are
`IntersectionObserver`, `navigator.share` and `navigator.clipboard`. The PostgreSQL contrib
extension `pg_trgm`, already in the pinned `postgres:18-alpine` image, is used for the first time
(see Complexity Tracking).

**Storage**: PostgreSQL 18. One migration, `V7__recipe_visibility.sql`: two columns, two checks,
one extension and two partial indexes ([data-model.md](data-model.md)).

**Testing**: JUnit, Mockito, AssertJ, Spring Boot Test with Testcontainers PostgreSQL and
`MutableTestClock`; Vitest with Testing Library; Playwright with axe. The mapping to success
criteria is in [quickstart.md](quickstart.md).

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**: Each Explore page answers in under 1 s with 10,000 public and 10,000
private recipes (SC-003). This comes from the partial order index, keyset paging (no deep
`OFFSET`), and the trigram index for search. There are no N+1 queries: list rows and the username
come from one statement.

**Constraints**:
- **Spec scope**: no profile, bookmark, photo or admin work. No visibility filter in My Recipes.
- **Private stays private**: a private recipe never leaves the database on the public path.
  Public DTOs cannot hold owner-only fields.
- **Visibility is not content**: changing it never changes `version` or `updated_at`.
- **Logging**: nothing from content or search text is logged.

**Scale/Scope**: Local MVP.
- **Backend**: about 12 new or changed classes, 1 migration, 3 new endpoints and 2 changed
  responses.
- **Frontend**: about 16 new or changed modules, 1 new screen (Explore), 1 new view (public
  recipe), 2 layouts and 1 new e2e spec.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ All backend code is in `recipe` (R1). `PublicRecipeController` and `RecipeController` delegate to services. `PublicRecipeResponse`, `PublicRecipeSummary`, `ExplorePage`, `RecipeVisibilityRequest` and `RecipeVisibilityResponse` are records. No package cycle: `recipe` → `account` already exists, and the username is read in SQL (R6) |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; nothing speculative | ✅ | ✅ Every FR traces to FR-PUB or FR-EXP. Profile and bookmark parts are deferred, as in the spec. No event without a listener (R4). No new libraries. `pg_trgm` is justified below and was deferred to this feature by the 004 owner decision. There is no sort control, rating or recommendation |
| III. Testing | Unit tests for rules and validation; Testcontainers ITs for persistence, locking, transactions, API; component and e2e tests | ✅ | ✅ SC-001 to SC-009 are mapped in [quickstart.md](quickstart.md). There are parallel make-private-versus-read and visibility-versus-delete ITs, a paging-under-change IT, and e2e journey 2 |
| IV. Security and privacy | Server-side authorization; CSRF; boundary validation; private never visible to others; nothing sensitive in logs | ✅ | ✅ The anonymous surface is `GET /api/v1/public/**` only. Every public statement filters `PUBLIC` in SQL. 404 for private and unknown recipes (R9). Owner checks are in the lock query. CSRF applies to the new `PUT`. `q`, `classification`, `cursor` and `size` are validated and parameters bound. `no-store` on every response. The event log takes IDs only (R14) |
| V. Trustworthy AI | Original text immutable; AI never saves or publishes | ✅ | ✅ No analysis changes. Recipes start `PRIVATE`; only the owner's explicit action publishes (FR-AI-17) |
| VI. Data integrity | Flyway only; atomic privacy change; explicit concurrency; DB pagination and indexes | ✅ | ✅ V7 only. Make private is one transaction under `FOR UPDATE`, as ADR-0011 prescribes. The bookmark deletion step joins it in the bookmark feature. A check constraint ties `published_at` to `visibility`. `updatable = false` stops lost updates from edits. Keyset paging in SQL, with partial indexes |
| VII. Local-first | No cloud; non-interactive commands; config from env | ✅ | ✅ `pg_trgm` is in the pinned image and created by the migration. There are no new settings or steps |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ The owner approved all six decisions below on 2026-12-11. No ADR changes: ADR-0011 already describes make private |

**Result**: PASS. The owner approved all decisions below on 2026-12-11. The single
infrastructure addition (`pg_trgm`) is justified in Complexity Tracking.

## Owner decisions at plan review (2026-12-11)

All six items below were **approved** by the project owner.

1. **`pg_trgm` and a trigram index** (research R8). Explore name search uses `LIKE` with a GIN
   trigram index on public recipe names. This is the first PostgreSQL extension in the project.
   004 deferred it to Explore by your decision.
2. **Separate public API** (research R5). Anonymous reads go to `/api/v1/public/recipes` and
   `/api/v1/public/recipes/{id}`, permitted as one rule. Owner endpoints stay owner-only. A
   signed-in non-owner opening a shared link costs one extra request.
3. **Keyset paging for Explore** (research R7). Explore pages with an opaque `cursor` and
   `nextCursor`, unlike My Recipes' `page` numbers. This is what guarantees "exactly once while
   others publish or unpublish" (spec US2 scenario 4).
4. **Visibility endpoint** (research R3). The endpoint is `PUT /api/v1/recipes/{id}/visibility`.
   The change is written with one SQL statement under a row lock, so `version` and `updatedAt`
   stay untouched (spec Q3). No event is published until the bookmark feature needs one (R4).
5. **Username from a SQL join** (research R6). The `recipe` capability reads
   `user_account.username` (one column, read-only) in its public queries, instead of copying it
   or calling an account service.
6. **Home redirect** (research R11). Signed-out visitors at `/` are redirected to `/explore`. If
   their session has just ended, they still see Login with the "session ended" notice. Logging
   out still goes to Login.

`CLAUDE.md` ("Current state") and the README are updated during implementation. No ADR changes
are needed.

## Project Structure

### Documentation (this feature)

```text
specs/005-publishing-explore/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R15
├── data-model.md                # Phase 1: V7, transitions, transactions
├── quickstart.md                # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── recipes-api.md           # Owner endpoints: visibility endpoint, changed responses
│   ├── public-recipes-api.md    # Explore and public view (anonymous)
│   └── ui-screens.md            # Routes, layouts, Explore, owner and public views, dialog, share
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
backend/src/main/
├── java/com/nikhilamin/cooknote/
│   ├── recipe/
│   │   ├── Recipe.java                    # + visibility, publishedAt (updatable = false); create → PRIVATE
│   │   ├── RecipeVisibility.java          # NEW enum PRIVATE | PUBLIC
│   │   ├── RecipeService.java             # + changeVisibility (lock, compare, SQL update, log)
│   │   ├── RecipeController.java          # + PUT /{id}/visibility
│   │   ├── PublicRecipeService.java       # NEW explore(query), get(id): public only
│   │   ├── PublicRecipeController.java    # NEW /api/v1/public/recipes, /{id}
│   │   ├── RecipeQueryRepository.java     # + visibility in list rows; setVisibility; explorePage; publicRecipe
│   │   ├── ExploreQuery.java              # NEW validated request, LIKE escaping, toString without q
│   │   ├── ExploreCursor.java             # NEW (publishedAt, id) ↔ base64url
│   │   ├── RecipeEventLog.java            # + RECIPE_PUBLISHED, RECIPE_MADE_PRIVATE, RECIPE_VISIBILITY_UNCHANGED
│   │   └── dto/                           # RecipeResponse, RecipeSummary (+ visibility, publishedAt);
│   │                                      # NEW RecipeVisibilityRequest/Response, PublicRecipeResponse,
│   │                                      #     PublicRecipeSummary, ExplorePage
│   └── shared/security/SecurityConfig.java   # + permit GET /api/v1/public/**
└── resources/db/migration/V7__recipe_visibility.sql

backend/src/test/java/com/nikhilamin/cooknote/
├── recipe/RecipeVisibilityTest.java, ExploreQueryTest.java, ExploreCursorTest.java
├── recipe/RecipeVisibilityIT.java, PublicRecipeApiIT.java, ExploreListIT.java, ExplorePerformanceIT.java
├── recipe/RecipeApiIT.java, RecipeListIT.java, RecipeTestSupport.java     # extended
├── account/AccountDeletionIT.java                                      # extended
├── shared/security/SensitiveLoggingIT.java, CsrfIT.java                # extended
├── shared/web/ApiDocsIT.java                                           # extended
└── shared/config/FlywayMigrationIT.java                                # version 7

frontend/
├── src/
│   ├── App.tsx                                  # OpenLayout group: /explore, /recipes/:id
│   ├── auth/RequireAuth.tsx (+ test)            # / signed out → /explore
│   ├── auth/returnTo.ts (+ test)                # + /explore
│   ├── components/OpenLayout.tsx (+ test)       # NEW
│   ├── components/PublicLayout.tsx (+ test, css)# NEW
│   ├── components/AppNav.tsx (+ test)           # + Explore
│   ├── features/auth/LoginPage.tsx, RegistrationPage.tsx (+ tests)   # + Browse public recipes
│   ├── features/explore/                        # NEW
│   │   ├── exploreApi.ts (+ test)
│   │   ├── exploreQuery.ts (+ test)
│   │   ├── useInfiniteScroll.ts (+ test)
│   │   ├── ExplorePage.tsx (+ test), ExploreCard.tsx
│   │   └── explore.css
│   └── features/recipes/
│       ├── recipesApi.ts (+ test)               # + visibility, publishedAt, setVisibility
│       ├── RecipePage.tsx (+ test)              # NEW route element: owner / public / unavailable
│       ├── RecipeDetailsPage.tsx (+ test)       # owner view; uses RecipeBody, VisibilitySection
│       ├── RecipeBody.tsx                       # NEW extracted facts, ingredients, steps
│       ├── PublicRecipeView.tsx (+ test)        # NEW
│       ├── RecipeUnavailable.tsx                # NEW (replaces RecipeNotFound on /recipes/:id)
│       ├── VisibilitySection.tsx (+ test)       # NEW
│       ├── MakePrivateDialog.tsx (+ test)       # NEW
│       ├── ShareRecipe.tsx (+ test)             # NEW
│       └── RecipeCard.tsx                       # + Public / Private label
└── e2e/
    ├── helpers.ts                               # + publishRecipe, anonymous context helper
    ├── publishing-explore.spec.ts               # NEW journey 2, SC-001, SC-002, SC-007
    └── keyboard.spec.ts, accessibility.spec.ts  # + Explore, public view, visibility, dialog (SC-009)

docs: README.md (publishing and Explore), CLAUDE.md (current state).
```

**Structure Decision**: The monorepo layout is unchanged. All backend work is in the `recipe`
capability, plus one permit rule in `shared/security`. On the frontend, the new `features/explore`
folder holds the Explore screen. The open-route layouts go in `components`, and the owner and
public recipe views stay together in `features/recipes`, because both serve `/recipes/:id`.

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| PostgreSQL extension `pg_trgm` and a GIN trigram partial index (V7) | NFR-PERF-02 requires an indexed name search for discovery. Explore searches across all users' public recipes, where a substring search without trigrams scans every public row (research R8). 004 deferred this to Explore by owner decision | `strpos` without an index (as in My Recipes) is unindexed across all users. Full-text search does not do partial-name matching (FR-EXP-02). The extension ships with the pinned image, needs no settings, and is created by the migration |
