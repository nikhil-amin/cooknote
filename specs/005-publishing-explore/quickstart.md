# Quickstart: Publishing and Explore

This is how to prove the feature works. Commands are the ones in `CLAUDE.md`.

- API: [contracts/recipes-api.md](contracts/recipes-api.md) and
  [contracts/public-recipes-api.md](contracts/public-recipes-api.md).
- Screens: [contracts/ui-screens.md](contracts/ui-screens.md).
- Schema: [data-model.md](data-model.md).

## Prerequisites

- Docker Desktop running, then `docker compose up -d --wait` (root).
- A root `.env` created from `.env.example`. This feature adds **no new settings**.
- `npm ci` and `npx playwright install chromium` in `frontend/`, once.
- An existing local database migrates to version 7 on the next backend start. Existing recipes
  become Private, and `pg_trgm` is created by the migration.

## Automated checks

| Directory | Command | Expect |
|---|---|---|
| `backend/` | `.\mvnw verify` | All unit tests and Testcontainers ITs pass, Spotless is clean, Flyway is at version 7 |
| `frontend/` | `npm run lint`, `npm run format:check`, `npm test`, `npm run build` | All pass |
| `frontend/` | `npm run test:e2e` (with the backend on 8080 and `npm run dev` running) | All specs pass, including `publishing-explore.spec.ts` |

## Success criteria ↔ tests

| SC | Test | What it proves |
|---|---|---|
| SC-001 | e2e `publishing-explore.spec.ts` (timed step) | From the details screen, Make public, then Copy link; the link is copied in under 10 s |
| SC-002 | e2e `publishing-explore.spec.ts` | A fresh browser context with no session opens the copied link and sees the full recipe in one navigation |
| SC-003 | `ExplorePerformanceIT` | 10,000 public recipes from 100 users and 10,000 private ones. First, middle and last pages, with and without `q` (common and rare terms) and `classification`, each answer in < 1 s (95th percentile of 20 runs). `EXPLAIN` shows the partial indexes in use |
| SC-004 | `ExploreListIT` | For each filter × (no search / a search), paging with `size=7` returns every matching public recipe exactly once, newest published first, with ties ordered by `id`, and no private recipe. With recipes published and made private between pages, every recipe public throughout is still seen exactly once |
| SC-005 | `RecipeVisibilityIT`, `PublicRecipeApiIT` | Right after `PUT …/visibility` `PRIVATE` returns, the public GET is 404 for anonymous and other-user callers, and Explore leaves the recipe out (with and without `q`). Repeated 20 times with the make-private and the reads in parallel threads: no read that starts after the 200 sees the recipe |
| SC-006 | `RecipeVisibilityIT`, `PublicRecipeApiIT` | `PUT …/visibility` by another user, anonymously, without CSRF, or for unknown or malformed IDs is 404, 401 or 403, with the row unchanged. The JSON of each public response has exactly the documented members: no `ownerId`, `version`, `createdAt`, `updatedAt` or submission data |
| SC-007 | e2e `publishing-explore.spec.ts` | Journey 2: add a recipe through AI, make it public, find it in Explore while signed out, open it, then make it private and see the link answer "not available" and Explore leave it out |
| SC-008 | `SensitiveLoggingIT` (extended) | Unique markers in a published recipe's name and in an Explore `q` never appear in the captured logs |
| SC-009 | e2e `accessibility.spec.ts`, `keyboard.spec.ts` (extended) | Zero axe violations on Explore (results, nothing shared, no results, end), the public view, the owner details with the visibility section, and the open make-private dialog. Every user story can be done with the keyboard only |

Other tests:

- **Unit**:
  - `RecipeVisibilityTest`: parsing values, `REQUIRED` and `INVALID`.
  - `ExploreQueryTest`: `q` stripping, the 200 limit, U+0000, `LIKE` escaping of `\ % _`, the
    size range.
  - `ExploreCursorTest`: round trip; garbage, a wrong format, a bad UUID or a negative time is
    refused.
- **Integration**:
  - `RecipeVisibilityIT` also covers:
    - the published time is set on publish and cleared on make-private;
    - a republish gets a new time;
    - a repeated `PUBLIC` keeps the time;
    - `version` and `updatedAt` stay unchanged, and an edit loaded before the change still saves
      and does not revert visibility;
    - a visibility change racing a delete ends in either a deleted recipe or a 404;
    - logged events.
  - `PublicRecipeApiIT` also covers:
    - anonymous access needs no session, and no `Set-Cookie` session is created;
    - `Cache-Control: no-store`;
    - a username change shows in the public view and Explore (FR-PRF-04);
    - owner requests through the public endpoint get the public shape.
  - `RecipeApiIT` and `RecipeListIT` (extended): `visibility` and `publishedAt` in the responses;
    new recipes are `PRIVATE`.
  - `CsrfIT` (extended): `PUT …/visibility` without the token → 403.
  - `ApiDocsIT` (extended): the Explore tag and the visibility operation.
  - `FlywayMigrationIT`: version 7; the columns, constraints, extension and both partial indexes
    exist; existing rows are `PRIVATE`; a row breaking `recipe_published_at_ck` is refused.
  - `AccountDeletionIT` (extended): a deleted user's public recipes are gone from Explore.
- **Component**:
  - `ExplorePage`: URL ↔ controls, debounce, states, Load more, the sentinel on narrow widths
    (mocked `IntersectionObserver`), no overlapping loads, live announcements, cursor reset on
    `VALIDATION_FAILED`.
  - `ExploreCard`.
  - `RecipePage`: owner → owner view; signed-in non-owner → fallback to the public view; signed
    out → public view; both 404 → unavailable.
  - `VisibilitySection`: busy, success messages, errors.
  - `MakePrivateDialog`: exact wording, focus, Escape, busy, outcomes.
  - `ShareRecipe`: Copy link always present (clipboard, manual fallback); Share… only with `navigator.share`; cancelled sheet.
  - `PublicLayout`: links, `returnTo`.
  - `OpenLayout`.
  - `RequireAuth`: `/` signed out → `/explore`, and an ended session → Login.
  - `AppNav`: + Explore.
  - `returnTo`: `/explore`.
  - `RecipeCard`: visibility label.
  - `LoginPage` and `RegistrationPage`: the Explore link.

## Manual walk-through

1. Start the database, the backend (`.\mvnw spring-boot:run` in `backend/`) and the frontend
   (`npm run dev` in `frontend/`). Open <http://localhost:5173/> while signed out: Explore is
   shown with "No recipes have been shared yet.", and the header has Explore, Log in and Register.
2. Register, add a recipe through Add Recipe, and save it. Its card in My Recipes says
   **Private**.
3. Open it and choose **Make public**. The status says it is public, and "Published" appears.
   Choose **Copy link**: "Link copied." appears. Where the browser offers it, **Share…** opens the
   system share sheet.
4. Open the link in a private window. You see the full recipe "by *your username*", with only
   Share and no owner controls. Explore in that window lists the recipe. Search part of its name,
   filter Veg / Non-veg, and clear.
5. Back in the first window, choose **Make private**, read the dialog, press Escape (nothing
   changes), then confirm. Reload the private window: the recipe page says "Recipe not
   available", and Explore no longer lists it.
6. Make it public again: it is back at the top of Explore with a new published date.
7. On a phone-sized window (≤ 640 px) with more than 20 public recipes (use a seed script or the
   API), scroll Explore to the bottom: more load automatically, and **Load more** also works with
   the keyboard.
