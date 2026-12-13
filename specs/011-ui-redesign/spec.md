# Feature Specification: Frontend UI/UX Redesign

**Feature Branch**: `011-ui-redesign`

**Created**: 2026-12-13

**Status**: Draft

**Input**: User description: "Frontend UI/UX redesign (all screens, including admin). The current
frontend looks outdated and unprofessional: recipe photos render oversized and can cover the
entire screen, form fields are far too large, and spacing, typography and components feel dated
and inconsistent. Redesign the whole frontend so it looks modern, smooth and professional, phone
first, while keeping every existing behaviour, route, API contract and requirement intact
(presentation-only change; no backend changes). Keep the binding Warm Cookbook palette from
requirements §6.5 (ivory #F8F6EF, forest #244C3B, sage #DDE7D9, charcoal #343A35) and modernise
everything else: a single coherent design system (type scale, spacing, radii, elevation,
components), properly constrained photos with consistent aspect ratios, compact well-proportioned
forms, consistent recipe cards, refined navigation (FR-NAV-01/02: four destinations plus a
prominent Add Recipe action on mobile; clear desktop layout), polished loading/empty/error states,
subtle minimal motion that respects reduced-motion, and WCAG 2.2 AA (NFR-A11Y-01). Primary users
are home cooks keeping their own recipes, mostly on a phone. Must not introduce anything on the MVP
exclusions list (no dark mode, etc.). Use the Impeccable design skill (PRODUCT.md) for design
direction and verification."

**Traces to**: requirements §1 (product philosophy), §6.5 (Warm Cookbook design, all bullets),
NFR-A11Y-01, NFR-REL-02; FR-NAV-01, FR-NAV-02, FR-NAV-03; FR-REC-01 to FR-REC-05; FR-PHO-01,
FR-PHO-04, FR-PHO-05; FR-PUB-02, FR-PUB-05; FR-EXP-01 to FR-EXP-08; FR-PRF-01, FR-PRF-03;
FR-AUTH-02, FR-AUTH-10, FR-AUTH-16; FR-ADM-01 to FR-ADM-04; §7 critical journeys 1–9 (must keep
passing); §8 exclusions (must not be introduced); Constitution II and III.

## Scope

**In scope**: the look, layout and interaction polish of every screen of the web app, signed-in,
signed-out and admin: Login, Registration, My Recipes (including the In review group), Add
Recipe and the in-review entry form, Recipe details (owner and public views), Recipe edit,
Explore, Saved, Profile and public cook profiles, Account settings (username, password, delete
account), Admin dashboard, admin submission list and details, admin password, the status page,
not-found and error screens, and every dialog, notice, loading, empty and error state on them.
Also the shared parts they are built from: navigation, page frame, buttons, form fields, recipe
cards, photo display and picker, dialogs, notices, the Public/Private switch and the Veg/Non-veg
indicator.

**Out of scope**: any backend, API, database or data change; any new feature, screen, route or
user capability; any change to what a screen does, who can see it, or the order of steps in a
flow; anything on the requirements §8 exclusions list (notably dark mode, ratings/likes,
cooking mode, step navigation, ingredient checklists, timers, profile pictures, notifications).
The four Warm Cookbook colours do not change.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Browse and read my recipes comfortably on a phone (Priority: P1)

A home cook opens CookNote on their phone, sees My Recipes as a tidy, consistent collection,
and opens a recipe to cook from. Photos sit in a predictable frame, never filling or overflowing
the screen; the recipe's name, Veg/Non-veg, times and servings are visible at a glance, and the
ingredients and numbered steps are easy to read at arm's length.

**Why this priority**: Reading and finding recipes is what users do most, and the oversized
photo on recipe details is the most visible defect today.

**Independent Test**: With a mix of recipes with and without photos (including very tall,
very wide and very small photos), open My Recipes and recipe details at a 375 px wide viewport
and at a desktop width, and check card consistency, photo framing and readability.

**Acceptance Scenarios**:

1. **Given** a recipe with a tall portrait photo, **When** its details open on a 375 × 667
   viewport, **Then** the photo occupies at most about half of the viewport height and the
   recipe name is visible without scrolling.
2. **Given** a recipe without a photo, **When** it appears in a list, **Then** its card has
   the same size and structure as cards with photos, with a neutral placeholder.
3. **Given** a list of recipes with names of very different lengths, **When** the list is
   shown, **Then** cards stay aligned and long names wrap or truncate cleanly without breaking
   the layout.
4. **Given** a recipe's details, **When** the user reads it, **Then** ingredients and steps are
   set in body text no smaller than 16 px with comfortable line spacing, and steps are clearly
   numbered.

---

### User Story 2 - Add and edit recipes with compact, clear forms (Priority: P1)

A home cook writes a new recipe (title, ingredients, method, optional photo) or edits a saved
one. Fields are well proportioned for their content: single-line fields look single-line, long
text areas grow sensibly, labels and hints are close to their fields, and the primary action is
always easy to find. Validation errors appear next to the field they concern.

**Why this priority**: Adding a recipe is the product's core action, and oversized fields are a
named complaint.

**Independent Test**: Open Add Recipe, an in-review entry, recipe edit, login, registration and
account forms on a phone and on desktop; submit them empty and with valid input; check field
proportions, error placement and the primary action.

**Acceptance Scenarios**:

1. **Given** the Add Recipe form on a phone, **When** it opens, **Then** the Title field, the
   start of the Ingredients field and their labels are visible without scrolling, and single-line
   fields are one line tall.
2. **Given** a form submitted with a missing required field, **When** the error shows, **Then**
   it appears next to that field, is announced to screen readers, and focus moves to the first
   field in error.
3. **Given** a photo chosen in the picker, **When** its preview shows, **Then** the preview is a
   bounded thumbnail, not a full-size image.
4. **Given** a form being submitted, **When** the request is in progress, **Then** the primary
   button shows a busy state and cannot be pressed twice (NFR-REL-02).

---

### User Story 3 - Move around the app easily on any screen size (Priority: P1)

On a phone the user reaches My Recipes, Explore, Saved and Profile from a persistent navigation
bar, with a prominent Add Recipe action that is not a fifth destination. On desktop the same
destinations and a visible Add Recipe action are shown in a layout that uses the extra width
well. Signed-out visitors see a simpler navigation suited to Explore and sign-in.

**Why this priority**: Navigation frames every screen; FR-NAV-01/02 set the rules.

**Independent Test**: Visit each destination by navigation only, by touch at 375 px and by
keyboard at desktop width, signed in, signed out and as an administrator.

**Acceptance Scenarios**:

1. **Given** a signed-in user on a phone, **When** any main screen is shown, **Then** the four
   destinations and the Add Recipe action are reachable with one tap, and the current destination
   is indicated by more than colour alone.
2. **Given** a keyboard user, **When** they tab from the top of any page, **Then** the skip link
   appears first and focus is always clearly visible.
3. **Given** a desktop width of 1280 px, **When** a list screen is shown, **Then** content is
   laid out in multiple columns within a comfortable maximum width, not stretched edge to edge.

---

### User Story 4 - Discover and save other cooks' recipes (Priority: P2)

A visitor or signed-in user browses Explore, searches and filters, opens a public recipe, visits
the cook's profile and saves a recipe. These screens share the same cards, photo framing and
states as My Recipes.

**Why this priority**: Secondary to the user's own cookbook, but public pages are what visitors
see first.

**Independent Test**: Browse Explore and a public profile signed out, then save and unsave a
recipe signed in, at phone and desktop widths.

**Acceptance Scenarios**:

1. **Given** Explore with a search that matches nothing, **When** results load, **Then** a
   friendly no-results state is shown with a way to clear the search.
2. **Given** more results than one page, **When** the user scrolls on a phone, **Then** loading
   more is smooth, and a visible "load more" fallback remains for keyboard and assistive
   technology users (FR-EXP-07).

---

### User Story 5 - Clear feedback in every state (Priority: P2)

Whenever something is loading, empty, failing, being analysed by AI, waiting out a retry
cooldown or rejected (photo too large, wrong password, session expired, no access, offline),
the user sees a consistent, friendly in-app message that explains what happened and what to do,
never a browser alert and never a blank screen.

**Why this priority**: §6.5 lists these states explicitly; consistency is a large part of
looking professional.

**Independent Test**: Trigger each listed state (using the fake analyzer's failure simulation,
a stopped backend, an oversized photo and an empty account) and compare the presentation.

**Acceptance Scenarios**:

1. **Given** a list is loading, **When** it renders, **Then** a placeholder with the shape of
   the final content is shown, without layout jumping when data arrives.
2. **Given** an entry whose AI analysis failed, **When** My Recipes shows it, **Then** its card
   clearly says it needs attention, with text and not only colour, and offers its actions.
3. **Given** a destructive action (delete recipe, delete account, make private), **When** the
   user starts it, **Then** an in-app dialog with the existing confirmation wording appears and
   focus is managed correctly.

---

### User Story 6 - Administrators monitor analysis on the same design system (Priority: P3)

An administrator uses the dashboard and submission screens, which share the new design system
but are laid out for scanning: compact tables or lists, readable statuses, clear retry actions.

**Why this priority**: Few users, but the owner wants every screen redesigned.

**Independent Test**: Sign in as the bootstrap administrator and use the dashboard, list,
details and retry at desktop and phone widths.

**Acceptance Scenarios**:

1. **Given** the admin submission list, **When** it is shown on desktop, **Then** status, owner
   and timestamps are scannable in aligned columns, and statuses are distinguishable without
   colour.

---

### Edge Cases

- Photos with extreme aspect ratios (for example 1:4 or 4:1), very small photos and failed image
  loads keep their frame and show a placeholder on failure.
- Very long recipe names, usernames, ingredient lines and unbroken words wrap without
  overflowing horizontally at 320 px width.
- Recipes with many ingredients and steps (for example 40 of each) stay readable; recipes missing
  optional details (times, servings) show no empty labels.
- Text zoom to 200% and browser zoom to 400% (320 CSS px reflow) keep all content and actions
  usable without horizontal scrolling.
- Users who ask for reduced motion see no non-essential animation.
- A slow network shows loading states within a short time instead of a frozen screen; a lost
  connection shows the existing network-interruption message.
- The mobile navigation bar never covers the last item on a page, form buttons or dialogs, and
  respects the phone's safe areas.

## Requirements *(mandatory)*

### Functional Requirements

**Design system**

- **FR-001**: The app MUST use one shared design system for every screen: a defined type scale,
  spacing scale, corner radii, borders and elevation levels, and one set of shared components
  (buttons, fields, cards, dialogs, notices, navigation, photo frame, switches, badges). Screens
  MUST NOT define their own one-off variants of these.
- **FR-002**: The four Warm Cookbook colours MUST remain the base palette in their stated roles
  (§6.5). Tints, shades and functional colours (errors, success, focus) MAY be derived from them
  or added only where needed for state and contrast.
- **FR-003**: Typography MUST be a clean, friendly sans-serif, with body text at least 16 px, a
  clear hierarchy of headings, and line lengths kept readable (about 45–80 characters for
  reading text).
- **FR-004**: The design direction MUST be recorded in a design document in the repository
  (tokens, components, usage rules) so later features follow it.

**Photos**

- **FR-005**: Every photo MUST be shown in a frame with a fixed aspect ratio for its context
  (cards, recipe details, picker preview), cropped to fill without distortion.
- **FR-006**: On recipe details, the photo MUST NOT exceed about half the viewport height on
  phones, nor a sensible maximum size on desktop.
- **FR-007**: A recipe without a photo, or whose photo fails to load, MUST show a placeholder
  in the same frame, so every card keeps the same shape.

**Forms**

- **FR-008**: Form fields MUST be sized to their content: single-line inputs are one line,
  multi-line fields start at a moderate height and may grow, and all interactive controls keep a
  touch target of at least 44 × 44 CSS px.
- **FR-009**: Each field MUST have a visible label, optional hint and inline error placed with
  the field; errors MUST be announced to assistive technology, and the existing error texts and
  validation rules MUST stay the same.
- **FR-010**: Forms MUST keep the existing behaviour: password show/hide (FR-AUTH-10), the
  no-password-recovery notice (FR-AUTH-02), duplicate-submit prevention (NFR-REL-02) and the
  existing confirmation wording (FR-REC-05, FR-PUB-05, FR-AUTH-16).

**Lists and cards**

- **FR-011**: Recipe cards MUST have one consistent structure everywhere they appear (My
  Recipes, In review, Explore, Saved, profiles): photo frame, name, Veg/Non-veg indicator, and the
  context-specific details and actions each list already shows.
- **FR-012**: Lists MUST use a responsive grid: one column on narrow phones, more columns as
  width allows, within a maximum content width.
- **FR-013**: The Veg/Non-veg classification and recipe states (In review, Needs attention,
  Private, Public) MUST be shown with text or icon plus colour, never colour alone.

**Navigation and layout**

- **FR-014**: On phones, signed-in navigation MUST offer exactly four destinations (My Recipes,
  Explore, Saved, Profile) plus a prominent Add Recipe action that is not a fifth destination
  (FR-NAV-01), fixed in a thumb-reachable position, with the current destination indicated.
- **FR-015**: On desktop, navigation MUST show the same destinations and a visible Add Recipe
  action (FR-NAV-02); signed-out and admin layouts MUST follow the same system with their own
  destinations.
- **FR-016**: Every route, page title, skip link and focus behaviour on navigation MUST keep
  working as today.

**States, feedback and motion**

- **FR-017**: Loading, empty, no-results, error, AI processing, AI failure, retry cooldown,
  photo upload error, authentication error, unauthorized, not-found and network-interruption
  states MUST each use one shared presentation per kind, with friendly text and a next step.
- **FR-018**: All confirmations and messages MUST use in-app dialogs and notices; browser alert
  dialogs MUST NOT be used.
- **FR-019**: Motion MUST be minimal and purposeful (short transitions on state changes and
  dialogs only), and MUST be turned off when the user asks for reduced motion.

**Accessibility and quality**

- **FR-020**: Every screen MUST meet WCAG 2.2 AA (NFR-A11Y-01), with no automated accessibility
  violations on any page covered by the end-to-end suite.
- **FR-021**: Every screen MUST reflow without horizontal scrolling from 320 px to wide desktop
  widths.

**Preservation**

- **FR-022**: The change MUST be presentation-only: no change to routes, API calls, data, roles,
  permissions or the steps of any flow; existing user-facing text MUST stay unless the owner
  approves a change.
- **FR-023**: All nine critical journeys (requirements §7) and all existing automated tests MUST
  keep passing; tests MAY be updated only where they assert on presentation rather than
  behaviour.
- **FR-024**: Nothing on the requirements §8 exclusions list MAY be introduced, including dark
  mode or a theme switch.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: On a 375 × 667 phone viewport, no photo on any screen takes more than 50% of the
  viewport height, and the recipe name on recipe details is visible on first load.
- **SC-002**: On a 375 px viewport, the Add Recipe form shows its first field and label and the
  start of the second field without scrolling.
- **SC-003**: 100% of pages in the end-to-end suite report zero automated accessibility
  violations at the WCAG 2.2 AA level, at phone and desktop widths.
- **SC-004**: No page shows horizontal scrolling at 320 px width, with the longest realistic
  content (long names, many ingredients).
- **SC-005**: All nine critical journeys and the full existing test suites pass after the
  redesign.
- **SC-006**: A design review of every screen (using the Impeccable critique) finds no screen
  using styles outside the shared design system, and finds no critical issues.
- **SC-007**: Every interactive control measures at least 44 × 44 CSS px on touch layouts.
- **SC-008**: The owner, reviewing the screens at phone and desktop widths, judges the app
  modern, consistent and professional (sign-off at the end of implementation).

## Assumptions

- "Keep the palette" means the four §6.5 colours stay as the base in their stated roles; derived
  tints and shades and functional state colours are allowed without amending the requirements
  (owner confirmed keeping the four colours on 2026-12-13).
- Layout, spacing, component structure and visual hierarchy may change freely; screen
  contents, copy, actions and flows stay as they are. Any copy change the design needs is
  proposed to the owner first.
- A font change is allowed if it stays a clean, friendly sans-serif and works offline in local
  development; whether to bundle a font is decided in the plan.
- The redesign is phone first, with desktop layouts given full attention (owner, 2026-12-13).
- No backend change is required; photo sizes already served (display ≤1600 px, thumbnail
  ≤400 px) are sufficient.
- The existing end-to-end and component suites are the safety net for "behaviour unchanged".
- PRODUCT.md (root) records the product context the design work uses.
