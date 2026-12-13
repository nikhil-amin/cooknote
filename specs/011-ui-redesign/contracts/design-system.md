# UI Contract: CookNote Design System ("Seed packet")

The binding visual contract for every screen. Values come from tokens (see
[data-model.md](../data-model.md)), and the reasons are in [research.md](../research.md). Rules
marked **MUST** are checked in the finish review and, where automatable, by tests.

## 1. Global rules

- MUST use only role tokens for colour, the four type sizes, the space scale and the radius scale.
  Hex values, px font sizes and ad-hoc shadows outside `tokens.css` are defects.
- MUST keep the four Warm Cookbook colours in their §6.5 roles. No dark mode, no theme switch.
- MUST use one hairline weight (1 px) for rules and dividers.
- MUST show every state in words or icon plus colour, never colour alone.
- MUST keep every accessible name, role, `aria-*` relationship and visible string that exists
  today, except an owner-approved copy change.
- MUST give each interactive element at least 44 × 44 px and a visible 3 px forest focus ring
  with a 2 px offset (on forest fills: an ivory ring).
- MUST reflow without horizontal scroll from 320 px.

## 2. Type

| Use | Spec |
|---|---|
| Wordmark "CookNote" | Label face, 13 px, 700, tracked 0.14em, capitals, forest |
| Page title | Text face, 34 px (28 px under 360 px), 700, letter-spacing −0.02em, charcoal |
| Count / subtitle line under a title | Label face, 13 px caps, muted |
| Section heading (In review, Ingredients, Method…) | Label face, 13 px, 700, tracked 0.14em caps, charcoal, with an optional muted aside on the right |
| Card title | Text face, 16 px, 700, line height 1.25, at most 2 lines on cards (clamped, with the full name in the link) |
| Body, steps, ingredients, fields | Text face, 16 px, 400, line height 1.5, max 65ch |
| Strip label / value | Label face: label 13 px caps muted; value 16 px 700 tabular numerals |
| Dialog / section title | Text face, 20 px, 700 |

## 3. Components

### Buttons
- **Primary**: forest fill, ivory text (label face, 16 px, 600, sentence case), radius md, 44 px
  tall, 20 px padding. Hover and press use forest-strong.
- **Secondary**: paper fill, control-line border, charcoal text.
- **Quiet**: text-only forest with an underline on hover; it still has a 44 px hit area.
- **Destructive**: outlined in danger until hover or focus, then filled danger. It is always
  separated from other actions by at least 24 px or placed on its own row.
- **Busy**: label plus a spinner icon; `aria-disabled` and the existing behaviour.

### Fields
44 px tall, white fill, control-line border, radius md. The label sits above (16 px, 600), the
hint below the label (muted), the error below the field (danger, alert icon, words). Focus: a
forest border plus the ring. Invalid: a danger border plus the error text. Text areas start at 5
or 8 rows and grow, capped at 60svh.

### Chips (Veg / Non-veg filter, sort)
34 px visual height within a 44 px hit area, pill radius, label face in capitals. The selected chip
has a forest fill with ivory text. Chips carry FoodMark where relevant.

### Packet card (every recipe list)
- **Container**: paper fill, hairline border, radius lg, no shadow; the whole card is the
  link-target area for its title link (the title is the link; the card does not nest
  interactives).
- **Picture window**: 4:3, cover, the placeholder icon on sage when there is no photo. The FoodMark
  tag sits top-left on an ivory chip, and the Public tag top-right (My Recipes only).
- **Body**: title (2-line clamp), then the InfoStrip (2–3 ruled cells), then a footer row for card
  actions (the visibility switch on My Recipes, the save control where it exists today).
- **Grid**: 1 column below 22 rem, 2 columns from 22 rem, 3 from 48 rem, 4 from 64 rem. Gap 12 px
  on phones and 20 px on desktop. Whole cards only.

### In review packet
Same footprint family as the packet card but compact: title, StateBadge and an optional 4:3
thumbnail. In review: a dashed 1.5 px forest outline on a sage tint. Needs attention: a solid
danger outline on paper. It is laid out as a horizontal row that wraps to a grid on desktop. The
whole packet is one link, as today.

### InfoStrip
A row of equal cells separated by hairlines, with a hairline above. Cell: label (caps) over value.
On cards the cells are fixed and a missing value reads "Not given" (pending owner approval, R10).
On details, cells without values are omitted.

### FoodMark
13 px square with a 1.5 px border and radius sm. Veg: a forest dot. Non-veg: a non-veg triangle.
The word is visible next to it except in the photo overlay tag, where it is visually hidden.

### StateBadge
Label face, 13 px caps, an icon plus the word; colour follows state (forest, danger, muted).

### EmptyState
Centred within the content column: a 40 px icon in a sage circle, a 20 px title, one line of muted
body, and one primary or secondary action.

### Notices
Full-width banner inside the content column, radius md, tint background (forest-tint for
success/info, danger-tint for errors), icon plus text, an optional close. `aria-live` as today.

### Dialogs
- **Phone**: a bottom sheet with a top radius lg and a drag-handle visual (decorative only).
- **Desktop**: a centred dialog, 28 rem wide.
- Overlay of charcoal at 40%. Title 20 px. Actions at the bottom: the cancel (secondary) and the
  destructive or confirm action. The destructive action sits on the right, separated.
- Focus trap and return as today.

### Skeletons
Sage blocks in the final shapes (packet card, strip, rows) with a 1.2 s shimmer, stopped under
reduced motion. The existing status text is kept.

## 4. Navigation and frame

| Layout | Phone (< 48 rem) | Desktop (≥ 48 rem) |
|---|---|---|
| Signed-in | Bottom tab bar: My Recipes, Explore, **Add Recipe** (raised 56 px forest circle with a plus and the label "Add Recipe" under it), Saved, Profile; ivory, hairline top, safe-area padding | Sticky top bar: wordmark, then My Recipes, Explore, Saved, Profile, then an **Add Recipe** primary button |
| Signed-out | Top bar: wordmark, Explore, Log in, Create account (primary) | Same |
| Admin | Top bar: wordmark + "Admin" chip, Dashboard, Submissions, Password, Log out | Same |

- **Current page**: forest ink, a 2 px underline under the label and `aria-current="page"`.
- **Content frame**: 72 rem max width, 20 px side padding on phones and 32 px on desktop. Forms
  40 rem max.
- **Skip link**: first focusable element, a paper chip, forest text, visible on focus.

## 5. Photos

Follows research R6. Frames reserve space, and images never set their own height. On details: 4:3,
`max-height: 50svh` on phones; the left column at ≤ 28 rem on desktop.

## 6. Motion

Transitions of 120–200 ms ease-out on colour, border, shadow, opacity and transform only. Dialog
and sheet entrance: fade plus 8 px rise or slide-up. No layout-property animation. Everything is
disabled under `prefers-reduced-motion: reduce`.
