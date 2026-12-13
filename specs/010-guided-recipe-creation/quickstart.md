# Quickstart: Validating Guided Recipe Creation

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md)

## Prerequisites

- Docker Desktop running (Testcontainers and the local database).
- Root `.env` set up from `.env.example`. For the failure walk-through, set
  `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`.
- For the admin journey (§7.8): `COOKNOTE_E2E_ADMIN_USERNAME` and `COOKNOTE_E2E_ADMIN_PASSWORD`,
  as in feature 009.
- No new settings are added by this feature.

## Automated checks

| Directory | Command |
|---|---|
| `backend/` | `.\mvnw verify` (unit tests, Testcontainers ITs, Spotless) |
| `frontend/` | `npm run lint`, `npm run format:check`, `npm test`, `npm run build` |
| root, then `frontend/` | `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1`, then `npm run test:e2e` |

## Tests mapped to success criteria

| Criterion | Proven by |
|---|---|
| SC-001 (sent in under 2 min, no waiting) | e2e `ai-recipe-journey.spec.ts`: from opening Add Recipe to the In review card, with no wait for analysis before landing on My Recipes |
| SC-002 (recipe visible within 10 s, no reload) | e2e journey 1 waits up to 10 s for the In review card to become a private recipe card; component test of the In review group polling and reloading the list |
| SC-003 (no text or photo lost) | ITs: edit/claim race, stale result after edit, failure keeps texts and photo, recovery after lease expiry, delete only by the owner's call, trigger refuses text change while `PROCESSING`, V12 migration of legacy rows |
| SC-004 (never published automatically) | ITs: success and admin-retry success create `PRIVATE` recipes with no `published_at`; e2e journey 1 checks "Private" and that Explore does not list it |
| SC-005 (switch from My Recipes in ≤ 2/3 steps) | Component tests for `VisibilitySwitch` and `MakePrivateDialog`; e2e `publishing-explore.spec.ts` uses the card switch |
| SC-006 (all nine journeys pass) | The full `npm run test:e2e` run; journeys 1, 7 and 8 rewritten for the new screens, the rest through `createRecipe` in `e2e/helpers.ts` |

## Manual walk-through (about 10 minutes)

1. Sign in as a user and open **Add Recipe**.
   - Click **Add recipe** with the form empty: three field messages appear, and nothing is sent.
2. Fill in Title "Paneer masala", Ingredients (one per line: `200 g paneer`, `2 onions`,
   `a little oil`), and Method. Add a JPEG photo, then click **Add recipe**.
   - You land on My Recipes with the notice, and an **In review** card shows the photo.
3. Within a few seconds, the card becomes a recipe card marked **Private**. Open it:
   - the name is your title, word for word;
   - the ingredients keep "a little";
   - the steps are numbered, and the photo is shown.
4. On My Recipes, switch it to **Public**, then check that Explore lists it. Switch it back to
   **Private**: the confirmation appears; confirm it.
5. With failure simulation on, add a recipe whose Method contains the line `#fake:provider-error`.
   The card says **Needs attention**. Open it:
   - the form is filled in, and **Retry** counts down;
   - remove the marker line and click **Save changes**: it goes back to In review, then becomes a
     recipe.
6. Add another recipe with `#fake:provider-error`. Open it, then **Delete** it and confirm: it is
   gone from My Recipes.
7. As an administrator, open AI analysis management for a failed entry:
   - Title, Ingredients and Method appear as separate blocks, with no photo;
   - **Retry**: the owner later finds a private recipe.
8. Old links: open `/submissions` (you land on My Recipes) and `/submissions/{id}` (you land on the
   entry, or on its recipe).
