# Data Model: Frontend UI/UX Redesign

This feature changes no persisted data, API payload or client state shape. The "model" here is
the design system: the tokens and the shared UI components that every screen uses. Each
component's visual contract is in [contracts/design-system.md](contracts/design-system.md).

## Design tokens (`frontend/src/styles/tokens.css`)

| Group | Tokens | Rules |
|---|---|---|
| Colour | `--color-ivory`, `-forest`, `-sage`, `-charcoal`, `-paper`, `-muted`, `-line`, `-control-line`, `-forest-strong`, `-forest-tint`, `-nonveg`, `-danger`, `-danger-tint` | Values and contrast in research R4. Screens use the role aliases below, never raw hex |
| Colour roles | `--color-background`, `--color-surface`, `--color-surface-raised`, `--color-text`, `--color-text-muted`, `--color-brand`, `--color-on-brand`, `--color-focus`, `--color-border`, `--color-border-control` | The only colour tokens used outside `tokens.css` |
| Type | `--font-text` (Bricolage + fallback), `--font-label` (Barlow Semi Condensed + fallback); `--text-label` 0.8125rem, `--text-body` 1rem, `--text-title` 1.25rem, `--text-display` 2.125rem; `--tracking-label` 0.1em | Four sizes only (R5) |
| Space | `--space-1` 4 px through `--space-12` 48 px (1, 2, 3, 4, 5, 6, 8, 10, 12) | Multiples of 4 |
| Radius | `--radius-sm` 6 px (marks, tags), `--radius-md` 10 px (fields, buttons), `--radius-lg` 16 px (cards, dialogs), `--radius-pill` | — |
| Line | `--line-hair` 1 px | One hairline weight for every rule (raise); 1.5 px only for the dashed In review outline and the food mark |
| Elevation | `--shadow-raised` (Add Recipe button, sticky bars), `--shadow-overlay` (dialogs, sheets) | Cards are flat with a hairline; no shadow |
| Layout | `--frame-max` 72rem, `--form-max` 40rem, `--measure` 65ch, `--nav-height` 4rem, breakpoints 48rem (nav) and 64rem (two-column details) | — |
| Motion | `--motion-fast` 120ms, `--motion-base` 200ms, `--ease-out` | All disabled under reduced motion |

## Shared components

| Component | Status | Props (unchanged unless new) | Responsibilities |
|---|---|---|---|
| `Icon` | NEW | `name` (book, compass, plus, bookmark, person, search, sort, camera, lock, globe, alert, check, close, chevron, clock) | Decorative SVG, `aria-hidden` |
| `FoodMark` | NEW | `classification`, `withLabel?` | Square mark with a dot (Veg) or a triangle (Non-veg). The text "Veg"/"Non-veg" is visible, or kept for screen readers when used as an overlay |
| `ClassificationBadge` | KEPT (wraps `FoodMark`) | `classification` | Existing call sites keep working |
| `StateBadge` | NEW | `state`: `IN_REVIEW`, `NEEDS_ATTENTION`, `PRIVATE`, `PUBLIC` | The words plus an icon; never colour alone |
| `InfoStrip` | NEW | `items: { label, value }[]` | A ruled row of cells. On cards a fixed cell count with "Not given"; on details, items without a value are omitted |
| `EmptyState` | NEW | `icon`, `title`, `children`, `action?` | Empty, no results, load error and not found |
| `PhotoThumbnail` / `RecipePhotoImage` | RESTYLED | unchanged | Fixed-ratio frame, cover, placeholder on missing or failed (R6) |
| `PhotoPicker` | RESTYLED | unchanged | Bounded 4:3 preview |
| `TextField`, `TextAreaField`, `PasswordField`, `SubmitButton`, `FormErrorSummary` | RESTYLED | unchanged | Sizes in R9; `.form-summary` and `.field__toggle` kept |
| `AppNav`, `PublicLayout`, `AdminLayout`, `SignedInLayout`, `PageShell` | RESTYLED | unchanged | Navigation in R8 |
| Packet card (`RecipeCard`, `ExploreCard`, `SavedCard`, profile card) | RESTYLED | unchanged | One structure (FR-011): photo frame with a food-mark tag, title, strip, footer |
| `EntryCard` | RESTYLED | unchanged | A dashed packet for In review; a solid danger outline for Needs attention |
| Dialogs (`DeleteRecipeDialog`, `MakePrivateDialog`, `RemovePhotoDialog`, `DeleteEntryDialog`) | RESTYLED | unchanged | Sheet on phone, centred on desktop; the destructive action set apart |

## UI state vocabulary (presentation only)

| State | Where | Drawn as |
|---|---|---|
| In review (`PENDING_ANALYSIS`, `PROCESSING`) | In review packets, in-review page | Dashed 1.5 px forest outline, sage tint, a "…" or clock icon, the words "In review" |
| Needs attention (`FAILED`) | In review packets, in-review page | Solid danger outline, an alert icon, the words "Needs attention" |
| Private / Public | Card footer switch, details | A lock or globe icon plus the word, and the switch's own on/off text |
| Veg / Non-veg | Cards, details, filters | FoodMark: square with a dot or a triangle, plus the word |
| Unavailable / disabled | Buttons, retry cooldown | 45% opacity forbidden for text; instead muted text, a dashed border and `aria-disabled` |
