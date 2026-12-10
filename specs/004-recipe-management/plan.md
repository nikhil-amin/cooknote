# Implementation Plan: Recipe Management

**Branch**: `004-recipe-management` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/004-recipe-management/spec.md`

## Summary

A signed-in user gets My Recipes as the home screen. It lists their saved recipes, with name
search, a Veg / Non-veg filter, four sorts and server-side paging. From there they open a
recipe's details, edit it with the same editor as the AI draft review, and permanently delete it
after an in-app confirmation. Deletion also removes the recipe's source submission and its
attempts in the same transaction.

**Backend** (the existing `recipe` capability):
- REST endpoints `GET /api/v1/recipes` (list), `GET`, `PUT` and `DELETE /api/v1/recipes/{id}`.
- The list is a `JdbcClient` projection with whitelisted `ORDER BY` clauses and `strpos`
  substring search (research R2, R3).
- Edit is a full replacement guarded by the existing `version` column (R5).
- Delete locks the row, deletes the recipe and publishes `RecipeDeleted`. A synchronous listener
  in `submission` deletes the source submission in the same transaction (R6).
- One migration (`V6`) replaces the owner index with three sort-matching composite indexes
  (R4).
- No new tables, columns, settings or dependencies.

**Frontend**:
- A signed-in layout route with a skip link and the FR-NAV-01 navigation (My Recipes, Add Recipe,
  Account).
- My Recipes, with its query held in the URL (R10).
- Recipe details, with a native `<dialog>` delete confirmation (R11).
- Edit recipe, using the editor extracted from the Review screen (R12).
- The saved confirmation now links to the recipe (R13).

**Tests**:
- **Unit**: query validation, sort mapping, total time, entity update.
- **Testcontainers ITs**: list matrix and paging, performance at 1,000 recipes, edit and version
  conflicts (including parallel), atomic deletion with rollback and parallel delete, ownership,
  logging, CSRF.
- **Component tests** for every new screen and component.
- **An end-to-end journey**: add → find → edit → delete, plus axe and keyboard checks.

Decisions and their alternatives are in [research.md](research.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: **None new** (research R12). Spring Boot 4.2 (MVC, Data JPA,
`JdbcClient`, application events), React 19, React Router 8 (`useSearchParams`, layout routes).

**Storage**: PostgreSQL 18. One new migration, `V6__recipe_list_indexes.sql`, which changes
indexes only ([data-model.md](data-model.md)). There are no schema changes to tables.

**Testing**: JUnit, Mockito, AssertJ, Spring Boot Test with Testcontainers PostgreSQL and
`MutableTestClock`; Vitest with Testing Library; Playwright with axe. The mapping to success
criteria is in [quickstart.md](quickstart.md).

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**: Each My Recipes page answers in under 1 s with 1,000 recipes for one user
(SC-002), through the owner-leading composite indexes. No N+1: the list reads only card columns,
and details load one recipe with its two collections.

**Constraints**:
- No visibility, publishing, photo or bookmark data (spec Scope, Constitution II).
- The delete confirmation shows the full FR-REC-05 text now.
- Nothing from recipe content or search text in logs.
- Ownership is checked in every statement (404 for anything else).

**Scale/Scope**: Local MVP. About 12 new or changed backend classes, 1 migration and 4 endpoints;
about 14 new or moved frontend modules, 3 new screens, 1 layout and 1 new e2e spec.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ All recipe code in `recipe` (R1); `RecipeController` delegates to `RecipeService`; `RecipeResponse`, `RecipeSummary`, `RecipePage` and `RecipeUpdateRequest` records; `Recipe` entity never serialised. No package cycle: `recipe` publishes an event, and `submission` listens (R6) |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; nothing speculative | ✅ | ✅ Every FR traces to FR-REC-01–05, FR-NAV or NFRs. No new dependencies, tables, columns or settings. No trigram index until Explore needs it (R4, owner decision 3). No ingredient search, no extra categories. The navigation shows only destinations that exist |
| III. Testing | Unit tests for rules and validation; Testcontainers ITs for persistence, locking, transactions, API; component and e2e tests | ✅ | ✅ SC-001–SC-010 mapped in [quickstart.md](quickstart.md); parallel edit and parallel delete ITs; a rollback test for atomic deletion; e2e journey |
| IV. Security and privacy | Server-side authorization with ownership; CSRF; boundary validation; nothing sensitive in logs | ✅ | ✅ `owner_id` in every statement and 404 for foreign IDs (R7); CSRF already covers `PUT`/`DELETE` (`CsrfIT` extended); `q`, `sort`, `classification` and paging validated, `ORDER BY` from an enum only, parameters bound (R2); `RecipeEventLog` cannot take content (R9) |
| V. Trustworthy AI | Original text immutable; AI never saves | ✅ | ✅ No analysis changes. The original text is only ever *deleted*, by the owner's explicit deletion of its recipe (owner decision in the spec); it is never modified. The immutability trigger is untouched |
| VI. Data integrity | Flyway only; FK-backed atomic deletion; explicit concurrency; DB pagination and indexes | ✅ | ✅ V6 (indexes only); delete in one transaction with `FOR UPDATE` (ADR-0011) and FK cascades for children and attempts; `@Version` plus a request version for edits; `LIMIT`/`OFFSET` in SQL with total orders |
| VII. Local-first | No cloud; non-interactive commands; config from env | ✅ | ✅ No new settings; the existing commands run everything |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ Dated ADR-0011 note approved by the owner and added (owner decision 1); everything else is within accepted ADRs |

**Result**: PASS. The owner approved all decisions below, including the ADR-0011 note, on
2026-12-10. No violations, so Complexity Tracking is empty.

## Owner decisions at plan review (2026-12-10)

All five items below were **approved** by the project owner. The ADR-0011 note has been added.

1. **ADR-0011 note** (research R6): add a dated note to "Delete recipe": *"The recipe's source
   submission and its analysis attempts are deleted in the same transaction (feature 004 spec,
   owner decision 2026-12-10). The recipe capability publishes `RecipeDeleted` inside the
   transaction; the submission capability deletes the submission in a synchronous listener."*
2. **Confirm**: the edit version travels in the request body (`version`) with 409
   `RECIPE_VERSION_CONFLICT`, not in `ETag`/`If-Match` with 412 (research R5).
3. **Confirm, NFR-PERF-02 reading**: My Recipes name search runs within the owner's
   index-selected rows. No trigram index (`pg_trgm`) is added now; Explore adds it where search
   spans all users (research R4).
4. **Confirm, navigation**:
   - The bottom/top navigation has **My Recipes**, **Add Recipe** and **Account** now.
     **Pending AI submissions** is linked from My Recipes, not from the navigation.
   - **Log out** moves to Account settings (research R10).
5. **Confirm**: the delete confirmation is a native `<dialog>` on the details screen, not a
   separate page (research R11).

The `CLAUDE.md` "Current state" section and the README are updated during implementation. The
ADR-0011 note is part of this feature's change.

## Project Structure

### Documentation (this feature)

```text
specs/004-recipe-management/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R13
├── data-model.md                # Phase 1: existing tables, V6 indexes, transactions
├── quickstart.md                # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── recipes-api.md           # 4 endpoints, error codes, logged events
│   └── ui-screens.md            # Routes, layout, navigation, screens, dialog, error → UI
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
backend/src/main/
├── java/com/nikhilamin/cooknote/
│   ├── recipe/
│   │   ├── RecipeController.java          # NEW /api/v1/recipes: list, get, put, delete
│   │   ├── RecipeService.java             # + list, get, update (version check), delete (lock, event)
│   │   ├── RecipeQueryRepository.java     # NEW JdbcClient list projection (R2, R3)
│   │   ├── RecipeRepository.java          # + findByIdAndOwnerId, findByIdAndOwnerIdForUpdate (@Lock)
│   │   ├── Recipe.java                    # + update(content, now), totalMinutes()
│   │   ├── RecipeSort.java                # NEW enum: API value ↔ ORDER BY clause
│   │   ├── RecipeListQuery.java           # NEW record + validation (FR-018)
│   │   ├── RecipeDeleted.java             # NEW event record
│   │   ├── RecipeEventLog.java            # NEW logger cooknote.recipe
│   │   ├── RecipeErrors.java              # NEW RECIPE_NOT_FOUND, RECIPE_VERSION_CONFLICT
│   │   └── dto/                           # NEW RecipeResponse, RecipeSummary, RecipePage, RecipeUpdateRequest
│   ├── submission/
│   │   ├── SourceSubmissionCleanup.java   # NEW @EventListener(RecipeDeleted) → delete submission
│   │   ├── SubmissionRepository.java      # + deleteOwned(id, ownerId)
│   │   └── SubmissionEventLog.java        # + SOURCE_SUBMISSION_DELETED
│   └── (RecipeService.update flushes and turns an optimistic-lock failure into RECIPE_VERSION_CONFLICT; no shared handler change)
└── resources/db/migration/V6__recipe_list_indexes.sql

backend/src/test/java/com/nikhilamin/cooknote/
├── recipe/RecipeTest.java, RecipeSortTest.java, RecipeListQueryTest.java
├── recipe/RecipeApiIT.java, RecipeListIT.java, RecipeListPerformanceIT.java
├── recipe/RecipeEditConcurrencyIT.java, RecipeDeletionIT.java, RecipeOwnershipIT.java
├── shared/security/SensitiveLoggingIT.java, CsrfIT.java     # extended
├── shared/web/ApiDocsIT.java                                # extended
└── shared/config/FlywayMigrationIT.java                     # version 6

frontend/
├── src/
│   ├── App.tsx                                  # layout route; /, /recipes/:id, /recipes/:id/edit
│   ├── auth/returnTo.ts (+ test)                # + recipe paths
│   ├── components/SignedInLayout.tsx            # NEW skip link + AppNav + Outlet
│   ├── components/AppNav.tsx (+ test)           # NEW
│   ├── components/recipe-editor/                # MOVED IngredientListEditor, StepListEditor, rowList (+ tests)
│   │   ├── RecipeContentFields.tsx (+ test)     # NEW, extracted from ReviewPage
│   │   └── recipeForm.ts (+ test)               # NEW parseMinutes, emptyToNull, toRecipeContent, fieldOrder
│   ├── features/account/AccountSettingsPage.tsx (+ test)   # + Log out
│   ├── features/account/LandingPage.tsx (+ test)           # REMOVED
│   ├── features/submissions/ReviewPage.tsx (+ test)        # uses RecipeContentFields
│   ├── features/submissions/SubmissionPage.tsx (+ test)    # saved view links (R13)
│   └── features/recipes/                        # NEW
│       ├── recipesApi.ts (+ test)
│       ├── listQuery.ts (+ test), useDebouncedValue.ts (+ test), formatMinutes.ts (+ test)
│       ├── MyRecipesPage.tsx (+ test), RecipeCard.tsx
│       ├── RecipeDetailsPage.tsx (+ test), DeleteRecipeDialog.tsx (+ test), RecipeNotFound.tsx
│       ├── EditRecipePage.tsx (+ test)
│       └── recipes.css
└── e2e/
    ├── helpers.ts                               # log out via Account settings; addRecipeViaUi reused
    ├── recipe-management.spec.ts                # NEW SC-001, SC-008
    ├── account-journey.spec.ts                  # log out location
    ├── keyboard.spec.ts, accessibility.spec.ts  # + new screens and dialog (SC-010)

docs: README.md (managing recipes), CLAUDE.md (current state), ADR-0011 note (if approved).
```

**Structure Decision**: The monorepo layout is unchanged. Backend work stays in the existing
`recipe` capability, plus one listener in `submission`. On the frontend, a new
`features/recipes` folder holds the screens. The recipe editor moves to `components/recipe-editor`
so that Review and Edit share it, and the signed-in layout and navigation go in `components`.

## Complexity Tracking

No violations. The table is intentionally empty.
