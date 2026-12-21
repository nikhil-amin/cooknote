---
name: CookNote
description: A recipe notebook kept like seed packets turned index cards on a kitchen counter.
colors:
  background: "#f8f6ef"
  surface: "#dde7d9"
  surface-raised: "#ffffff"
  text: "#343a35"
  text-muted: "#5b625c"
  brand: "#244c3b"
  brand-strong: "#1b3a2d"
  brand-tint: "#e9f0e6"
  on-brand: "#f8f6ef"
  on-fill: "#ffffff"
  focus: "#244c3b"
  border: "rgb(52 58 53 / 18%)"
  border-control: "#7d857f"
  error: "#8a2a1f"
  error-strong: "#6e2118"
  error-tint: "#f7e9e6"
  veg: "#244c3b"
  non-veg: "#7a3b1d"
  overlay: "rgb(52 58 53 / 40%)"
  pending-fill: "rgb(221 231 217 / 45%)"
  bar: "rgb(248 246 239 / 94%)"
  accent: "#b5402a"
  accent-strong: "#8e2f1c"
  simmer-fill: "#fff4d6"
  simmer-line: "#d9a21b"
  highlight: "#f9e27a"
  rule-line: "#d3e0ea"
  tape: "rgb(243 211 107 / 70%)"
  salt: "#ffffff"
  cover-1: "#f6d6cb"
  cover-ink-1: "#8e2f1c"
  cover-2: "#f6e3a8"
  cover-ink-2: "#6b4a07"
  cover-3: "#eadcc6"
  cover-ink-3: "#5a3b1c"
  cover-4: "#f1ead2"
  cover-ink-4: "#5d4b12"
  cover-5: "#ecd2c0"
  cover-ink-5: "#7a2e14"
  cover-6: "#dbe6cf"
  cover-ink-6: "#2f5a2a"
typography:
  display:
    fontFamily: "'Kalam', 'Kalam Fallback', 'Segoe Print', cursive"
    fontSize: "2.125rem"
    fontWeight: 700
    lineHeight: 1.25
    letterSpacing: "0"
  title:
    fontFamily: "'Bricolage Grotesque Variable', 'Bricolage Fallback', system-ui, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 700
    lineHeight: 1.3
  body:
    fontFamily: "'Bricolage Grotesque Variable', 'Bricolage Fallback', system-ui, sans-serif"
    fontSize: "1rem"
    fontWeight: 400
    lineHeight: 1.5
  card-title:
    fontFamily: "'Kalam', 'Kalam Fallback', 'Segoe Print', cursive"
    fontSize: "1.25rem"
    fontWeight: 700
    lineHeight: 1.4
  label:
    fontFamily: "'Barlow Semi Condensed', 'Barlow Fallback', 'Arial Narrow', sans-serif"
    fontSize: "0.8125rem"
    fontWeight: 700
    lineHeight: 1.3
    letterSpacing: "0.1em"
  wordmark:
    fontFamily: "'Barlow Semi Condensed', 'Barlow Fallback', 'Arial Narrow', sans-serif"
    fontSize: "0.8125rem"
    fontWeight: 700
    lineHeight: 1.3
    letterSpacing: "0.14em"
  strip-value:
    fontFamily: "'Barlow Semi Condensed', 'Barlow Fallback', 'Arial Narrow', sans-serif"
    fontSize: "1rem"
    fontWeight: 700
    lineHeight: 1.25
    fontFeature: "'tnum'"
  button:
    fontFamily: "'Barlow Semi Condensed', 'Barlow Fallback', 'Arial Narrow', sans-serif"
    fontSize: "1rem"
    fontWeight: 600
    lineHeight: 1.25
    letterSpacing: "0.01em"
rounded:
  xs: "2px"
  sm: "0.375rem"
  md: "0.625rem"
  lg: "1rem"
  pill: "999px"
spacing:
  "1": "0.25rem"
  "2": "0.5rem"
  "3": "0.75rem"
  "4": "1rem"
  "5": "1.25rem"
  "6": "1.5rem"
  "8": "2rem"
  "10": "2.5rem"
  "12": "3rem"
components:
  button-primary:
    backgroundColor: "{colors.brand}"
    textColor: "{colors.on-fill}"
    typography: "{typography.button}"
    rounded: "{rounded.md}"
    padding: "0.5rem 1.25rem"
    height: "2.75rem"
  button-primary-hover:
    backgroundColor: "{colors.brand-strong}"
  button-secondary:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text}"
    typography: "{typography.button}"
    rounded: "{rounded.md}"
    padding: "0.5rem 1.25rem"
    height: "2.75rem"
  button-secondary-hover:
    backgroundColor: "{colors.brand-tint}"
  button-quiet:
    textColor: "{colors.brand}"
    typography: "{typography.button}"
    padding: "0.5rem 0.5rem"
    height: "2.75rem"
  button-danger:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.error}"
    typography: "{typography.button}"
    rounded: "{rounded.md}"
    padding: "0.5rem 1.25rem"
    height: "2.75rem"
  button-danger-hover:
    backgroundColor: "{colors.error}"
    textColor: "{colors.on-fill}"
  field:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text}"
    typography: "{typography.body}"
    rounded: "{rounded.md}"
    padding: "0.5rem 0.75rem"
    height: "2.75rem"
  chip:
    textColor: "{colors.text}"
    typography: "{typography.label}"
    rounded: "{rounded.pill}"
    padding: "0 1rem"
    height: "2.125rem"
  chip-selected:
    backgroundColor: "{colors.brand}"
    textColor: "{colors.on-brand}"
  packet-card:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.sm}"
    padding: "0.75rem 0.75rem 0"
  entry-card:
    backgroundColor: "{colors.simmer-fill}"
    textColor: "{colors.text}"
    rounded: "{rounded.lg}"
    padding: "0.75rem"
  entry-card-attention:
    backgroundColor: "{colors.surface-raised}"
  notice:
    backgroundColor: "{colors.brand-tint}"
    textColor: "{colors.text}"
    rounded: "{rounded.md}"
  notice-warning:
    backgroundColor: "{colors.error-tint}"
    textColor: "{colors.error-strong}"
  dialog:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text}"
    rounded: "{rounded.lg}"
    width: "28rem"
  add-action:
    backgroundColor: "{colors.brand}"
    textColor: "{colors.on-brand}"
    rounded: "{rounded.pill}"
    size: "3.5rem"
---

# Design System: CookNote

Source of truth is the code: `frontend/src/styles/tokens.css` (every value), `global.css`,
`components.css`, `fonts.css`, and the shared components in `frontend/src/components`. Decision
0016 in `docs/architecture.md` records the choice. Where this file and the code differ, the code is
what ships.

## Overview

**Creative North Star: "The Seed Packet Shelf"**

A recipe collection kept like a kitchen garden's seed packets. Every recipe is a tidy printed
packet: a picture window above, a ruled information strip below, so a shelf of them reads at a
glance. Forest green is the printing ink (primary actions, selected states, strip labels), sage
is the packet stock, ivory the ground, charcoal the type. It is an Operate interface, phone
first, finished to the standard of Apple's Notes and Reminders.

It rejects the generic white-card recipe feed and the cream-and-serif "cookbook" costume. No
dark mode, no theme switch. Since 0025 the packets are index cards on a kitchen counter (see
below), so recipe cards carry a soft shadow; nothing else does.

**Key Characteristics:**
- Three faces: a friendly optical-size grotesk for reading, a semi-condensed face in tracked
  capitals for labels, strips, chips and navigation, and Kalam handwriting for titles (0025).
- Four type sizes; rank comes from weight and capitals, not more sizes.
- One hairline (1 px) for every rule.
- States in words plus icon or shape: dashed = waiting, solid = saved, filled = selected.
- Destructive actions outlined and set apart until hovered or focused.

## Kitchen counter layer (decision 0025, accepted)

Decision 0025 lays a kitchen look over the seed-packet system so the app reads as a place for
cooking, not a generic notebook. Where this section and older rules below differ, this section
wins.

- **Handwritten titles:** Kalam (bundled, latin 400/700, `--font-hand`) for the page `h1` and
  recipe titles on cards and In review packets. Everything else stays in the two faces. The
  page `h1` writes itself in (`ink-in`) with a chilli underline drawn under it.
- **Index cards:** a packet card is a recipe card taped to the counter: `--radius-sm`,
  `--shadow-card`, tilted by `--tilt` (alternate cards the other way), a strip of tape on top
  and ruled lines under the handwritten title. Hover or focus lifts it
  (`--shadow-card-lifted`) and straightens it.
  Cards drop in one after another when the list loads.
- **Spice covers:** a recipe with no photo gets a steaming bowl on one of six spice tints
  (tomato, haldi, chai, ghee, masala, curry leaf), picked from its id so it stays the same.
- **Simmering:** an In review packet shows a small pot with bubbles and a rattling lid, on the
  warm `simmer-fill` instead of the sage fill, still with the dashed outline. The words still
  say In review.
- **Salt on publish:** making a recipe public tips a salt shaker over the card or the
  visibility section, salt falls and a chilli PUBLIC stamp lands (`SaltShower`, 2.4 s). It is
  decorative: the switch or status line already says the new state in words, the overlay
  takes no clicks and is hidden from assistive technology, and nothing is drawn under
  `prefers-reduced-motion`.
- **Kitchen helpers:** on the recipe page (private and public) the ingredients are a
  checklist with an "N of M ready" count (a pen stroke runs through a ticked line), and Read
  aloud reads the steps with the browser's own speech synthesis, the step being read swiped
  with the marker `highlight` and marked `aria-current="step"`. Read aloud is hidden where the
  browser cannot speak. CookNote saves and sends nothing for either. Both shipped with 0025;
  `docs/product.md` describes them under What it does.
- **Colours:** chilli `accent` for the underline, stamps and the Not public yet flag; the
  spice `cover-*` pairs; `highlight` (marker yellow), `rule-line`, `tape` and `salt`. All are
  role tokens in `tokens.css`, so the Role Token Rule still holds.
- **Logo:** a recipe card taped to the counter, tilted, with a handwritten title, one ruled
  line and a chilli (`BrandMark`, 24 px). It stands before the "CookNote" wordmark wherever the
  wordmark shows (desktop bar, signed-out bar, admin bar, page brand line) and is hidden from
  assistive technology, because the wordmark names the app. It uses role tokens only. The files
  in `frontend/public/` draw the same card: `logo.svg` (the full logo), `favicon.svg` and
  `favicon.ico` (a bolder version without the ruled line, for 16 to 48 px), and the ivory card on
  forest for `apple-touch-icon.png`, `icon-192.png`, `icon-512.png` and `icon-maskable-512.png`
  (smaller, inside the mask's safe area), listed in `manifest.webmanifest`. The PNG and ICO
  files are drawn from the SVG card; redraw them when the logo changes.

## Colors

Four Warm Cookbook colours (ivory, forest, sage, charcoal) plus what states and contrast need.

### Primary
- **Forest ink** (`brand` #244c3b): primary buttons, selected chips, links, strip labels, the
  current-page underline, the focus ring, the Veg mark. `brand-strong` (#1b3a2d) for hover and
  press; `brand-tint` (#e9f0e6) for info notices and secondary-button hover.

### Neutral
- **Ivory ground** (`background` #f8f6ef): the page. Also `on-brand`: text on forest chips and
  the phone Add circle, and the inner focus ring on forest fills.
- **Sage stock** (`surface` #dde7d9): photo frames before a photo or spice cover shows,
  skeletons, empty-state icon discs, admin tiles and table heads. `pending-fill` (sage at 45%) is the In review status banner and the admin status pill;
  the In review packet itself is on `simmer-fill` (0025).
- **Paper** (`surface-raised` #ffffff): packet cards, fields, secondary buttons, dialogs, row
  groups, section cards. Also `on-fill`: text on filled primary and danger buttons.
- **Charcoal** (`text` #343a35) and **Muted** (`text-muted` #5b625c) for type; `border` (charcoal
  at 18%) for hairlines, `border-control` (#7d857f) for field, chip and secondary-button edges.
- `bar` (ivory at 94%, with the `--blur-bar` backdrop filter) for the sticky bars, admin bar
  included; `overlay` (charcoal at 40%) for
  dialog backdrops.

### State
- **Danger** (`error` #8a2a1f, `error-strong` #6e2118, `error-tint` #f7e9e6): destructive
  buttons, field errors, the error summary, warning notices, Needs attention.
- **Non-veg** (`non-veg` #7a3b1d): the Non-veg mark only.

### Named Rules
**The Role Token Rule.** Outside `tokens.css`, only role tokens (`--color-background`,
`--color-brand`, ...) are used. A hex value, a raw palette token or an ad-hoc colour in any
other stylesheet is a defect.

**The Ink on Fill Rule.** Text on a filled primary or danger button uses `--color-on-fill`
(paper); text on a selected chip or the phone Add circle uses `--color-on-brand` (ivory).

## Typography

**Reading face:** Bricolage Grotesque Variable (opsz, 200 to 800), metric-matched Arial fallback.
Titles, sentences, fields, ingredients, steps.
**Label face:** Barlow Semi Condensed 500/600/700, metric-matched Arial Narrow fallback. Labels,
strips, chips, navigation, buttons, counts.
**Hand face (0025):** Kalam 400/700, metric-matched fallback. The page `h1`, recipe card titles
and In review entry titles only. All three are bundled (latin woff2), nothing is fetched.

### Hierarchy
- **Display** (Kalam 700, 34 px / 1.25, no tracking, brand colour, with a hand-drawn chilli
  underline; 28 px under 360 px and on the auth pages): the one page title (`h1`, 0025).
- **Title** (700, 20 px / 1.3): `h2`, dialog titles, empty-state titles.
- **Body** (400, 16 px / 1.5, max 65ch): all reading text. Recipe card titles are Kalam 20 px 700
  with a 1.4 line, two lines at most (0025).
- **Label** (600 to 700, 13 px / 1.3, 0.1em, capitals): chips, strip labels, state badges, food
  marks, counts. Section headings and the "CookNote" wordmark use 0.14em.
- **Strip value / button / nav** (label face at 16 px; 700 for strip values with tabular
  numerals, 600 sentence case for buttons and desktop nav).

### Named Rules
**The Four Sizes Rule.** Only 13, 16, 20 and 34 px (28 px as the narrow display). A new rank is
made with weight or capitals, never a fifth size.

**The Capitals Are Labels Rule.** The label face in tracked capitals is for labels, strips,
chips, badges, section headings and the wordmark. Sentences, hints, errors and leads are in the
reading face, sentence case (`.page__lead`, not `.count-line`, for a sentence under a title).

## Layout

- **Frame:** content max 72 rem (`.page--wide`), forms 40 rem (`.page`), auth 26 rem, dialogs
  28 rem, reading measure 65ch. Gutter 20 px on phones, 32 px from 48 rem.
- **Spacing:** multiples of 4 px (`--space-1` to `--space-12`). Forms stack at 20 px; actions
  at 12 px.
- **Breakpoints:** 48 rem (phone tab bar to desktop top bar, dialog sheet to centred, 3-column
  cards) and 64 rem (4-column cards, two-column details and admin details). The card grid also
  steps from 1 to 2 columns at 22 rem; the display size drops below 22.5 rem.
- **Card grid:** 1 / 2 / 3 / 4 columns; gap 12 px, 20 px from 48 rem. Whole cards reflow only.
  A card narrower than 14 rem stacks its strip cells (container query).
- **Phones:** content keeps clear of the tab bar (`scroll-padding-bottom` and shell padding).
  No horizontal scroll from 320 px.

## Elevation & Depth

Flat, apart from recipe cards (0025). Fields, tiles and notices separate by hairline and tonal
stock, never by shadow.

**Shadow Vocabulary**
- `--shadow-raised` (`0 6px 16px rgb(36 76 59 / 28%)`): the raised phone Add circle and the
  focused skip link only.
- `--shadow-bar` (`0 1px 0 rgb(52 58 53 / 6%)`): the admin top bar.
- `--shadow-overlay` (`0 16px 40px rgb(52 58 53 / 24%)`): dialogs and sheets.
- `--shadow-card` (`0 6px 14px rgb(52 58 53 / 14%)`) and `--shadow-card-lifted`
  (`0 12px 22px rgb(52 58 53 / 20%)`): recipe cards at rest and on hover or focus (0025).

**The Flat Packet Rule.** Replaced by 0025: a recipe card has `--shadow-card`, and
hover or focus lifts it to `--shadow-card-lifted`. Tiles, fields and notices stay flat.

## Shapes

- Radius: `xs` 2 px (food mark), `sm` 6 px (recipe cards since 0025, packet tags, skeleton
  blocks, entry thumbnails), `md` 10 px (buttons, fields, notices, photos, admin tiles and
  tables), `lg` 16 px (In review packets, section cards, row groups, dialogs, details photo),
  `pill` (chips, admin status, Add circle).
- Lines: `--line-hair` 1 px for every rule and border; `--line-mark` 1.5 px only for the In
  review dashed outline and the food-mark square; `--line-current` 2 px for the current-page
  underline; `--line-focus` 3 px for the focus ring.
- Photos sit in fixed 4:3 frames that reserve space; images cover and never set height.

## Components

### Packet card (`.recipe-card`, `RecipeCard`, `PublicPacketCard`)
The signature, as an index card since 0025: paper, `--radius-sm`, `--shadow-card`, a slight
tilt, tape on top and ruled lines under the title.
- **Window:** 4:3 `PhotoThumbnail` (a steaming bowl on a spice tint when there is no photo). Food mark
  top-left on an ivory tag (word visually hidden); Public flag top-right (My Recipes only,
  `aria-hidden`, the switch below says it in words).
- **Title:** `h2 > a.packet__link`; the link's `::after` stretches over the whole card, so the
  card never nests interactives. Two-line clamp at a 22 px line height, minimum 44 px, so no
  sliver of a third line shows. Footer controls and the creator link sit above it (`z-index: 1`).
- **Strip:** `InfoStrip` pinned to the bottom of the body. Every card cell stays; a missing
  value reads "Not given". My Recipes shows Total and Updated; Explore and Saved show Total and
  "by" (creator link, ellipsis-cut, 44 px). Contract and direction name Prep / Cook / Serves.
- **Footer:** full-width card actions (Public/Private switch, save control); hidden when empty.

### In review packet (`.entry-card`)
Compact, one link: handwritten title, `StateBadge`, the simmering pot, optional 56 px thumbnail.
In review: 1.5 px dashed forest outline on `simmer-fill`, hover to sage. Needs attention: solid
danger outline on paper.

### Info strip (`InfoStrip`, `<dl>`)
Hairline above, cells divided by hairlines; label (13 px forest caps, 600) over value (16 px
700 label face, tabular). Details variant (`.info-strip--details`): 2-column ruled grid; empty
servings are omitted, empty times read "Not specified" (FR-008). Contract says strip labels are
muted; the build prints them in forest.

### Food mark (`FoodMark`, `FoodSymbol`)
A 13 px square, 1.5 px border, 2 px radius: a dot for Veg (forest), a triangle for Non-veg
(non-veg brown). Shape differs as well as colour; the word sits beside it except on photo tags
(visually hidden) and inside the filter chips (the chip says it).

### State badge (`StateBadge`)
The one state vocabulary: In review (clock, forest), Needs attention (alert, danger), Private
(lock, muted), Public (globe, forest). Icon plus word in 13 px tracked caps, always.

### Chips (`.chip`)
34 px pill inside a 44 px hit area; a visually hidden radio covers the chip. Hairline
`border-control`, label face caps. Hover: forest edge. Selected (`:checked` or
`aria-current="page"`): forest fill, ivory text and mark. Focus ring on the face.

### Buttons (`.button`)
44 px minimum, 10 px corners, label face 16 px 600 sentence case, optional 18 px icon.
- **Primary:** forest fill, paper text; hover and press forest-strong; focus adds an inner
  ivory ring inside the forest outline. Full width at the end of phone forms, own width from 48 rem.
- **Secondary:** paper, `border-control` edge, charcoal; hover forest edge on forest-tint.
  Disabled: dashed edge, muted text.
- **Quiet:** forest text, underline on hover, still 44 px.
- **Danger:** outlined (danger edge and text on paper) until hover, focus or press, then filled
  danger with paper text and an inner paper ring. Always set apart: `.actions__apart` pushes it
  right, `.actions__apart-row` puts it on its own row under a hairline with 24 px above.
- **Busy:** label kept, spinner added, `aria-disabled`.

### Fields (`components/forms`)
Label above (16 px 600), hint under the label (muted), error under the field (danger, alert
icon, words). Input 44 px, paper, `border-control`, 10 px corners; hover muted edge; focus forest
edge plus ring; invalid danger edge doubled by an inset hairline; read-only dashed on ivory.
Text areas grow from their row count (`field-sizing: content`), capped at 60svh. Selects draw the
chevron from `--image-select-chevron`. A failed submit shows `.form-summary` (danger-tint, links
to each field; class kept for tests).

### Notices
`.notice` (forest-tint, info icon), `.notice--warning` (danger-tint, danger edge and text,
warning icon), `.confirmation` (forest edge and text, check icon, 600). Block boxes, 10 px
corners, icon drawn by mask in `currentColor`.

### Empty state (`EmptyState`)
Centred, max 30 rem: icon in a 48 px sage disc (danger-tint disc in the error tone), 20 px title,
muted body, one action. Used for empty lists, no results, load errors and not found. Contract
says a 40 px icon.

### Skeletons
Sage blocks in the final shapes (packet card with 4:3 window, lines, strip) with a 1.2 s shimmer,
always paired with a muted loading line. Shimmer stops under reduced motion.

### Dialogs (`.confirm-dialog`)
Phones: a bottom sheet, 16 px top corners, decorative drag handle, safe-area padding, actions
sharing the width. From 48 rem: centred, 28 rem, 24 px padding, actions right-aligned. Charcoal
40% backdrop, overlay shadow, entrance only (fade plus rise: 24 px on phones, 8 px on desktop).

### Navigation
- **Phone tab bar** (< 48 rem, signed in): fixed bottom, ivory veil with blur, hairline top,
  64 px plus safe area. My Recipes, Explore, Add Recipe, Saved, Profile: icon over a 13 px label.
  Add Recipe is a raised 56 px forest circle (`--shadow-raised`) with an ivory plus, lifted 24 px.
- **Desktop top bar** (>= 48 rem): sticky, same veil, hairline bottom, inside the 72 rem frame.
  Logo and wordmark, the four destinations (icon plus 16 px label), then Add Recipe as a primary
  button at the right. The page wordmark hides where a bar carries it.
- **Signed-out bar:** one sticky bar at all widths: logo and wordmark, Explore, Log in, Create account.
- **Current page:** forest ink, 2 px underline under the label, `aria-current="page"`.
- **Skip link:** the first focusable element; a paper chip, forest text, shown on focus.

### Admin
Own sticky bar with the logo and wordmark and a charcoal "Admin" pill, links with a forest underline for
the current page. Dashboard stat tiles: sage, hairline, 10 px corners, caps label over a 34 px
tabular figure; 2 columns, 4 from 64 rem. Status filters are pill links (filled forest and
underlined when current). Tables in a hairline frame with sage sticky heads; under 48 rem a
`.admin-table--stack` table becomes one small sage card per row, each cell labelled from
`data-label`. Details split 1.5fr / 1fr from 64 rem.

### Settings rows and section cards
`.row-group`: an Apple-style grouped list, paper, 16 px corners, hairline separators, 52 px rows
with a muted chevron. Inside a `.card` it runs edge to edge instead of nesting a second card.

## Do's and Don'ts

### Do:
- **Do** take every colour, size, radius, line, shadow and duration from `tokens.css`, and only
  role tokens outside it.
- **Do** build any recipe list from the packet card: 4:3 window, stretched title link with the
  2-line clamp, `InfoStrip` with "Not given" for missing card values, whole-card reflow.
- **Do** show every state as icon or shape plus words (`StateBadge`, `FoodMark`, dashed vs solid,
  underline plus `aria-current`).
- **Do** give every interactive element a 44 px target (`--target`) and keep the 3 px forest
  focus ring at a 2 px offset (inner ivory or paper ring on filled buttons).
- **Do** outline destructive actions in danger and set them apart (`.actions__apart` or
  `.actions__apart-row`).
- **Do** use `EmptyState` for empty, no-results, error and not-found, and skeletons in final
  shapes with a loading line.
- **Do** keep interface motion to 120 to 200 ms `--ease-out` on colour, border, shadow, opacity
  and transform. The decorative kitchen moments (0025: card drop, title ink, steam, simmer pot,
  salt on publish) may run longer on the `--motion-*` tokens, never block input, and
  everything stops under `prefers-reduced-motion`.

### Don't:
- **Don't** add a fifth type size, a fourth face, or tracked capitals on sentences. Kalam (0025)
  is for page and recipe titles only, never for body text, labels or controls.
- **Don't** put a shadow on a tile or field; only recipe cards (0025), the Add circle, skip
  link, bars and dialogs are lifted.
- **Don't** use a rule heavier than 1 px except the 1.5 px In review outline and food mark.
- **Don't** nest a button or link inside the packet title link; lift controls above it with
  `z-index: 1`.
- **Don't** mark Veg / Non-veg, selection or the current page by colour alone.
- **Don't** add dark mode, a theme switch, or a cream-and-serif cookbook look.
- **Don't** animate layout properties or give a dialog an exit animation.
