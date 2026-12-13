# Implementation Plan: Guided Recipe Creation with Background AI Review

**Branch**: `010-guided-recipe-creation` | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/010-guided-recipe-creation/spec.md`

## Summary

Adding a recipe becomes a short form: **Title**, **Ingredients** and **Method** (all required, in
the user's own words), an optional photo, and **Add recipe**. The user goes straight back to My
Recipes, where the entry shows as **In review**. When the fake analyzer's result is valid, the
recipe is saved automatically as **private**, with the photo, and the user's title as its name.
There is no draft review step. While waiting, or after a failure, the user can reopen the same
form to edit, retry or delete the entry; while analysis runs, the form is read-only. My Recipes
cards gain a Private/Public switch. The Submissions pages and the Review page are removed, and the
admin area follows the new state model.

**Constitution**: Principle V was amended to **2.0.0** on 2026-12-13, with the owner's approval,
before this plan. Without that, automatic private saving and owner edits would violate it.

**Backend** (research R1–R15):
- **`submission` table** (migration `V12`):
  - `original_text` is renamed `method_text`, plus new columns `title`, `ingredients_text`,
    `version` and `planned_recipe_id`;
  - `draft` and the `ANALYSIS_READY` status are dropped;
  - a new trigger allows text changes only while the entry is waiting or failed (R1, R2).
- **Completion** (R3): one fenced transaction marks the entry `SAVED`, creates the private recipe
  under the reserved ID, and moves the photo row. A content-rule failure becomes `RULE_VIOLATION`.
- **Photos** (R4, R5): new table `submission_photo`. Files go straight into the reserved recipe's
  folder, so nothing moves on success. The owner-only serving and the sweeper know the new table.
- **API** (R6–R8): create takes multipart or JSON. New `PUT` (edit text and photo atomically,
  optimistic `version`) and `DELETE`. The save endpoint is removed, and the responses change shape.
- **Analyzer contract** (R9): the request carries the three texts; `notes` is gone from the output.
  `FakeRecipeAnalyzer` uses the title and reads one ingredient per line.
- **Migration of existing data** (R10): ready drafts become private recipes; a draft with zero
  ingredients becomes failed.
- **Admin** (R13): three texts instead of one; `ANALYSIS_READY` is removed from the lists and
  filter.

**Frontend** (R11, R12):
- A new `RecipeEntryForm`, shared by `/recipes/new` and the new `/in-review/:id`.
- My Recipes gets the In review group with polling, and `VisibilitySwitch` on recipe cards.
- The old `/submissions*` routes redirect.
- `SubmissionsPage`, `SubmissionPage`, `ReviewPage` and `NotesEditor` are deleted.
- The admin details show three text blocks.

**Tests** (R14): unit, Testcontainers ITs (including races and the V12 migration), component tests,
and e2e journeys 1, 7 and 8 rewritten, plus a shared `createRecipe` helper for the rest. The
mapping is in [quickstart.md](quickstart.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: Spring Boot 4.2 (MVC, Security, `JdbcClient`, JPA), React 19, React
Router 8. **No new library** in either project.

**Storage**: PostgreSQL 18; migration `V12__guided_recipe_creation.sql` (columns, data conversion,
trigger, table `submission_photo`). The photo files keep the feature 008 layout under
`COOKNOTE_PHOTO_STORAGE_DIR`.

**Testing**: JUnit, AssertJ, Spring Boot Test with Testcontainers PostgreSQL; Vitest with Testing
Library; Playwright with axe.

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**:
- A new recipe is visible within 10 s of analysis finishing (SC-002). The poller runs every 1 s,
  and the frontend polling is capped at 5 s.
- The In review list is one indexed query, `submission_owner_open_idx`.
- Completion is one short transaction.

**Constraints**:
- **Fake analyzer only** (ADR-0005, OD-01).
- **Analysis never sees a half-applied edit** (R2): conditional updates and `SKIP LOCKED`.
- **Text frozen while processing and after saving**, enforced by a database trigger (BR-07).
- **Private by construction** (BR-03, BR-08, Constitution V).
- **Files before rows, removals after commit** (ADR-0011).
- **No content in logs** (NFR-SEC-08).

**Scale/Scope**: Local MVP.
- **Backend**: about 4 new classes:
  - `EntryRules`, `EntryTexts`, the `UpdateEntryRequest` DTO;
  - `SubmissionPhotoRepository` in `photo`.

  About 20 changed classes across `submission`, `submission.analysis`, `recipe`, `photo` and
  `admin`; 1 migration; 2 new endpoints and 1 removed; 4 responses changed.
- **Frontend**: about 6 new modules:
  - `RecipeEntryForm`, `InReviewPage`, `EntryCard`, `InReviewGroup`;
  - `VisibilitySwitch`, `DeleteEntryDialog`.

  About 4 modules removed and about 10 changed; e2e: 4 specs rewritten and a shared helper.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Checked against constitution **2.0.0** (Principle V amended 2026-12-13 with the owner's approval;
before the amendment this gate failed on Principle V).

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ Work stays in `submission`, `recipe`, `photo` and `admin`. Dependency directions are unchanged: `submission` → `recipe`, `photo`; `photo` → `recipe`; `admin` → `submission`. `submission_photo` is owned by `photo`. No entity is exposed |
| II. Simplicity and scope | Traces to requirements; no exclusions; nothing speculative | ✅ | ✅ Every change traces to the amended FR-AI-01/02/03/12/16/17, FR-SUB-01/02/03/08/09, FR-PHO-04, FR-NAV-03, BR-07/08. No manual structured creation (the AI still structures), no notifications, no auto-publishing. No new library or setting. The `draft` column is dropped rather than kept "for later". See Complexity Tracking |
| III. Testing | Unit, Testcontainers ITs, component and e2e tests | ✅ | ✅ R14; SC-001 to SC-006 mapped in [quickstart.md](quickstart.md); journeys 1, 7 and 8 rewritten |
| IV. Security and privacy | Server-side authorization; validated input; private never visible; nothing sensitive in logs | ✅ | ✅ Every statement is scoped by `owner_id`; unknown and foreign entries are the same 404. Uploads are checked by content (008). Entry photos are served to the owner only, never to administrators. Logs carry IDs only (R15) |
| V. Trustworthy AI (2.0.0) | Text persisted first, never changed by analysis; owner edits only before analysis or after failure; results validated; recipe only from a validated analysis, always private; never published by AI or admin; async jobs per ADR-0007; fake analyzer only | ✅ | ✅ R1 (trigger), R2 (edit fence), R3 (validation, then one transaction creating a `PRIVATE` recipe), R9 (fake analyzer, provider-neutral contract), R13 (admin retry only re-queues) |
| VI. Data integrity | Flyway only; atomic operations; explicit concurrency; paginated lists | ✅ | ✅ V12 only; applied migrations untouched. Success is one transaction (R3); deletion one statement with cascades, files after commit (R8). Optimistic `version` plus conditional status updates (R2). The In review list is paged in SQL |
| VII. Local-first | No cloud; pinned tools; non-interactive commands | ✅ | ✅ No new settings or tools |
| VIII. Decisions and approval | Requirement and constitution changes approved; decisions recorded | ✅ | ✅ The requirement changes and the Principle V amendment were approved on 2026-12-13; ADR-0007 amended in the same change. The design decisions below await approval at this plan review |

**Result**: PASS on constitution 2.0.0. The owner approved all decisions below on 2026-12-13; the
Complexity Tracking entries are approved.

## Owner decisions at plan review (2026-12-13)

All eight items below were **approved** by the project owner on 2026-12-13.

1. **Reserved recipe ID** (`submission.planned_recipe_id`): the photo files are stored once, in
   their final folder, so success never moves files (R4).
2. **New table `submission_photo`** in the `photo` package, rather than reusing `recipe_photo` for
   unsaved entries (R5).
3. **Column changes**: rename `original_text` → `method_text`; add `title`, `ingredients_text`
   (null only for old entries) and `version`; **drop the `draft` column** (R1, R3).
4. **V12 converts old data in SQL**: ready drafts become private recipes; a ready draft with zero
   ingredients becomes failed (`RULE_VIOLATION`) (R10).
5. **Analyzer contract change**: the request carries title, ingredients and method; `notes` is
   removed from the output schema (R9).
6. **API**: one multipart `PUT /submissions/{id}` saves text and photo together, with an
   optimistic `version`; `DELETE /submissions/{id}` is added; `POST /submissions/{id}/recipe` is
   removed. Admin details return three texts instead of `originalText` (R6, R13).
7. **Route `/in-review/:id`** for the prefilled form; the old `/submissions*` addresses redirect
   (R12).
8. **My Recipes polling** capped at 5 s while an entry is in review; the In review group shows 20
   at a time with **Show more**, and is hidden while a search or filter is active (R11).

During implementation, these are updated with the code:
- `CLAUDE.md` ("Current state": feature 003's flow, routes and endpoints);
- the 003, 008 and 009 contracts get a pointer to this feature's contracts.

No new ADR is proposed: ADR-0007 was amended at spec stage, and the photo handling follows ADR-0011
and ADR-0015.

## Project Structure

### Documentation (this feature)

```text
specs/010-guided-recipe-creation/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R15
├── data-model.md                # Phase 1: V12, submission_photo, states, invariants
├── quickstart.md                # Phase 1: commands, tests ↔ success criteria, walk-through
├── contracts/
│   ├── submissions-api.md       # Supersedes the 003 contract
│   ├── analyzer-contract.md     # Delta to the 003 analyzer contract
│   ├── admin-api.md             # Delta to the 009 admin contract
│   └── ui-screens.md            # Add Recipe, In review, My Recipes changes, redirects
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
backend/src/main/
├── java/com/nikhilamin/cooknote/
│   ├── submission/
│   │   ├── SubmissionController.java      # create (JSON + multipart), PUT, DELETE; save endpoints removed
│   │   ├── SubmissionService.java         # create, edit, delete, retry; save removed
│   │   ├── SubmissionRepository.java      # new columns, edit/delete statements, completeSaved, list title
│   │   ├── SubmissionRow.java, SubmissionStatus.java (ANALYSIS_READY removed)
│   │   ├── AnalysisWorker.java            # completeSaved: content rules, recipe, photo promotion
│   │   ├── EntryRules.java, EntryTexts.java          # NEW
│   │   ├── SubmissionErrors.java          # + SUBMISSION_LOCKED, SUBMISSION_VERSION_CONFLICT
│   │   ├── SubmissionEventLog.java        # + ENTRY_EDITED, ENTRY_DELETED, RECIPE_CREATED
│   │   ├── dto/  SubmitRequest (title, ingredients, method), UpdateEntryRequest (NEW),
│   │   │         SubmissionResponse, SubmissionPage; SaveRecipeRequest/Response removed
│   │   └── analysis/ AnalysisRequest, Draft (no notes), DraftValidator, FakeRecipeAnalyzer
│   ├── recipe/
│   │   ├── Recipe.java                    # create(...) takes the ID
│   │   └── RecipeService.java             # createFromReview → createFromAnalysis(…, recipeId, …)
│   ├── photo/
│   │   ├── PhotoService.java              # attach/replace/remove on submission, promote, serve
│   │   ├── PhotoRepository.java           # serving and existsFor include submission_photo
│   │   └── SubmissionPhotoRepository.java # NEW
│   └── admin/
│       ├── AdminQueryRepository.java      # three texts, statuses without ANALYSIS_READY
│       ├── AdminSubmissionController.java # status parameter and docs
│       └── dto/AdminSubmissionDetail, AdminSubmissionPage
└── resources/db/migration/V12__guided_recipe_creation.sql

backend/src/test/java/com/nikhilamin/cooknote/
├── submission/ EntryRulesTest, SubmissionStatusTest, SubmissionApiIT, SubmissionEditIT,
│               SubmissionDeleteIT, AutomaticSaveIT, EditClaimRaceIT, AnalysisWorkerIT (updated),
│               analysis/FakeRecipeAnalyzerTest, DraftValidatorTest (updated)
├── photo/      SubmissionPhotoIT, PhotoServingIT and PhotoSweeperIT (updated)
├── admin/      AdminSubmissionApiIT, AdminRetryIT (updated: recipe created privately)
└── shared/     FlywayMigrationIT (V12 legacy conversion), SensitiveLoggingIT (new events)

frontend/
├── src/
│   ├── App.tsx                                    # /in-review/:id, /submissions* redirects
│   ├── features/submissions/
│   │   ├── RecipeEntryForm.tsx, AddRecipePage.tsx (rewritten), InReviewPage.tsx (NEW),
│   │   ├── DeleteEntryDialog.tsx (NEW), submissionsApi.ts (new shapes, update, delete)
│   │   ├── RetryCountdown.tsx, usePolling.ts (max delay parameter)
│   │   └── removed: SubmissionsPage, SubmissionPage, ReviewPage, NotesEditor (+ tests)
│   ├── features/recipes/
│   │   ├── MyRecipesPage.tsx              # In review group, polling, list reload
│   │   ├── InReviewGroup.tsx, EntryCard.tsx, VisibilitySwitch.tsx   # NEW
│   │   └── RecipeCard.tsx                 # switch outside the link
│   └── features/admin/AdminSubmissionPage.tsx, adminApi.ts   # three texts
└── e2e/
    ├── helpers.ts                         # createRecipe(page, {title, ingredients, method})
    ├── ai-recipe-journey.spec.ts          # journey 1 (amended)
    ├── ai-failure-retry.spec.ts, admin-retry.spec.ts   # journeys 7, 8 on the new screens
    └── recipe-photos.spec.ts, publishing-explore.spec.ts and the others via createRecipe

Root: CLAUDE.md (Current state); pointers in specs/003, 008, 009 contracts.
```

**Structure Decision**: The monorepo layout and package boundaries are unchanged. This is a
reshaping of the existing `submission` flow, plus small changes in `recipe`, `photo` and `admin`,
one migration, and frontend work in `features/submissions` and `features/recipes`.

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| Table `submission_photo` | FR-003/FR-009: a photo must exist before its recipe does, and `recipe_photo` has a foreign key to `recipe` | Dropping that foreign key weakens the cascade and invariant checks of 008; storing the photo in `submission` columns mixes photo ownership into the `submission` package |
| Column `planned_recipe_id` | Files cannot join a database transaction (ADR-0011); a stable folder avoids moving files on success | Moving files after commit can leave a saved recipe with missing photo files after a crash |
| Data conversion inside V12 | The spec requires existing ready drafts to become private recipes; the status is being removed | A Java startup runner is permanent code for a one-time step; leaving `ANALYSIS_READY` rows would strand them with no screen to finish them |
| Database trigger for text changes | Constitution V (2.0.0) and BR-07: text must not change while processing or after saving, whatever a future statement does | A service check alone can be bypassed by a new query; the existing trigger already set this pattern (003 research R15) |
