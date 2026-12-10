# Quickstart: Recipe Management

How to prove this feature works. Commands are the ones in `CLAUDE.md`. API details are in
[contracts/recipes-api.md](contracts/recipes-api.md), and screens are in
[contracts/ui-screens.md](contracts/ui-screens.md).

## Prerequisites

- Docker Desktop running; `docker compose up -d --wait` (root).
- Root `.env` from `.env.example`. **No new settings** in this feature.
- `npm ci` and `npx playwright install chromium` in `frontend/` (once).

## Automated checks

| Directory | Command | Expect |
|---|---|---|
| `backend/` | `.\mvnw verify` | All unit and Testcontainers ITs pass; Spotless clean; Flyway at version 6 |
| `frontend/` | `npm run lint`, `npm run format:check`, `npm test`, `npm run build` | All pass |
| `frontend/` | `npm run test:e2e` (backend on 8080 and `npm run dev` running) | All specs pass, including `recipe-management.spec.ts` |

## Success criteria ↔ tests

| SC | Test | What it proves |
|---|---|---|
| SC-001 | e2e `recipe-management.spec.ts` (timed step) | Search for a known name among the seeded recipes and open its details in under 15 s |
| SC-002 | `RecipeListPerformanceIT` | 1,000 recipes for one user; every page of every sort, with and without `q` and `classification`, answers in < 1 s (95th percentile of 20 runs) |
| SC-003 | `RecipeListIT` | For each filter × sort × (no search / a search), paging through with `size=7` returns every match exactly once, in the expected order; ties in name and time are ordered by `created_at`, `id` |
| SC-004 | `RecipeTest`, `RecipeApiIT`, `formatMinutes.test.ts`, `RecipeDetailsPage.test.tsx` | `totalMinutes` and display for (set, set), (set, null), (null, set), (null, null), including 0 |
| SC-005 | `RecipeEditConcurrencyIT` | Two `PUT`s with the same `version` sent at the same time: exactly one 200 and one 409 in every run (repeated 20 times) |
| SC-006 | `RecipeDeletionIT` | After `DELETE`: no `recipe`, `recipe_ingredient`, `recipe_step`, `submission` or `analysis_attempt` rows for that recipe; the user's other recipes and submissions are unchanged. When the submission delete fails (a test listener that throws), the recipe is still there (rollback). Two simultaneous deletes: one 204 and one 404 |
| SC-007 | `RecipeOwnershipIT` | GET, PUT and DELETE of another user's recipe, an unknown ID and a malformed ID: all 404 `RECIPE_NOT_FOUND`, with the database unchanged; the list never contains foreign recipes |
| SC-008 | e2e `recipe-management.spec.ts` | Add a recipe through AI → find it by search → edit → see the change in details → delete → it is gone from My Recipes and its link shows not-found |
| SC-009 | `SensitiveLoggingIT` (extended) | Unique markers in a recipe name, in edited steps and in `q` never appear in the captured logs |
| SC-010 | e2e `accessibility.spec.ts`, `keyboard.spec.ts` (extended) | Zero axe violations on My Recipes (with results, empty, no results), Details, the open delete dialog and Edit; every user story done with the keyboard only |

Other tests:

- **Unit**:
  - `RecipeListQueryTest`: parameter validation, `q` stripping, U+0000.
  - `RecipeSortTest`: every value maps to its clause; unknown values are refused.
- **Integration**:
  - `RecipeApiIT`: details, edit, validation field paths, version conflict, unchanged
    `createdAt`, `id` and source.
  - `CsrfIT` (extended): `PUT`/`DELETE` without the token → 403.
  - `ApiDocsIT` (extended).
  - `FlywayMigrationIT`: version 6; the old index is gone and the new ones exist.
  - `AccountDeletionIT`: unchanged and still green.
- **Component**:
  - `MyRecipesPage`: URL ↔ controls, debounce, states, Load more, flash.
  - `RecipeDetailsPage`.
  - `DeleteRecipeDialog`: focus, Escape, busy, outcomes.
  - `EditRecipePage`: prefill, save, 400, 409 reload, 404.
  - `AppNav`: `aria-current`, links.
  - `SubmissionPage` saved view links.
  - The moved editor tests.
  - `AccountSettingsPage` log out.

## Manual walk-through

1. Start the database, backend (`.\mvnw spring-boot:run`) and frontend (`npm run dev`). Open
   http://localhost:5173 and register or sign in. My Recipes shows the empty state.
2. **Add Recipe** → paste the FR-AI-01 example → Analyse Recipe → Review draft → Save Recipe.
   The confirmation offers **View recipe** and **My Recipes**.
3. **View recipe**: the details show Veg, the ingredients as written, numbered steps, and "Not
   specified" for the times.
4. **Edit**: set preparation 10 and cooking 20, rename it to "Paneer Butter Masala", and save.
   The details show a total of 30 minutes.
5. Add two more recipes (for example "Butter chicken …" and "Dal tadka …"). In My Recipes:
   - type `BUTTER`, and two results are shown;
   - choose **Veg**, and only the paneer dish is shown;
   - sort **Name A–Z**;
   - open a recipe and press Back, and the query is still applied.
6. Open the same recipe's Edit screen in two tabs. Save in tab 1, then save in tab 2: tab 2 shows
   "This recipe was changed somewhere else." **Reload latest version** shows tab 1's values.
7. On the details, choose **Delete**. Press Escape, and focus returns to Delete. Choose Delete →
   **Delete recipe**. My Recipes shows "Recipe deleted." The old recipe URL shows not-found, and
   so does the old submission URL (`/submissions/<id>`).
8. Resize to a phone width: the navigation is a bottom bar with My Recipes, Add Recipe and
   Account, and nothing is hidden behind it. Under Account settings, **Log out** works.
