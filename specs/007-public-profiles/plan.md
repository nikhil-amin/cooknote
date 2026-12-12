# Implementation Plan: Public User Profiles

**Branch**: `007-public-profiles` | **Date**: 2026-12-12 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/007-public-profiles/spec.md`

## Summary

Every user gets a public profile at `/cooks/{username}`, open without signing in. It shows the
username, a generated avatar, the number of published recipes and those recipes, newest published
first. Creator usernames on public recipes, Explore cards and Saved cards link to it. The signed-in
navigation's Account entry becomes **Profile** (`/profile`), the same view for the user's own name
plus Account settings and Log out. Nothing is stored: the profile is read from the account and its
public recipes, so publishing, making private, deleting, renaming and account deletion are reflected
at the next load.

**Backend** (new `profile` capability, research R1):
- **`GET /api/v1/public/profiles/{username}`** → `{ username, publishedRecipeCount }`, and
  **`GET /api/v1/public/profiles/{username}/recipes`** → Explore-shaped page with keyset `cursor`
  and `size` (R2, R7). Open, read-only, `no-store`; covered by the existing `GET /api/v1/public/**`
  permit, so no `SecurityConfig` change.
- **Lookup** is case-insensitive on the existing unique index, `USER` role only; malformed, unknown,
  reserved and deleted all give the same 404 `PROFILE_NOT_FOUND` (R3, R4).
- **Count** is computed in the same statement as the lookup; nothing is stored (R5).
- **Migration `V9`**: one partial index `recipe_owner_public_published_idx (owner_id, published_at
  DESC, id DESC) WHERE visibility = 'PUBLIC'` for the list and the count (R6).
- **No new settings, libraries, events or log entries** (R15).

**Frontend** (R9–R14):
- New `features/profile`: `ProfileView` (shared), `PublicProfilePage` at `/cooks/:username`,
  `PersonalProfilePage` at `/profile`, `Avatar`, `CreatorLink`, `profileApi`.
- `CreatorLink` replaces the plain username in `PublicRecipeView`, `ExploreCard` and `SavedCard`.
- "Back to {username}'s profile" in `PublicRecipeView` and `RecipeUnavailable` when opened from a
  profile.
- `AppNav`: Account → Profile. Log-out logic moves to a shared `useLogOut` hook. `safeReturnTo`
  allows `/profile` and `/cooks/<name>`.

**Tests**: unit tests for the list query and address check; Testcontainers ITs for the API, privacy
and consistency of list and count, rename and deletion, performance, logging and migration;
component tests for every new or changed module; a new e2e spec plus axe and keyboard checks.
Mapping in [quickstart.md](quickstart.md).

## Technical Context

**Language/Version**: Java 25 (LTS) backend; TypeScript 6.0 frontend on Node.js 26 (LTS).
Unchanged.

**Primary Dependencies**: **No new libraries.** Spring Boot 4.2 (MVC, `JdbcClient`), React 19,
React Router 8.

**Storage**: PostgreSQL 18. One migration, `V9__recipe_owner_public_index.sql`: one partial index
([data-model.md](data-model.md)). No tables or columns.

**Testing**: JUnit, AssertJ, Spring Boot Test with Testcontainers PostgreSQL; Vitest with Testing
Library; Playwright with axe.

**Target Platform**: Local developer machine (Windows 11 primary); evergreen desktop and mobile
browsers.

**Project Type**: Web application (backend + frontend monorepo).

**Performance Goals**: Summary and each recipe page answer in under 1 s with 100,000 recipes, 1,000
public for one user (SC-002), from `recipe_owner_public_published_idx` and keyset paging. One
statement per request, no N+1.

**Constraints**:
- **Spec scope**: username address under a fixed prefix, no redirect or username history; personal
  profile shows nothing owner-only (spec Clarifications). No uploads, bios, follows, counts beyond
  published recipes, or profile sharing control (requirements §8, spec Assumptions).
- **Never reveal a private recipe** on a profile, in the list or the count (FR-003).
- **Same 404** for every "not found" reason (FR-007).
- **Logging**: no new events; no recipe content.

**Scale/Scope**: Local MVP.
- **Backend**: about 8 new classes, 1 migration, 2 new endpoints, 0 changed responses.
- **Frontend**: about 10 new and 10 changed modules, 2 new screens, 1 new e2e spec.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Pre-design | Post-design |
|---|---|---|---|
| I. Stack and structure | React + Java; one module; capability packages; thin controllers; DTOs only | ✅ | ✅ New capability `profile` (R1): `ProfileController` delegates to `ProfileService`; DTOs are records (`ProfileSummary`, `ProfileRecipesPage`; items reuse `PublicRecipeSummary`). One-way dependencies `profile` → `recipe`, `account`; no cycles |
| II. Simplicity and scope | Traces to requirements; no exclusions; dependencies justified; nothing speculative | ✅ | ✅ Every FR traces to FR-PRF, FR-PUB, FR-EXP-08, FR-AUTH or FR-NAV. No stored profile, counter, username history or picture. No new libraries. Personal profile reuses the public endpoints (R11). The one new index is required by SC-002 (R6) |
| III. Testing | Unit tests for rules and validation; Testcontainers ITs for persistence and API; component and e2e tests | ✅ | ✅ SC-001 to SC-007 mapped in [quickstart.md](quickstart.md) |
| IV. Security and privacy | Server-side authorization; boundary validation; private never visible to others; nothing sensitive in logs | ✅ | ✅ `GET` only under the existing public permit; the caller is never consulted. Both queries filter `visibility = 'PUBLIC'`; DTOs have no internal ID or account fields. Username, `cursor` and `size` validated. Identical 404s. `USER` role only, so future roles are not exposed by default (R4). `no-store`. No new logging |
| V. Trustworthy AI | Original text immutable; AI never saves or publishes | ✅ | ✅ Not touched |
| VI. Data integrity | Flyway only; DB pagination and indexes | ✅ | ✅ V9 only. Keyset paging in SQL on a partial index. Count and lookup in one statement. Nothing derived is stored, so nothing can go stale |
| VII. Local-first | No cloud; non-interactive commands; config from env | ✅ | ✅ No new settings or steps |
| VIII. Decisions and approval | Decisions recorded; owner approval | ✅ | ✅ The owner approved all six decisions below on 2026-12-12. No ADR changes needed |

**Result**: PASS. The owner approved all decisions below on 2026-12-12. No Complexity Tracking entries.

## Owner decisions at plan review (2026-12-12)

All six items below were **approved** by the project owner.

1. **New `profile` capability** (research R1). Profiles get their own package that reads accounts and
   public recipes in SQL, like Explore and Saved already do. It owns no table and handles no events.
2. **API shape** (R2). Two open endpoints: `GET /api/v1/public/profiles/{username}` for the summary
   and `.../recipes` for keyset-paged cards in the Explore shape. Errors: 404 `PROFILE_NOT_FOUND`
   for every not-found reason; 400 `VALIDATION_FAILED` for bad `cursor`/`size`.
3. **Prefix `/cooks/`** (R10). Public profile at `/cooks/{username}`, personal profile at `/profile`.
4. **Only `USER` accounts have a profile** (R4). Today every account is `USER`; when the admin feature
   adds `ADMIN`, administrator profiles answer "not found" until that feature decides otherwise.
5. **Navigation** (R11, R14). Account → Profile in the same last position (My Recipes, Explore, Saved,
   Add Recipe, Profile). `/profile` has Account settings and Log out; `/account` keeps its own Log out.
6. **Migration V9** (R6). One partial index on recipes for the profile list and count, needed for
   SC-002.

`CLAUDE.md` ("Current state") and the README are updated during implementation. No ADR changes are
needed.

## Project Structure

### Documentation (this feature)

```text
specs/007-public-profiles/
├── spec.md
├── plan.md                      # This file
├── research.md                  # Phase 0: decisions R1–R15
├── data-model.md                # Phase 1: V9, derived views, invariants
├── quickstart.md                # Phase 1: validation guide (tests ↔ success criteria)
├── contracts/
│   ├── profiles-api.md          # New endpoints, errors
│   └── ui-screens.md            # Profile screens, creator links, navigation, ways back
├── checklists/
│   └── requirements.md
└── tasks.md                     # Phase 2 (/speckit-tasks; not created here)
```

### Source Code (repository root)

```text
backend/src/main/
├── java/com/nikhilamin/cooknote/
│   └── profile/                               # NEW capability
│       ├── ProfileController.java             # GET /api/v1/public/profiles/{username}[/recipes]
│       ├── ProfileService.java                # address check, summary, page + next cursor
│       ├── ProfileQueryRepository.java        # JdbcClient: summary (lookup + count), recipesPage
│       ├── ProfileRecipesQuery.java           # validated cursor and size
│       ├── ProfileErrors.java                 # PROFILE_NOT_FOUND
│       └── dto/ProfileSummary.java, ProfileRecipesPage.java
└── resources/db/migration/V9__recipe_owner_public_index.sql

backend/src/test/java/com/nikhilamin/cooknote/
├── profile/ProfileRecipesQueryTest.java, ProfileServiceTest.java, ProfileTestSupport.java
├── profile/ProfileApiIT.java, ProfileListIT.java, ProfilePerformanceIT.java
├── shared/security/SensitiveLoggingIT.java    # extended
├── shared/web/ApiDocsIT.java                  # extended
└── shared/config/FlywayMigrationIT.java       # version 9

frontend/
├── src/
│   ├── App.tsx                                # + /cooks/:username (OpenLayout), /profile (RequireAuth)
│   ├── auth/returnTo.ts (+ test)              # + /profile, /cooks/<name>
│   ├── components/AppNav.tsx (+ test)         # Account → Profile
│   ├── components/OpenLayout.test.tsx         # expects Profile, not Account
│   ├── features/profile/                      # NEW
│   │   ├── profileApi.ts (+ test)
│   │   ├── ProfileView.tsx (+ test)
│   │   ├── PublicProfilePage.tsx (+ test), PersonalProfilePage.tsx (+ test)
│   │   ├── Avatar.tsx (+ test), CreatorLink.tsx (+ test)
│   │   ├── fromProfile.ts, testData.ts
│   │   └── profile.css
│   ├── features/account/
│   │   ├── useLogOut.ts                       # NEW, moved out of AccountSettingsPage
│   │   └── AccountSettingsPage.tsx (+ test)   # uses useLogOut
│   ├── features/explore/ExploreCard.tsx       # CreatorLink (ExplorePage.test)
│   ├── features/saved/SavedCard.tsx           # CreatorLink (SavedPage.test)
│   └── features/recipes/
│       ├── PublicRecipeView.tsx (+ test)      # CreatorLink, Back to profile
│       └── RecipeUnavailable.tsx (+ test)     # Back to profile
└── e2e/
    ├── helpers.ts                             # navLink 'Profile' (was 'Account'); openAccountSettings via Profile
    ├── public-profiles.spec.ts                # NEW: SC-001, SC-006, rename, privacy
    ├── account-journey.spec.ts                # 3 places: reach Account settings via Profile
    └── keyboard.spec.ts, accessibility.spec.ts    # Account path via Profile; + profile screens (SC-007)

docs: README.md (public profiles), CLAUDE.md (current state).
```

**Structure Decision**: The monorepo layout is unchanged. Backend work is a new read-only `profile`
capability plus one index migration. On the frontend, the new `features/profile` folder holds both
profile screens, the avatar and the creator link, which Explore, Saved and the public recipe view
use.

## Complexity Tracking

No constitution violations to justify.
