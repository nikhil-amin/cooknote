# Implementation Plan: Frontend UI/UX Redesign

**Branch**: `011-ui-redesign` | **Date**: 2026-12-13 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/011-ui-redesign/spec.md`

## Summary

Replace the frontend's visual layer with one design system, keeping the four Warm Cookbook
colours and changing nothing the app does. The owner picked the visual direction **"Seed packet"**
in the Impeccable decision round on 2026-12-13. Each recipe is a tidy printed packet: a 4:3 picture
window above and a ruled information strip below, in ivory, forest, sage and charcoal. A friendly
grotesk sets titles and reading text, and a semi-condensed face in tracked capitals sets labels.
The direction contract is recorded in the Impeccable surface brief
(`.impeccable/surfaces/frontend-src-features-recipes-myrecipespage-tsx.md`), and the chosen phone
sketch of My Recipes is `.impeccable/mocks/decision/assigned.html`.

Technical approach: plain CSS on design tokens, as today (no CSS framework). The work runs in
this order:

1. Rewrite `styles/tokens.css` and `styles/global.css`.
2. Add a small set of shared presentational components (icons, food mark, state badge, info
   strip, empty/error/loading states) with one shared stylesheet each.
3. Rebuild the three layouts (signed-in, public, admin).
4. Restyle every screen, led by My Recipes.

Two OFL fonts are bundled through npm so the app works offline. Photos are framed by fixed aspect
ratios with a height cap, which fixes the full-screen photo. Behaviour, routes, API calls,
accessible names and copy stay as they are. The existing component and end-to-end suites are the
regression net. New end-to-end checks cover photo height, the first viewport of Add Recipe and
320 px reflow. Impeccable's capture, finish review and documenter close the work and produce
`DESIGN.md`.

## Technical Context

**Language/Version**: TypeScript 6.0 (strict), React 19.3, CSS (plain, custom properties)

**Primary Dependencies**: existing React, React Router 8.5, Vite 8.4. New: two font packages,
`@fontsource-variable/bricolage-grotesque` 5.3 and `@fontsource/barlow-semi-condensed` 5.3 (both
OFL-1.1, see research R2 and Complexity Tracking)

**Storage**: N/A (no data changes)

**Testing**: Vitest + Testing Library (component), Playwright + axe-core (end-to-end, WCAG 2.2
AA, 44 px targets, overflow), Impeccable `first-viewport` captures, `detect`, finish reviewer

**Target Platform**: modern evergreen browsers; phone first (390 × 844 reference, 320 px
minimum), desktop to 1440 px and wider

**Project Type**: web application (frontend only; `backend/` untouched)

**Performance Goals**: no layout shift when lists, photos or fonts load (reserved photo frames,
skeletons with final dimensions, font fallback metrics). Font payload ≤ 150 KB for Latin subsets.
Motion ≤ 200 ms.

**Constraints**: presentation-only (FR-022); the Warm Cookbook colours are binding; no dark mode
or other §8 exclusions; WCAG 2.2 AA; touch targets ≥ 44 × 44 px (already asserted by
`e2e/accessibility.spec.ts`); the `.form-summary` class and other selectors used by tests stay;
local-only, no CDN at runtime (NFR-DEV-01).

**Scale/Scope**: 25 routes and screens, about 55 components, 12 stylesheets (≈1,100 lines of CSS
today), 3 layouts.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Check | Status |
|---|---|---|
| I. Mandated stack and monorepo | React + TypeScript frontend in `frontend/`; no backend change; no new module | Pass |
| II. Simplicity and scope | Traces to §6.5, NFR-A11Y-01 and FR-NAV-01/02/03 (spec "Traces to"). No §8 item: dark mode explicitly excluded (FR-024). New dependencies: two font packages, justified in Complexity Tracking. No CSS framework, icon library or component library added. No speculative theming (no theme switch, no unused tokens) | Pass (justified) |
| III. Test-driven quality | New component tests for each new presentational component with behaviour or accessible text (FoodMark, StateBadge, InfoStrip, EmptyState). New end-to-end assertions that fail on today's UI: photo height ≤ 50% viewport (SC-001), Add Recipe first viewport (SC-002), 320 px reflow (SC-004). Existing suites must pass, and tests change only where they assert on presentation (FR-023). Results are reported verbatim | Pass |
| IV. Security and privacy | No change to auth, CSRF, cookies or data exposure. Fonts are bundled, so no third-party requests at runtime | Pass |
| V. Trustworthy AI processing | No change to analysis or flows; In review states keep their meaning and wording | Pass |
| Documentation hierarchy (ADR-0001) | New ADR-0016 (frontend design system and bundled fonts) is proposed for owner acceptance. CLAUDE.md and `DESIGN.md` are updated in the same change | Pass (ADR pending acceptance) |

**Post-design re-check**: Pass. Phase 1 added no tables, endpoints, flags or libraries beyond the
two fonts. The contracts are UI contracts only.

## Project Structure

### Documentation (this feature)

```text
specs/011-ui-redesign/
├── plan.md                       # This file
├── research.md                   # Phase 0: decisions R1–R12
├── data-model.md                 # Phase 1: design tokens and UI component model
├── quickstart.md                 # Phase 1: how to validate the redesign
├── contracts/
│   ├── design-system.md          # Tokens, type, components, states, motion (the UI contract)
│   └── screens.md                # Per-screen layout contract, phone and desktop
├── checklists/requirements.md    # Spec quality checklist
└── tasks.md                      # Phase 2 (/speckit-tasks; not created here)
```

Impeccable working files (not shipped):

```text
PRODUCT.md                                    # Product truth (root)
DESIGN.md                                     # Written at the end by the Impeccable documenter
.impeccable/surfaces/frontend-src-features-recipes-myrecipespage-tsx.md   # Brief + direction contract
.impeccable/mocks/decision/assigned.html      # Chosen sketch (My Recipes, phone)
.impeccable/review/                           # Captures for the finish review (git-ignored by Impeccable)
```

### Source Code (repository root)

```text
frontend/
├── package.json                      # + 2 font packages
├── index.html                        # theme-color meta
├── src/
│   ├── main.tsx                      # font CSS imports
│   ├── styles/
│   │   ├── tokens.css                # REWRITE: colour, type, space, radius, line, elevation, motion
│   │   ├── global.css                # REWRITE: base type, focus, selection, reduced motion
│   │   └── components.css            # NEW: buttons, chips, fields base, card, dialog, notice, states
│   ├── components/
│   │   ├── icons/Icon.tsx            # NEW: inline SVG icon set (replaces ☰ ⌕ ★ ☺ glyphs)
│   │   ├── FoodMark.tsx              # NEW: Veg/Non-veg square mark + words
│   │   ├── StateBadge.tsx            # NEW: Waiting/Reviewing/Needs attention/Private/Public
│   │   ├── InfoStrip.tsx             # NEW: ruled label/value strip (the packet strip)
│   │   ├── EmptyState.tsx            # NEW: shared empty / no-results / error presentation
│   │   ├── AppNav.tsx + .css         # RESTYLE: bottom tab bar (phone) / top bar (desktop)
│   │   ├── PublicLayout.tsx + .css   # RESTYLE
│   │   ├── SignedInLayout.tsx, OpenLayout.tsx, PageShell.tsx
│   │   ├── forms/                    # RESTYLE: TextField, TextAreaField, PasswordField, SubmitButton,
│   │   │                             #   FormErrorSummary (keeps .form-summary), forms.css
│   │   ├── photo/                    # RESTYLE: PhotoThumbnail, RecipePhotoImage, PhotoPicker, photo.css
│   │   └── recipe-editor/            # RESTYLE: editor rows, recipeEditor.css
│   └── features/                     # RESTYLE each screen; CSS per feature kept, on shared tokens
│       ├── recipes/                  # LEAD: MyRecipesPage, InReviewGroup, EntryCard, RecipeCard,
│       │                             #   RecipeDetailsPage, RecipeBody, PublicRecipeView, dialogs
│       ├── submissions/              # RecipeEntryForm, AddRecipePage, InReviewPage
│       ├── explore/ saved/ profile/  # cards share the packet card
│       ├── auth/ account/            # forms
│       ├── admin/                    # AdminLayout, dashboard, submissions list/details
│       ├── status/ common/           # status page, not found
└── e2e/
    ├── accessibility.spec.ts         # + 320 px viewport
    └── visual-layout.spec.ts         # NEW: photo height, Add Recipe first viewport

docs/adr/0016-frontend-design-system.md   # NEW (Proposed → owner accepts)
CLAUDE.md                                 # Current state: design system line
```

**Structure Decision**: Web application, frontend only. Styling stays plain CSS with one token
file, one shared component stylesheet, and the existing per-feature stylesheets reduced to layout
specifics. `ClassificationBadge` becomes a thin wrapper over `FoodMark` so its call sites keep
working.

## Delivery order

Each step leaves the app working and tests passing.

1. **Foundation**: fonts, tokens, global and shared component CSS, icons, FoodMark, StateBadge,
   InfoStrip, EmptyState, with their component tests.
2. **Shell**: AppNav (phone tab bar with raised Add Recipe, desktop top bar), SignedInLayout,
   PublicLayout, AdminLayout, skip link, page frame.
3. **Lead screen, My Recipes**: header, search, sort, chips, In review packets, packet grid,
   skeleton, empty and no-results states, desktop grid. Capture and check it against the chosen
   sketch before continuing (US1, US3).
4. **Recipe details** (owner and public): framed photo with height cap, the full info strip,
   ingredients and steps, visibility, share, photo section and dialogs (US1).
5. **Forms**: Add Recipe / in-review entry form, edit page and recipe editor, login,
   registration, account pages (US2).
6. **Explore, Saved, profiles** on the shared packet card and states (US4).
7. **States sweep**: every state listed in FR-017 on the shared presentations (US5).
8. **Admin**, status page, not found (US6).
9. **Verification and close**: full test suites, new end-to-end checks, Impeccable
   `first-viewport` captures at phone and desktop sizes, `detect`, finish reviewer and fix round,
   documenter writes `DESIGN.md`, ADR-0016, CLAUDE.md, and owner sign-off (SC-008).

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| `@fontsource-variable/bricolage-grotesque` (OFL-1.1) | The chosen direction depends on a friendly grotesk with optical sizes for titles and reading text. The owner ruled out "plain / template-like" | System fonts: render differently on Windows, Android and Apple devices, and read as the generic template the owner rejected. Google Fonts CDN: a runtime third-party request, against local-first (NFR-DEV-01) and privacy-by-default. Copying font files by hand: untracked versions and licence files, with no gain over a pinned package |
| `@fontsource/barlow-semi-condensed` (OFL-1.1), weights 500–700, Latin | Tracked-capital labels, the info strip and navigation labels need a narrow face to fit three cells on a 160 px card | Bricolage alone: too wide in capitals for the strip and the five-item tab bar at 320 px |

No other additions. Icons are about 12 inline SVGs in one component, with no icon library.
