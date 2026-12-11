# Implementation Plan: Saved Recipes (Bookmarks)

**Branch**: `006-saved-recipes` | **Date**: 2026-12-11 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/006-saved-recipes/spec.md`

## Summary

Signed-in users save other users' public recipes from the recipe's page, see them on a new Saved
screen (newest saved first), and remove them there or on the recipe. A bookmark is only a reference,
so edits and username changes show at once. Making a recipe private removes its bookmarks in the
same transaction; recipe deletion and account deletion remove them by cascade.

**Backend** (new `bookmark` capability, research R1):
- **Migration `V8`**: table `bookmark (user_id, recipe_id, created_at)` with primary key
  `(user_id, recipe_id)`, two cascading foreign keys and two indexes (R2,
  [data-model.md](data-model.md)).
- **`PUT /api/v1/bookmarks/{recipeId}`** saves: one transaction locks the recipe `FOR SHARE`, checks
  it is public and not the caller's, and inserts `ON CONFLICT DO NOTHING` (R3). This is ADR-0011's
  "Create bookmark".
- **`DELETE /api/v1/bookmarks/{recipeId}`** removes the caller's bookmark; always 204 (R9).
- **`GET /api/v1/bookmarks/{recipeId}`** gives the saved state; **`GET /api/v1/bookmarks`** gives
  the Saved list with keyset paging and the Explore card shape, public recipes only (R6, R8).
- **Make private**: `RecipeService` publishes a new `RecipeMadePrivate` event inside its
  transaction; `BookmarkCleanup` deletes the recipe's bookmarks in that transaction and logs the
  count (R4).
- **Deletion**: cascades only; no code (R5).
- **Refactor**: the cursor codec moves from `recipe.ExploreCursor` to `shared/web/KeysetCursor`,
  wire format unchanged (R7). `RecipeIds` becomes public for the bookmark controller.
- **No new settings, libraries or extensions** (R15).

**Frontend** (R11–R13):
- New `features/saved`: the Saved screen at `/saved`, Saved cards with Remove from Saved, and the
  `SaveRecipeButton` on the public recipe view (Save / Remove from Saved, or "Log in to save" for
  anonymous visitors).
- `AppNav` gains Saved after Explore. `safeReturnTo` allows `/saved`.
- `PublicRecipeView` and `RecipeUnavailable` offer "Back to Saved" when opened from Saved.
- `useInfiniteScroll` moves to `components/`, shared by Explore and Saved.

**Tests**: unit tests for the cursor and list query; Testcontainers ITs for the API, the list,
consistency with make-private and deletions (including parallel races), performance, logging and
migration; component tests for every new or changed module; e2e journeys 3–6 plus axe and keyboard
checks. Mapping in [quickstart.md](quickstart.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: **No new libraries.** Spring Boot 4.2 (MVC, Security, Data JPA,
`JdbcClient`, application events), React 19, React Router 8.

**Storage**: PostgreSQL 18. One migration, `V8__bookmark.sql`: one table, two foreign keys, two
indexes ([data-model.md](data-model.md)).

**Testing**: JUnit, Mockito, AssertJ, Spring Boot Test with Testcontainers PostgreSQL; Vitest with
Testing Library; Playwright with axe.

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**: Each Saved page answers in under 1 s with 100,000 bookmarks, 1,000 of them
for one user (SC-002), from `bookmark_user_saved_idx` and keyset paging. One statement per page, no
N+1.

**Constraints**:
- **Spec scope**: no save control on Explore cards; no search, filter or sort on Saved; no
  confirmation or Undo for removal; no automatic save after login (spec Clarifications). No counts,
  notifications or collections (requirements §8).
- **No bookmark to an unavailable recipe**, ever, including under concurrency (FR-014).
- **`recipe` stays unaware of bookmarks**: it publishes events; `bookmark` depends on `recipe`, not
  the reverse.
- **Logging**: IDs and counts only, never recipe content.

**Scale/Scope**: Local MVP.
- **Backend**: about 12 new or changed classes, 1 migration, 4 new endpoints, 1 new event, 0 changed
  responses.
- **Frontend**: about 12 new or changed modules, 1 new screen (Saved), 1 new e2e spec.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ New capability `bookmark` (R1) with `BookmarkController` delegating to `BookmarkService`. DTOs are records (`BookmarkState`, `SavedPage`; items reuse `PublicRecipeSummary`). One-way dependency `bookmark` → `recipe`; `recipe` publishes `RecipeMadePrivate` and knows nothing of bookmarks. The shared cursor codec moves to `shared/web` (R7) |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; nothing speculative | ✅ | ✅ Every FR traces to FR-BMK, FR-PUB-06, FR-REC-05, FR-AUTH-17 or FR-NAV. No surrogate key, flags, counts or restore logic. No new libraries. Deletion paths need no code (cascades). One extra endpoint (`GET /{recipeId}`) is needed for FR-005 and keeps the public API caller-independent (R8) |
| III. Testing | Unit tests for rules and validation; Testcontainers ITs for persistence, locking, transactions, API; component and e2e tests | ✅ | ✅ SC-001 to SC-008 mapped in [quickstart.md](quickstart.md), including parallel save-versus-make-private and save-versus-delete ITs and e2e journeys 3–6 |
| IV. Security and privacy | Server-side authorization; CSRF; boundary validation; private never visible to others; nothing sensitive in logs | ✅ | ✅ All endpoints require a session; no endpoint takes a user ID. CSRF on `PUT`/`DELETE`. Own and private recipes refused on the server. The list joins `visibility = 'PUBLIC'`. `cursor` and `size` validated. `no-store`. Event log takes IDs and counts only (R10) |
| V. Trustworthy AI | Original text immutable; AI never saves or publishes | ✅ | ✅ No analysis changes. "Save" here creates only a bookmark; recipes are still created only by the owner's explicit draft save |
| VI. Data integrity | Flyway only; atomic privacy change; explicit concurrency; DB pagination and indexes | ✅ | ✅ V8 only. Primary key and cascading foreign keys as ADR-0011 prescribes. Make private deletes bookmarks in its own transaction (R4). Save locks `FOR SHARE`, which conflicts with make-private's `FOR NO KEY UPDATE` (R3). Keyset paging in SQL on an index |
| VII. Local-first | No cloud; non-interactive commands; config from env | ✅ | ✅ No new settings or steps |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ The owner approved all five decisions below on 2026-12-11. ADR-0011 already describes the bookmark design; no ADR changes |

**Result**: PASS. The owner approved all decisions below on 2026-12-11. No Complexity Tracking entries.

## Owner decisions at plan review (2026-12-11)

All five items below were **approved** by the project owner.

1. **New `bookmark` capability** (research R1). Bookmarks get their own package; `recipe` announces
   make-private with a new `RecipeMadePrivate` event that `bookmark` handles in the same
   transaction (R4), as `submission` handles `RecipeDeleted`.
2. **Spec FR-017 amended** (research R5). The spec asked for a logged bookmark count on recipe
   deletion and account deletion too. Those bookmarks are removed by the database cascade
   (ADR-0011), so no code sees the count. I changed FR-017 so only make-private logs a count, and
   deletions rely on the existing `RECIPE_DELETED` / `ACCOUNT_DELETE` entries. Keeping the original
   wording would need new "about to delete" events in `recipe` and `account` just for log lines.
3. **API shape** (research R3, R8, R9). `PUT`, `DELETE` and `GET /api/v1/bookmarks/{recipeId}`, and
   `GET /api/v1/bookmarks` for the list. Save and remove are idempotent; saving one's own recipe is
   409 `BOOKMARK_OWN_RECIPE`; private or unknown recipes are 404 `RECIPE_NOT_FOUND`. The public
   recipe endpoint is unchanged; a signed-in viewer's saved state is a separate small request.
4. **Keyset paging for Saved** (research R6). Saved pages with a `cursor` like Explore, so removing
   cards while paging never skips one. The cursor codec is shared with Explore (R7), with Explore's
   wire format unchanged.
5. **Navigation order** (ui-screens.md). My Recipes, Explore, Saved, Add Recipe, Account.

`CLAUDE.md` ("Current state") and the README are updated during implementation. No ADR changes are
needed.

## Project Structure

### Documentation (this feature)

```text
specs/006-saved-recipes/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R15
├── data-model.md                # Phase 1: V8, invariants, transactions
├── quickstart.md                # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── bookmarks-api.md         # New endpoints, changed behaviour, errors, log events
│   └── ui-screens.md            # Saved screen, save control, navigation, ways back
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
backend/src/main/
├── java/com/nikhilamin/cooknote/
│   ├── bookmark/                              # NEW capability
│   │   ├── BookmarkController.java            # PUT/DELETE/GET /api/v1/bookmarks/{recipeId}, GET /api/v1/bookmarks
│   │   ├── BookmarkService.java               # save (FOR SHARE check, insert), remove, state, list
│   │   ├── BookmarkRepository.java            # JdbcClient: lockRecipe, insert, delete, deleteForRecipe, state, page
│   │   ├── BookmarkListQuery.java             # validated cursor and size
│   │   ├── BookmarkCleanup.java               # @EventListener RecipeMadePrivate
│   │   ├── BookmarkErrors.java                # BOOKMARK_OWN_RECIPE
│   │   ├── BookmarkEventLog.java              # cooknote.bookmark
│   │   └── dto/BookmarkState.java, SavedPage.java
│   ├── recipe/
│   │   ├── RecipeMadePrivate.java             # NEW event
│   │   ├── RecipeService.java                 # publish RecipeMadePrivate on PUBLIC → PRIVATE
│   │   ├── RecipeIds.java                     # public
│   │   ├── ExploreQuery.java, PublicRecipeService.java   # use KeysetCursor
│   │   └── ExploreCursor.java                 # REMOVED (moved)
│   └── shared/web/KeysetCursor.java           # NEW (moved codec)
└── resources/db/migration/V8__bookmark.sql

backend/src/test/java/com/nikhilamin/cooknote/
├── bookmark/BookmarkListQueryTest.java, BookmarkTestSupport.java
├── bookmark/BookmarkApiIT.java, BookmarkListIT.java, BookmarkConsistencyIT.java, BookmarkPerformanceIT.java
├── shared/web/KeysetCursorTest.java           # moved from recipe/ExploreCursorTest.java
├── recipe/RecipeVisibilityIT.java, RecipeDeletionIT.java, ExploreListIT.java, RecipeTestSupport.java   # extended
├── account/AccountDeletionIT.java             # extended
├── shared/security/SensitiveLoggingIT.java, CsrfIT.java                          # extended
├── shared/web/ApiDocsIT.java                  # extended
└── shared/config/FlywayMigrationIT.java       # version 8

frontend/
├── src/
│   ├── App.tsx                                # + /saved (RequireAuth)
│   ├── auth/returnTo.ts (+ test)              # + /saved
│   ├── components/AppNav.tsx (+ test)         # + Saved
│   ├── components/useInfiniteScroll.ts (+ test)   # moved from features/explore
│   ├── features/explore/ExplorePage.tsx       # import path only
│   ├── features/saved/                        # NEW
│   │   ├── savedApi.ts (+ test)
│   │   ├── SavedPage.tsx (+ test), SavedCard.tsx (+ test)
│   │   ├── SaveRecipeButton.tsx (+ test)
│   │   ├── testData.ts
│   │   └── saved.css
│   └── features/recipes/
│       ├── PublicRecipeView.tsx (+ test)      # + SaveRecipeButton, Back to Saved
│       └── RecipeUnavailable.tsx (+ test)     # Back to Saved when from Saved
└── e2e/
    ├── helpers.ts                             # + bookmarkRecipeViaUi, navLink 'Saved'
    ├── saved-recipes.spec.ts                  # NEW journeys 3–6, SC-001, SC-006
    └── keyboard.spec.ts, accessibility.spec.ts    # + Saved, save control (SC-008)

docs: README.md (saved recipes), CLAUDE.md (current state).
```

**Structure Decision**: The monorepo layout is unchanged. Backend work is a new `bookmark`
capability plus one event and a codec move; no `SecurityConfig` change is needed because new
endpoints fall under `anyRequest().authenticated()`. On the frontend, the new `features/saved`
folder holds the Saved screen and the save control; the public recipe view in `features/recipes`
uses that control.

## Complexity Tracking

No constitution violations to justify.
