# Quickstart: Public User Profiles

This is how to prove the feature works. Commands are the ones in `CLAUDE.md`.

- API: [contracts/profiles-api.md](contracts/profiles-api.md).
- Screens: [contracts/ui-screens.md](contracts/ui-screens.md).
- Schema: [data-model.md](data-model.md).

## Prerequisites

- Docker Desktop running, then `docker compose up -d --wait` (root).
- A root `.env` created from `.env.example`. This feature adds **no new settings**.
- `npm ci` and `npx playwright install chromium` in `frontend/`, once.
- An existing local database migrates to version 9 on the next backend start (one new index).

## Automated checks

| Directory | Command | Expect |
|---|---|---|
| `backend/` | `.\mvnw verify` | All unit tests and Testcontainers ITs pass, Spotless is clean, Flyway is at version 9 |
| `frontend/` | `npm run lint`, `npm run format:check`, `npm test`, `npm run build` | All pass |
| `frontend/` | `npm run test:e2e` (backend on 8080 and `npm run dev` running) | All specs pass, including `public-profiles.spec.ts` |

## Success criteria ↔ tests

| SC | Test | What it proves |
|---|---|---|
| SC-001 | e2e `public-profiles.spec.ts` (timed step) | Signed out, on a public recipe, one click on the creator's username shows the profile with its first cards in under 2 s |
| SC-002 | `ProfilePerformanceIT` | 100,000 recipes in total, 1,000 of them public for one user. Summary and first, middle and last recipe pages each answer in < 1 s (95th percentile of 20 runs). `EXPLAIN` shows `recipe_owner_public_published_idx` in use |
| SC-003 | `ProfileListIT` | A user with public and private recipes: only public ones listed and counted. After make-public, make-private, delete and username change, the next summary and list match exactly the user's public recipes |
| SC-004 | `ProfileApiIT` | After account deletion both endpoints answer 404 with the same members, `status`, `code`, `title` and `detail` as for a never-existing username, a malformed value and a reserved name; only `instance` (the request path) differs |
| SC-005 | `ProfileApiIT` | Summary JSON has exactly `username` and `publishedRecipeCount`; list items have exactly the `PublicRecipeSummary` members; no response contains the user's internal ID or a private recipe's ID or name |
| SC-006 | `ProfileListIT`, e2e `public-profiles.spec.ts` | After a rename the profile answers under the new name only, cards carry the new name, and recipe links still open; in the browser the creator link on the recipe view, Explore card and Saved card each opens the profile |
| SC-007 | e2e `accessibility.spec.ts`, `keyboard.spec.ts` (extended) | Zero axe violations on a profile with recipes, an empty profile, not found and `/profile`. Keyboard only: open a profile from a recipe's creator link, open a recipe from it and come back, reach Profile in the navigation, then Account settings and Log out |

Other tests:

- **Unit**: `ProfileRecipesQueryTest` (size range, cursor errors, defaults); `ProfileServiceTest`
  (malformed values rejected with `PROFILE_NOT_FOUND` before any query).
- **Integration**:
  - `ProfileApiIT` also covers: case-insensitive lookup returns the stored case; paging with `size=3`
    returns every public recipe once in `published_at DESC, id DESC` order; ties broken by ID;
    `Cache-Control: no-store`; open without a session; `POST`/`PUT`/`DELETE` on the paths are not
    allowed; 400 for bad `cursor`/`size` only after the profile exists.
  - Existing ITs extended: `FlywayMigrationIT` (version 9, index present and partial), `ApiDocsIT`
    (Profiles operations documented), `SensitiveLoggingIT` (a unique recipe-name marker never logged
    while profiles are read).
- **Component** (Vitest): `profileApi`, `ProfileView` (states, count wording for 0/1/many, paging,
  stored-case heading, invalid address without a request), `PublicProfilePage`,
  `PersonalProfilePage` (account link, Log out, owner empty text), `Avatar` (character, deterministic
  colour, `aria-hidden`, contrast of each pair ≥ 4.5:1), `CreatorLink`, `ExplorePage`, `SavedPage`,
  `PublicRecipeView` (creator link, Back to profile), `RecipeUnavailable` (Back to profile),
  `AppNav` (Profile and its current-state routes), `returnTo` (`/profile`, `/cooks/<name>`, rejects
  bad names), `AccountSettingsPage` (Log out still works through `useLogOut`).

## Manual check (optional)

1. Start the database, backend and frontend. Register **asha** and **ben** in two browsers.
2. As asha, add two recipes, make one public and keep one private.
3. Signed out, open Explore, then the public recipe, then **asha**: the profile shows "1 published
   recipe" and only that recipe.
4. As asha, choose **Profile** in the navigation: the same view, plus Account settings and Log out.
5. As asha, make the recipe private; reload asha's profile as a visitor: "0 published recipes".
6. As asha, change the username to **asha_k**: `/cooks/asha` shows "Profile not found";
   `/cooks/asha_k` shows the profile.
