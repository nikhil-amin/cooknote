# Quickstart: Validating the Redesign

How to prove the feature works. Commands are from CLAUDE.md. The contracts are in
[contracts/](contracts/).

## Prerequisites

- Docker Desktop running; Node 26; dependencies installed (`npm ci` in `frontend/`).
- Playwright Chromium installed once (`npx playwright install chromium`).
- End-to-end AI screens need the backend with `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`;
  admin tests need `COOKNOTE_E2E_ADMIN_USERNAME` / `PASSWORD` (see CLAUDE.md).

## 1. Static checks and component tests (frontend/)

```powershell
npm run lint
npm run format:check
npm run build
npm test
```

Expected: all pass. New tests for FoodMark, StateBadge, InfoStrip and EmptyState are included.

## 2. Run the app

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1   # from the repo root
```

Open http://localhost:5173.

## 3. End-to-end and accessibility (frontend/, app running)

```powershell
npm run test:e2e
```

Expected:

- All nine critical journeys pass (SC-005).
- `accessibility.spec.ts` reports no axe violations and no horizontal overflow, and every control
  is at least 44 × 44 px, at 320, 390 and 1280 px widths (SC-003, SC-004, SC-007).
- `visual-layout.spec.ts`: on recipe details at 375 × 667, a tall photo is ≤ 50% of the viewport
  height and the recipe name is in view (SC-001). On Add Recipe at 375 × 667, the Title field and
  the Ingredients label are in the first viewport (SC-002).

## 4. Manual walkthrough (phone 390 × 844 in browser dev tools, then desktop 1280 × 800)

1. My Recipes with 0 recipes (empty state), then with recipes with and without photos, one
   entry in review and one failed (`#fake:rule-violation` in the method). Check:
   - the packet cards match the chosen sketch (`.impeccable/mocks/decision/assigned.html`);
   - all cards have the same shape;
   - the In review packets are dashed, and Needs attention is solid with words.
2. Recipe details with a tall portrait photo: the photo is framed and the title is visible on
   load. On desktop the layout has two columns.
3. Add Recipe: the fields are compact, and submitting empty shows the summary and the inline
   errors.
4. The tab bar reaches every destination; Add Recipe is the raised centre button. On desktop the
   top bar carries the same destinations.
5. Explore signed out: search with no match shows the no-results state with Clear search.
6. Admin: the dashboard tiles and the submissions table are scannable, and statuses have words.
7. Turn on the OS "reduce motion" setting: no shimmer and no transitions.
8. Zoom the browser to 400% at 1280 px (320 CSS px): no horizontal scrolling.

## 5. Design review (Impeccable, repo root)

```bash
.claude/skills/impeccable/scripts/impeccable first-viewport http://localhost:5173/ --capture .impeccable/review
.claude/skills/impeccable/scripts/impeccable detect --json
```

Then run the `impeccable-finish-reviewer` against the direction contract and the chosen sketch
(SC-006). The `impeccable-documenter` writes `DESIGN.md`. The owner signs off on the captures
(SC-008).

## 6. Backend untouched

```powershell
git diff --stat master -- backend/
```

Expected: no output (presentation-only, FR-022).
