# Research: Frontend UI/UX Redesign

Phase 0 decisions for [plan.md](plan.md). Each item lists the decision, the rationale and the
alternatives considered. No open questions remain.

## R1. Visual direction

- **Decision**: "Seed packet". Each recipe is a printed packet: a 4:3 picture window above and a
  ruled information strip below. Labels are tracked capitals in forest ink on ivory and sage
  stock. Unfinished entries are dashed "unsealed" packets.
- **How chosen**: Impeccable `new-work` direction round (Operate mode) on 2026-12-13.
  - Seven grounded candidates came from the home-cook's world: recipe card box, ruled family
    notebook, masala dabba, enamelware, woven tea towel, seed packets and plant stakes, and
    paperback cookery series.
  - The roll assigned candidate 6 (seed packet; reference `seed:245c8da160ce4c7a`).
  - The owner chose it over "Recipe card box" (Impeccable's pick) and "The usual" (an Apple-style
    list).
  - Six catalog challengers were all declined (dark console, character catalog, reference
    edition, transit map, timetable rack, darkroom record). Each failed the binding palette or the
    audience. Each donated one discipline that is now part of the direction:
    - destructive actions stand alone;
    - lists reflow in whole cards;
    - one hairline weight;
    - one state vocabulary;
    - four type sizes;
    - states readable without colour.
- **Owner inputs**:
  - "too plain / template-like" would feel wrong;
  - My Recipes sets the tone;
  - Apple's Notes and Reminders set the finish bar.
- **Record**: the direction contract is in the Impeccable surface brief. `DESIGN.md` is written
  from the finished build (R12).

## R2. Fonts

- **Decision**: Bricolage Grotesque (variable, `opsz` + `wght`) for titles and reading text, and
  Barlow Semi Condensed 500/600/700 for labels, chips, the info strip and navigation. Both are
  bundled from npm (`@fontsource-variable/bricolage-grotesque` 5.3.2 and
  `@fontsource/barlow-semi-condensed` 5.3.1, OFL-1.1).
  - Only the Latin subsets are imported, in `main.tsx`.
  - `font-display: swap`, with fallback stacks tuned by `size-adjust` so the swap causes no
    visible jump.
  - The OFL lets the fonts be redistributed with the app; OD-02 (the app's own licence) is not
    affected.
- **Rationale**: both faces are part of the chosen direction, and bundling keeps the app
  local-only with no third-party requests (NFR-DEV-01, Constitution IV).
- **Alternatives**:
  - System font stack: rejected as generic and inconsistent across platforms.
  - Google Fonts CDN: a runtime third-party call.
  - Hand-copied woff2 files: unversioned.
  - Faces on Impeccable's "overused" list (Inter, DM Sans, Plus Jakarta and others): avoided by
    rule.

## R3. Styling approach

- **Decision**: keep plain CSS with custom properties.
  - `tokens.css` holds every design value.
  - A new `components.css` holds the shared components.
  - The per-feature stylesheets keep only layout specific to their screen and use tokens only (no
    raw colours, sizes or radii).
- **Rationale**: no new tool to learn or configure, no build changes, and a direct path from
  DESIGN.md tokens to code (Constitution II).
- **Alternatives**: Tailwind (a new framework and build step), CSS Modules (rename churn across
  about 55 components for little gain), and a component library (fights the chosen direction, and
  a heavy dependency).

## R4. Colour tokens and contrast

- **Decision**: the four §6.5 colours stay as the base in their roles. Derived tokens are added
  only where a state or contrast needs them:

  | Token | Value | Use | Contrast |
  |---|---|---|---|
  | `--color-ivory` | `#F8F6EF` | page ground | — |
  | `--color-forest` | `#244C3B` | primary actions, ink, selection, focus | 8.94:1 on ivory, 9.67:1 on white |
  | `--color-sage` | `#DDE7D9` | secondary surfaces, packet stock, selected chips (light) | charcoal on it 9.16:1 |
  | `--color-charcoal` | `#343A35` | text | 10.77:1 on ivory |
  | `--color-paper` | `#FFFFFF` | cards, fields, dialogs | — |
  | `--color-muted` | `#5B625C` | secondary text | 5.80:1 on ivory, 4.93:1 on sage |
  | `--color-line` | charcoal at 18% | hairlines (decorative) | not relied on for meaning |
  | `--color-control-line` | `#7D857F` | field and control borders | 3.51:1 on ivory, 3.80:1 on white (WCAG 1.4.11) |
  | `--color-forest-strong` | darker forest, about `#1B3A2D` | primary hover/pressed | — |
  | `--color-nonveg` | `#7A3B1D` | Non-veg mark | 7.86:1 on ivory |
  | `--color-danger` | `#8A2A1F` (existing "degraded") | errors, Needs attention, destructive | 7.99:1 on ivory |
  | `--color-danger-tint` / `--color-forest-tint` | light tints | notice backgrounds | text on them ≥ 7:1 |

- **Rationale**: the owner kept the four colours (spec Assumptions); every pair used for text
  meets AA, and controls meet 3:1. There is no dark-mode token set (§8).
- **Alternatives**: a new accent colour (rejected; it would need a §6.5 amendment). Pure-grey
  neutrals (they clash with the warm ground, so neutrals are tinted from charcoal).

## R5. Type scale

- **Decision**: four sizes, with rank carried by weight and capitals (the raise from the timetable
  challenger).

  | Role | Face | Size / line height | Weight |
  |---|---|---|---|
  | Label (caps, tracked 0.08–0.14em) | Barlow Semi Condensed | 13 px / 1.3 | 600–700 |
  | Body, fields, card titles, strip values | Bricolage (body; strip values in Barlow) | 16 px / 1.5 (titles 1.25) | 400 / 700 |
  | Section and dialog titles | Bricolage | 20 px / 1.3 | 700 |
  | Page title | Bricolage | 34 px / 1.1 (28 px below 360 px width) | 700 |

  Body text is never below 16 px (spec FR-003). Reading measure is 65 ch at most.
- **Alternatives**: a modular scale with 7 or more steps (the source of today's inconsistency).

## R6. Photo framing (the full-screen photo bug)

- **Cause**: `.recipe-photo` is `width: 100%; height: auto`. A 1600 px portrait display image
  fills more than the whole phone screen.
- **Decision**: every photo sits in a frame with `aspect-ratio`, `object-fit: cover` and a
  placeholder background.

  | Context | Frame |
  |---|---|
  | Card (all lists) | 4:3, full card width |
  | In review packet | 4:3 thumbnail when a photo exists |
  | Recipe details, phone | 4:3, full width; `max-height: 50svh` |
  | Recipe details, desktop (≥ 64 rem) | 4:3 in the left column, at most 28 rem wide |
  | Photo picker preview | 4:3, at most 16 rem wide |
  | Photo section (details) | the details frame |

  - A missing photo or a failed load shows the existing placeholder icon in the same frame
    (FR-007).
  - Frames reserve their space before the image loads (no layout shift).
- **Alternatives**: `contain` with letterboxing (wastes space and looks unfinished); natural
  aspect with only `max-height` (cards would differ in height, against FR-011).

## R7. What the packet strip shows

- **Finding**: the list APIs return `totalMinutes`, `updatedAt` / `publishedAt` and visibility,
  but not preparation time, cooking time or servings. Adding them would be an API change, which
  is out of scope (FR-022).
- **Decision**: the strip shows existing data only.
  - **My Recipes card**: `TOTAL` (or "Not given") and `UPDATED` (relative time with its absolute
    title, as now). The Public/Private switch sits in the card footer.
  - **Explore / Saved / profile card**: `TOTAL` and `BY` (creator link) or `PUBLISHED`, as each
    list shows today.
  - **Recipe details**: `PREP`, `COOK`, `TOTAL` (FR-REC-04: only when both are known) and
    `SERVES`. Items without a value are left out, so there are no empty labels (spec edge case).
  - On cards the strip keeps its cells, so every card has the same shape. A missing total reads
    "Not given", which replaces today's "Total time not specified" (to be confirmed by the owner,
    see R10).
- **Alternatives**: adding fields to the list API (rejected, presentation-only scope).

## R8. Navigation and layout frame

- **Decision**:
  - **Phone (< 48 rem)**: a fixed bottom tab bar. My Recipes, Explore, a raised round forest
    **Add Recipe** button in the centre (its visible label "Add Recipe" sits under the circle;
    still not a destination, FR-NAV-01), Saved, Profile.
    - The bar is 64 px plus `env(safe-area-inset-bottom)`, on an ivory ground with a hairline top
      rule.
    - The current item shows filled ink, an underline and `aria-current`, never colour alone.
    - Pages reserve bottom padding, and `scroll-padding-bottom` keeps focus clear of the bar.
  - **Desktop (≥ 48 rem)**: a sticky top bar with the "CookNote" wordmark at the left, the four
    destinations in the centre and an **Add Recipe** primary button at the right. Content sits in
    a 72 rem frame.
  - **Signed-out (`PublicLayout`)**: the same top bar on every width, with the wordmark, Explore,
    Log in and a Create account button. There is no bottom bar.
  - **Admin (`AdminLayout`)**: the same top bar grammar with the admin destinations (Dashboard,
    Submissions, Password, Log out) and a "Admin" label chip.
  - Icons are inline SVG from one `Icon` component (1.8 px stroke) and replace the ☰ ⌕ ★ ☺
    glyphs.
- **Alternatives**: a side rail on desktop (heavier than this app needs, with only four
  destinations); a hamburger menu (hides destinations, against FR-NAV-02).

## R9. Forms

- **Decision**:
  - Fields are 44 px tall with 16 px text (this also prevents iOS zoom on focus), 12 px
    horizontal padding, 10 px radius, a `--color-control-line` border, and a white fill on ivory.
  - Labels sit above the field (14 px is not allowed by R5, so labels use body 16 px semibold).
    Hints are muted 16 px under the label. Errors sit under the field in danger colour with an
    icon and words.
  - Text areas start at 5 rows (Ingredients) or 8 rows (Method) and grow with
    `field-sizing: content` where supported, capped at 60 svh. They fall back to `resize:
    vertical`.
  - The primary button is full width on phones and auto width on desktop. Forms are at most
    40 rem wide.
  - Behaviour is untouched: FormErrorSummary (keeps `.form-summary` and focus), password
    show/hide (`.field__toggle` kept, it is asserted), and SubmitButton busy state.
- **Rationale**: fixes "fields are so big" while keeping 44 px targets.
- **Alternatives**: floating labels (poor with long hints and autofill), 40 px fields (would fail
  the 44 px target test).

## R10. States, notices, dialogs and copy

- **Decision**: one shared presentation per kind (FR-017).
  - **Loading lists**: skeleton packets with final dimensions plus the existing visually present
    status text ("Loading recipes…", `role="status"`), so tests and screen readers keep it.
  - **Empty / no results / error**: an `EmptyState` with an icon, a title, one line and one
    action, using the existing message strings.
  - **Notices** (success, error, network): an inline banner with a tint background, an icon and
    words; the existing `aria-live` regions are kept.
  - **Dialogs**: the existing in-app dialogs, restyled as a centred sheet (desktop) or a bottom
    sheet (phone). The destructive button stands apart, outlined until focused, then filled
    danger (the console raise). Focus handling is unchanged.
  - **State vocabulary**: the existing words: *In review*, *Needs attention*, *Private*,
    *Public*, plus Veg / Non-veg. Each is drawn without relying on colour: dashed outline for In
    review, solid danger outline and "!" icon for Needs attention, a lock icon for Private, a globe
    icon for Public, and the square food mark with a dot (Veg) or a triangle (Non-veg).
  - **Copy**: unchanged (FR-022). The only proposed change is "Total time not specified" → "Not
    given" inside the card strip, for fit. It needs owner approval in the plan review; otherwise
    the strip keeps the full phrase on its own line.

## R11. Motion

- **Decision**: 120–200 ms ease-out transitions only on state changes: hover and press tint,
  dialog and sheet entrance, chip selection, and skeleton shimmer (≤ 1.2 s loop). No entrance
  choreography and no bounce.
  - The existing global `prefers-reduced-motion` rule stays and also stops the shimmer.
- **Alternatives**: none worth considering; §6.5 asks for minimal animation.

## R12. Verification

- **Automated**:
  - Existing Vitest and Playwright suites (FR-023).
  - `e2e/accessibility.spec.ts` gains a 320 × 640 viewport (SC-004) and keeps axe WCAG 2.2 AA,
    the 44 px and overflow checks (SC-003, SC-007).
  - A new `e2e/visual-layout.spec.ts`:
    - the photo on recipe details is ≤ 50% of the viewport height at 375 × 667, with the recipe
      name in view (SC-001); a tall fixture photo is added under `e2e/fixtures`;
    - Add Recipe shows the Title field and the Ingredients label in the first viewport (SC-002).
  - Both new checks fail on today's UI.
  - New component tests: FoodMark, StateBadge, InfoStrip and EmptyState (accessible text and
    omission rules).
- **Design**:
  - Impeccable `first-viewport` captures for My Recipes, recipe details, Add Recipe, Explore and
    admin at phone and desktop sizes, then `detect`, then the `impeccable-finish-reviewer` agent
    against the direction contract and the chosen sketch, with one fix round.
  - The `impeccable-documenter` writes `DESIGN.md` and `.impeccable/design.json` from the shipped
    build (FR-004, SC-006).
  - The owner signs off at the end (SC-008).
