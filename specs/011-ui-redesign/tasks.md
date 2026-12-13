---
description: "Task list for feature 011, frontend UI/UX redesign"
---

# Tasks: Frontend UI/UX Redesign

**Input**: Design documents from `specs/011-ui-redesign/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/design-system.md](contracts/design-system.md),
[contracts/screens.md](contracts/screens.md), [quickstart.md](quickstart.md)

**Tests**: Mandatory (Constitution III). New tests are written first and must fail on today's UI.
Existing tests change only where they assert on presentation or on the one approved copy change
(FR-023).

**Owner decisions (plan review, 2026-12-13)**:

- Cards show **Total** and **Updated** (My Recipes) or **Total** and **By**/**Published**
  (other lists) in the info strip. Prep / Cook / Total / Serves appear on recipe details only
  (research R7).
- On cards, "Total time not specified" becomes **"Not given"** inside the strip; elsewhere the
  copy is unchanged (R10).
- Two OFL font packages are added; ADR-0016 records them (R2).

**Design authority for every UI task**:

- [contracts/design-system.md](contracts/design-system.md) for tokens, type and components.
- [contracts/screens.md](contracts/screens.md) for per-screen layout.
- The direction contract in `.impeccable/surfaces/frontend-src-features-recipes-myrecipespage-tsx.md`.
- The chosen sketch `.impeccable/mocks/decision/assigned.html`.
- Before any UI edit, read `.claude/skills/impeccable/reference/craft-floor.md` (Impeccable
  setup step 3).
- Keep every route, accessible name, role, `aria-*` and visible string (FR-022). The `.form-summary`
  and `.field__toggle` classes stay.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on unfinished tasks)
- **[Story]**: US1–US6 from spec.md
- All paths are relative to the repository root.

---

## Phase 1: Setup

**Purpose**: fonts and the ADR that justifies them.

- [X] T001 Add `@fontsource-variable/bricolage-grotesque@~5.3` and `@fontsource/barlow-semi-condensed@~5.3` to dependencies in `frontend/package.json` and `frontend/package-lock.json` with `npm install` (research R2)
- [X] T002 Import only the Latin subsets in `frontend/src/main.tsx`: Bricolage variable with `opsz`/`wght` axes, Barlow Semi Condensed 500/600/700; confirm with `npm run build` that the emitted font files total ≤ 150 KB (plan Performance Goals)
- [X] T003 [P] Write `docs/adr/0016-frontend-design-system.md` (status Proposed) from `docs/adr/template.md`: plain CSS on tokens, the Seed packet direction, bundled OFL fonts, DESIGN.md as the design record; and add its row to `docs/adr/README.md`

---

## Phase 2: Foundational (blocking prerequisites)

**Purpose**: tokens, base styles and shared presentational components that every story uses.

**⚠️ CRITICAL**: no user story work starts until this phase is complete.

### Tests first (must fail before T009–T013 exist)

- [X] T004 [P] Component test `frontend/src/components/FoodMark.test.tsx`: Veg renders the word "Veg" and a dot mark; Non-veg renders "Non-veg" and a triangle mark; with `withLabel={false}` the word is still in the accessible name (data-model.md › Shared components › FoodMark)
- [X] T005 [P] Component test `frontend/src/components/StateBadge.test.tsx`: each state (`IN_REVIEW`, `NEEDS_ATTENTION`, `PRIVATE`, `PUBLIC`) renders its existing word ("In review", "Needs attention", "Private", "Public") and a decorative icon (`aria-hidden`) (data-model.md › UI state vocabulary)
- [X] T006 [P] Component test `frontend/src/components/InfoStrip.test.tsx`: renders label/value cells in order; `omitEmpty` drops items with a null value; without `omitEmpty` a null value renders "Not given" (data-model.md › Shared components › InfoStrip; research R7)
- [X] T007 [P] Component test `frontend/src/components/EmptyState.test.tsx`: renders the title as a heading, the body text and the optional action link or button

### Implementation

- [X] T008 Rewrite `frontend/src/styles/tokens.css` with every token group (data-model.md › Design tokens: Colour, Colour roles, Type, Space, Radius, Line, Elevation, Layout, Motion; values from research R4/R5); keep the old variable names as aliases to the new roles until T061 removes them, so the screens not yet restyled keep working
- [X] T009 Rewrite `frontend/src/styles/global.css`: body on `--font-text` 16 px/1.5, headings charcoal (not forest), focus ring (design-system §1), `::selection` sage, `text-wrap: balance` on headings, reduced-motion rule kept (research R11); add `<meta name="theme-color" content="#F8F6EF">` in `frontend/index.html`
- [X] T010 Create `frontend/src/styles/components.css` with the shared component styles (design-system §3: buttons primary/secondary/quiet/destructive/busy, chips, packet card and grid, in-review packet, info strip, food mark, state badge, empty state, notices, dialogs as phone sheet and desktop centred, skeleton shimmer), and import it in `frontend/src/main.tsx` after `global.css`
- [X] T011 [P] Create `frontend/src/components/icons/Icon.tsx`: inline SVG set (book, compass, plus, bookmark, person, search, sort, camera, lock, globe, alert, check, close, chevron, clock, logout), 24 px viewBox, 1.8 px stroke, `currentColor`, always `aria-hidden="true"` (research R8)
- [X] T012 [P] Create `frontend/src/components/FoodMark.tsx` and make `frontend/src/features/recipes/ClassificationBadge.tsx` a thin wrapper around it, so call sites keep working (makes T004 pass)
- [X] T013 [P] Create `frontend/src/components/StateBadge.tsx`, `frontend/src/components/InfoStrip.tsx` and `frontend/src/components/EmptyState.tsx` (makes T005–T007 pass)
- [X] T014 Run `npm run lint`, `npm run format:check`, `npm test` and `npm run build` in `frontend/`; all pass

**Checkpoint**: the foundation is ready; user stories can start.

---

## Phase 3: User Story 1 - Browse and read my recipes comfortably on a phone (Priority: P1) 🎯 MVP

**Goal**: My Recipes as a shelf of consistent packet cards, and recipe details with a framed photo
and readable ingredients and steps.

**Independent Test**: at 375 × 667 and 1280 × 800, open My Recipes with recipes with and without
photos (including a tall portrait photo) and open recipe details. Cards have the same shape, the
photo is ≤ 50% of the viewport height and the title is visible on load.

### Tests for User Story 1 (write first, must fail on today's UI)

- [X] T015 [P] [US1] Add a tall portrait fixture `frontend/e2e/fixtures/dish-tall.jpg` (about 600 × 1600, a plain generated image with no people or text)
- [X] T016 [US1] Create `frontend/e2e/visual-layout.spec.ts` with test "recipe details photo is framed" (SC-001): at 375 × 667 register, add a recipe with `dish-tall.jpg`, wait until it is saved, open its details, and assert the photo's bounding box height ≤ 0.5 × viewport height and the recipe name heading is in the viewport; reuse helpers from `frontend/e2e/helpers.ts`
- [X] T017 [P] [US1] Update the card assertions for the approved copy change ("Not given" in the Total cell instead of "Total time not specified") in `frontend/src/features/recipes/MyRecipesPage.test.tsx`

### Implementation for User Story 1

- [X] T018 [P] [US1] Restyle photo frames in `frontend/src/components/photo/photo.css`, `PhotoThumbnail.tsx` and `RecipePhotoImage.tsx`: aspect-ratio frames, `object-fit: cover`, placeholder on missing or failed, `max-height: 50svh` on details, the ≤ 28 rem desktop column (research R6; design-system §5); keep the `PhotoThumbnail` test behaviour
- [X] T019 [US1] Rebuild `frontend/src/features/recipes/RecipeCard.tsx` as the packet card (design-system §3 Packet card): picture window with the FoodMark tag and the Public tag, a 2-line clamped title link, `InfoStrip` with Total ("Not given" when null) and Updated (the existing relative `<time>` with its absolute title), and the footer with the existing `VisibilitySwitch`
- [X] T020 [P] [US1] Restyle `frontend/src/features/recipes/VisibilitySwitch.tsx` with a lock/globe icon and its existing words (states without colour, design-system §1)
- [X] T021 [US1] Rebuild `frontend/src/features/recipes/EntryCard.tsx` and `InReviewGroup.tsx` as in-review packets: dashed outline for In review, solid danger outline for Needs attention, using `StateBadge` with the existing words; the whole packet stays one link (design-system §3 In review packet)
- [X] T022 [US1] Restyle `frontend/src/features/recipes/MyRecipesPage.tsx` to the chosen sketch (contracts/screens.md row `/`; direction contract FIRST VIEWPORT): wordmark, 34 px title and count line, search field with sort control, Veg/Non-veg chips with FoodMark, the In review section, a section heading, the responsive packet grid (1/2/3/4 columns, whole cards only), "Load more" as a quiet button, skeleton packets while loading (keep the "Loading recipes…" status text), and EmptyState for empty, no results and load error with the existing strings
- [X] T023 [US1] Rewrite `frontend/src/features/recipes/recipes.css` on tokens only, removing the styles T019–T022 replace
- [X] T024 [US1] Restyle `frontend/src/features/recipes/RecipeBody.tsx`: FoodMark and title, an `InfoStrip` with `omitEmpty` for Prep/Cook/Total/Serves (Total only when both durations are known, FR-REC-04), Ingredients as hairline rows with the quantity in bold, Method as numbered steps with forest label-face numerals, body 16 px at ≤ 65ch
- [X] T025 [US1] Restyle `frontend/src/features/recipes/RecipeDetailsPage.tsx`, `PhotoSection.tsx`, `VisibilitySection.tsx` and `ShareRecipe.tsx`: photo then content on phones; two columns at ≥ 64 rem (left: photo, strip, ingredients sticky; right: title, visibility, method, meta, actions); Delete set apart as destructive (contracts/screens.md row `/recipes/:id` owner)
- [X] T026 [P] [US1] Restyle `frontend/src/features/recipes/PublicRecipeView.tsx`, `RecipePage.tsx` and `RecipeUnavailable.tsx` on the same layout without owner controls; RecipeUnavailable uses EmptyState with its existing text
- [X] T027 [US1] Run `npm test` and `npx playwright test e2e/visual-layout.spec.ts e2e/recipe-management.spec.ts e2e/recipe-photos.spec.ts` with the app running; T016 now passes and nothing regresses
- [X] T028 [US1] Impeccable check of the lead screen: run `.claude/skills/impeccable/scripts/impeccable first-viewport http://localhost:5173/ --capture .impeccable/review` signed in with sample recipes. Compare `mobile.png` with `.impeccable/mocks/decision/assigned.html` (arrangement, palette, type, density), fix gaps in one batch, and recapture once

**Checkpoint**: US1 is usable on its own; this is the MVP demo of the new look.

---

## Phase 4: User Story 2 - Add and edit recipes with compact, clear forms (Priority: P1)

**Goal**: compact, well-proportioned forms everywhere, with inline errors and unchanged
behaviour.

**Independent Test**: open Add Recipe, an in-review entry, edit, login, registration and the
account forms at 375 px and 1280 px; submit them empty and valid. Fields are 44 px tall, errors
sit next to their fields, and the Title field plus the Ingredients label are in the first viewport.

### Tests for User Story 2 (write first)

- [X] T029 [US2] Add test "add recipe first viewport" (SC-002) to `frontend/e2e/visual-layout.spec.ts`: at 375 × 667, signed in, open `/recipes/new`; assert the Title textbox and the Ingredients label are fully inside the viewport and the Title input's height is between 44 and 52 px
- [X] T030 [P] [US2] Extend `frontend/src/features/submissions/RecipeEntryForm.test.tsx` to assert each field error is linked to its field (`aria-describedby`) and that focus moves to the error summary (existing `.form-summary` behaviour) after the restyle

### Implementation for User Story 2

- [X] T031 [US2] Rewrite `frontend/src/components/forms/forms.css` to research R9 (44 px fields, 16 px text, control-line border, label above, hint, inline error with icon, text areas that grow capped at 60svh, full-width primary on phones, forms ≤ 40 rem); keep `.form-summary` and `.field__toggle`
- [X] T032 [P] [US2] Restyle `frontend/src/components/forms/TextField.tsx`, `TextAreaField.tsx` and `PasswordField.tsx` (error icon from `Icon`, show/hide control with a 44 px target) without changing props, ids or `aria-*`
- [X] T033 [P] [US2] Restyle `frontend/src/components/forms/SubmitButton.tsx` (busy spinner icon, `aria-disabled` kept) and `FormErrorSummary.tsx` (a danger-tint notice with the alert icon; class and focus kept)
- [X] T034 [US2] Restyle `frontend/src/components/photo/PhotoPicker.tsx` with a bounded 4:3 preview ≤ 16 rem, the camera icon, and errors in the field error style (research R6)
- [X] T035 [US2] Restyle `frontend/src/features/submissions/RecipeEntryForm.tsx`, `AddRecipePage.tsx` and `submissions.css`: title "Add recipe" and the explainer, Ingredients 5 rows, Method 8 rows, picker, and the **Add recipe** primary at the end (contracts/screens.md row `/recipes/new`)
- [X] T036 [US2] Restyle `frontend/src/features/submissions/InReviewPage.tsx` and `RetryCountdown.tsx`: a StateBadge banner with the existing failure text and countdown, the shared form, and Retry / Save changes / Delete with Delete set apart (contracts/screens.md row `/in-review/:id`)
- [X] T037 [US2] Restyle the recipe editor in `frontend/src/components/recipe-editor/recipeEditor.css`, `RecipeContentFields.tsx` (the existing radio fieldset drawn as two tiles with FoodMark), `IngredientListEditor.tsx`, `StepListEditor.tsx` and `rowList.tsx` (icon buttons with 44 px targets and their existing accessible names), and `frontend/src/features/recipes/EditRecipePage.tsx` (contracts/screens.md row `/recipes/:id/edit`)
- [X] T038 [P] [US2] Restyle `frontend/src/features/auth/LoginPage.tsx` and `RegistrationPage.tsx`: wordmark and tagline above a centred card; the no-recovery text as an info notice (FR-AUTH-02)
- [X] T039 [P] [US2] Restyle `frontend/src/features/account/AccountSettingsPage.tsx`, `ChangePasswordPage.tsx` and `DeleteAccountPage.tsx`: grouped sections; on Delete account the warning as a danger notice and "Delete my account" as a destructive button on its own row (`button--danger` class kept, it is asserted)
- [ ] T040 [US2] Run `npm test` and `npx playwright test e2e/visual-layout.spec.ts e2e/ai-recipe-journey.spec.ts e2e/account-journey.spec.ts e2e/ai-failure-retry.spec.ts`; all pass

**Checkpoint**: US1 and US2 work on their own.

---

## Phase 5: User Story 3 - Move around the app easily on any screen size (Priority: P1)

**Goal**: a phone tab bar with a raised Add Recipe action, a desktop top bar, and consistent
signed-out and admin frames.

**Independent Test**: reach every destination by touch at 375 px and by keyboard at 1280 px,
signed in and signed out. The skip link comes first, the current page is marked without colour,
and nothing sits under the tab bar.

### Tests for User Story 3 (write first)

- [X] T041 [US3] Add a 320 × 640 viewport to `VIEWPORTS` in `frontend/e2e/accessibility.spec.ts` (SC-004; all existing checks then also run at 320 px)
- [X] T042 [P] [US3] Extend `frontend/src/components/AppNav.test.tsx`: the five links keep their names ("My Recipes", "Explore", "Add Recipe", "Saved", "Profile"), exactly one has `aria-current="page"` on each route, and Profile is current on `/account*`

### Implementation for User Story 3

- [X] T043 [US3] Rebuild `frontend/src/components/AppNav.tsx` and `AppNav.css` to research R8 and design-system §4: `Icon` instead of the glyphs; bottom tab bar under 48 rem with a raised 56 px Add Recipe circle labelled "Add Recipe"; safe-area padding; a sticky top bar from 48 rem with the wordmark, destinations and an Add Recipe primary button; the current page by underline plus `aria-current`; the skip link restyled; page bottom padding and `scroll-padding-bottom` kept
- [X] T044 [P] [US3] Restyle `frontend/src/components/PublicLayout.tsx` and `PublicLayout.css`: top bar with the wordmark, Explore, Log in and Create account (primary) at every width
- [X] T045 [P] [US3] Apply the content frame (72 rem max, 20/32 px gutters) in `frontend/src/components/SignedInLayout.tsx`, `OpenLayout.tsx` and `PageShell.tsx` without changing their routing logic
- [X] T046 [US3] Run `npm test` and `npx playwright test e2e/accessibility.spec.ts e2e/keyboard.spec.ts`; all pass at 320, 390 and 1280 px

**Checkpoint**: US1–US3 (all P1 stories) are complete.

---

## Phase 6: User Story 4 - Discover and save other cooks' recipes (Priority: P2)

**Goal**: Explore, Saved and profiles on the same packet cards and states.

**Independent Test**: browse Explore and a public profile signed out, search with no match, then
save and unsave a recipe signed in, at 375 px and 1280 px.

### Tests for User Story 4 (update first)

- [X] T047 [P] [US4] Update the "Total time not specified" card assertions to "Not given" in `frontend/src/features/explore/ExplorePage.test.tsx`, `frontend/src/features/saved/SavedCard.test.tsx`, `frontend/src/features/saved/SavedPage.test.tsx` and `frontend/src/features/profile/ProfileView.test.tsx`

### Implementation for User Story 4

- [X] T048 [P] [US4] Rebuild `frontend/src/features/explore/ExploreCard.tsx` as the packet card (strip: Total, By with the creator link) and restyle `ExplorePage.tsx` and `explore.css`: title, search, chips, grid, visible "Load more" fallback (FR-EXP-07), and the no-results EmptyState with "Clear search"
- [X] T049 [P] [US4] Rebuild `frontend/src/features/saved/SavedCard.tsx` as the packet card with the existing unsave control in the footer, and restyle `SavedPage.tsx`, `SaveRecipeButton.tsx` (bookmark icon plus its existing words) and `saved.css`, with an EmptyState linking to Explore
- [X] T050 [P] [US4] Restyle `frontend/src/features/profile/ProfileView.tsx`, `PersonalProfilePage.tsx`, `ProfileNotFound.tsx` and `profile.css`: username title and count, packet grid, Account settings and Log out as grouped rows with chevrons on `/profile`, EmptyState for none and for not found (contracts/screens.md rows `/profile`, `/cooks/:username`)
- [X] T051 [US4] Run `npm test` and `npx playwright test e2e/publishing-explore.spec.ts e2e/saved-recipes.spec.ts e2e/public-profiles.spec.ts`; all pass

**Checkpoint**: US4 works on its own.

---

## Phase 7: User Story 5 - Clear feedback in every state (Priority: P2)

**Goal**: one presentation per state kind (FR-017) and in-app dialogs only (FR-018).

**Independent Test**: trigger each FR-017 state (empty account, failure simulation, a stopped
backend, an oversized photo, a wrong password, a signed-out visit to a private recipe) and check
that each kind looks the same everywhere.

### Tests for User Story 5

- [X] T052 [US5] Add the delete-recipe and make-private dialogs at phone width to the scans in `frontend/e2e/accessibility.spec.ts` (open the dialog, run `expectAccessible`, press Escape), next to the existing delete-entry dialog scan

### Implementation for User Story 5

- [X] T053 [P] [US5] Restyle the native dialogs `frontend/src/features/recipes/DeleteRecipeDialog.tsx`, `MakePrivateDialog.tsx`, `RemovePhotoDialog.tsx` and `frontend/src/features/submissions/DeleteEntryDialog.tsx` to design-system §3 Dialogs (bottom sheet on phones, centred on desktop, destructive action set apart and outlined until focus); wording and focus handling unchanged; `RemovePhotoDialog` button class assertion kept
- [X] T054 [P] [US5] Restyle the notices driven by `frontend/src/components/useNavigationNotice.ts` and every inline success, error and network message, using the notice style (design-system §3 Notices) with the existing `aria-live` regions and strings; audit with `grep -rn 'role="alert"\|aria-live' frontend/src --include=*.tsx`
- [X] T055 [P] [US5] Restyle `frontend/src/features/common/NotFoundPage.tsx` with EmptyState and a link home
- [X] T056 [US5] Sweep every list and detail screen for loading (skeleton plus the existing status text), empty, no-results and error states, and for photo upload errors, retry cooldown, auth errors and unauthorized views; replace one-off markup with EmptyState, notices and skeletons; record any screen changed in the task note
- [ ] T057 [US5] Run `npm test` and `npx playwright test e2e/accessibility.spec.ts e2e/recipe-management.spec.ts e2e/ai-failure-retry.spec.ts`; all pass

**Checkpoint**: US5 is complete.

---

## Phase 8: User Story 6 - Administrators monitor analysis on the same design system (Priority: P3)

**Goal**: admin screens in the same system, laid out for scanning.

**Independent Test**: sign in as the bootstrap administrator; use the dashboard, the list, the
details and retry at 375 px and 1280 px.

- [X] T058 [US6] Restyle `frontend/src/features/admin/AdminLayout.tsx` (top bar with the wordmark and an "Admin" chip, the admin destinations), `AdminDashboardPage.tsx` (stat tiles: label caps over a 34 px number, 2 columns on phones and 4 on desktop), `AdminSubmissionsPage.tsx` (status tabs as chips; the existing `table` with aligned columns and a sticky header on desktop, stacked rows on phones; statuses with StateBadge-style words) and `AdminSubmissionPage.tsx` (text block, status, attempt timeline, Retry primary) with `admin.css` on tokens (contracts/screens.md admin rows)
- [X] T059 [P] [US6] Restyle `frontend/src/features/status/StatusPage.tsx` and `StatusPage.css` (wordmark, tagline kept as the text "Your recipes, your way.", status rows)
- [ ] T060 [US6] Run `npm test` and `npx playwright test e2e/admin-retry.spec.ts e2e/status.spec.ts` with `COOKNOTE_E2E_ADMIN_USERNAME`/`PASSWORD` set; all pass

**Checkpoint**: every screen is on the new design system.

---

## Phase 9: Polish and cross-cutting concerns

- [X] T061 Remove the old token aliases from `frontend/src/styles/tokens.css` and every raw hex, px font size, ad-hoc radius or shadow outside `tokens.css`; check with `grep -rnE '#[0-9a-fA-F]{3,6}\b|font-size: *[0-9.]+px' frontend/src --include=*.css` (only `tokens.css` may match) (design-system §1)
- [X] T062 Run the full frontend checks in `frontend/`: `npm run lint`, `npm run format:check`, `npm run build`, `npm test`; report results verbatim
- [ ] T063 Run the full end-to-end suite `npm run test:e2e` in `frontend/` with the app running (failure simulation on, admin credentials set); all nine critical journeys and the accessibility scans at 320/390/1280 px pass (SC-003, SC-004, SC-005, SC-007); report results verbatim
- [X] T064 Impeccable captures: run `.claude/skills/impeccable/scripts/impeccable first-viewport <url> --capture .impeccable/review` for My Recipes, recipe details (tall photo), Add Recipe, Explore and the admin dashboard; open every capture once and confirm none is blank or half-loaded
- [X] T065 Run `.claude/skills/impeccable/scripts/impeccable detect --json` on `frontend/src` once; fix the mechanical findings
- [X] T066 Spawn the `impeccable-finish-reviewer` agent with the spec, the direction contract, the chosen sketch, the captures, the detector findings and `craft-floor.md`; apply the fixes from its disposition in one batch and recapture for its verdict pass (SC-006)
- [X] T067 Spawn the `impeccable-documenter` agent to write `DESIGN.md` and `.impeccable/design.json` from the shipped build (FR-004); if `DESIGN.md` already exists, ask the owner whether to refresh, overwrite or merge
- [X] T068 [P] Update `CLAUDE.md` "Current state" with one bullet for feature 011 (design system in `frontend/src/styles` and `DESIGN.md`, fonts, ADR-0016, `PRODUCT.md`, Impeccable files) and note in "Open items" that ADR-0016 awaits acceptance until the owner accepts it
- [X] T069 [P] Confirm presentation-only scope: `git diff --stat master -- backend/` prints nothing (FR-022), and nothing on the requirements §8 list was added (FR-024)
- [X] T070 Walk through `specs/011-ui-redesign/quickstart.md` §4 at 390 × 844 and 1280 × 800, then ask the owner to review the captures and sign off (SC-008)

---

## Dependencies and execution order

### Phase dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: needs T001–T002; blocks every story.
- **US1 (Phase 3)**: after Phase 2. It is the lead screen and should be finished and captured
  (T028) before the other stories, so they follow its look.
- **US2 (Phase 4)** and **US3 (Phase 5)**: after Phase 2; they can run alongside US1, but
  starting after T028 is recommended so they follow the approved lead screen.
- **US4 (Phase 6)**: needs the packet card from US1 (T019).
- **US5 (Phase 7)**: after US1, US2 and US4 (it sweeps their states).
- **US6 (Phase 8)**: after Phase 2 and US3 (top bar grammar).
- **Polish (Phase 9)**: after all stories.

### Within each story

Tests first and failing, then components, then screens, then the story's test run.

### Parallel opportunities

- T003 alongside T001–T002.
- T004–T007 together; T011, T012 and T013 together.
- US1: T015, T017, T018, T020 and T026 in parallel with the card and screen work.
- US2: T032, T033, T038 and T039 touch separate files.
- US4: T048, T049 and T050 are fully independent.
- US5: T053, T054 and T055.
- T068 and T069.

## Parallel example: User Story 4

```text
Task: "T048 [US4] Explore card and page in frontend/src/features/explore/"
Task: "T049 [US4] Saved card and page in frontend/src/features/saved/"
Task: "T050 [US4] Profile screens in frontend/src/features/profile/"
```

## Implementation strategy

### MVP first (User Story 1)

1. Phases 1–2: fonts, tokens, shared components.
2. Phase 3: My Recipes and recipe details. This fixes the full-screen photo and shows the new
   look.
3. **Stop and validate**: run T027 and T028, and show the owner the lead-screen captures before
   rolling the look out to the other screens.

### Incremental delivery

US2 (forms) → US3 (navigation) completes the P1 set; then US4 → US5 → US6 → Polish. Each phase
ends with its own test run, so the app stays shippable after every checkpoint.
