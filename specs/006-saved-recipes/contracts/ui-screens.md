# Contract: Screens (Saved recipes)

Changes to the routes and screens of 002–005. Design rules (Warm Cookbook, in-app messages, WCAG 2.2
AA, 44 CSS px targets) apply to everything here (FR-019).

## Routes

| Route | Access | Change |
|---|---|---|
| `/saved` | Signed in (`RequireAuth`, `SignedInLayout`) | **New**: the Saved screen |
| `/recipes/:id` | Everyone (`OpenLayout`) | The public view gains the save control and a context-aware way back |
| `/login?returnTo=…` | Anonymous | `/saved` added to the allowed return targets; `/recipes/<uuid>` already allowed |

## Main navigation (`AppNav`)

Order: My Recipes, Explore, **Saved** (new), Add Recipe (primary action), Account. Same bottom bar on
phones and top bar on wider screens (FR-018). Saved is marked current on `/saved`.

## Saved screen (`/saved`)

- Heading "Saved recipes". Page title "Saved recipes · CookNote".
- **List**: cards newest saved first (FR-006). Each card:
  - recipe name as a link to `/recipes/:id`, carrying navigation state `{ from: 'saved' }`;
  - Veg / Non-veg in words; "Total N min" or "Total time not specified"; "by <username>" (FR-007);
  - a **Remove from Saved** button, accessible name "Remove from Saved: <recipe name>" (it starts
    with the visible text, as WCAG 2.5.3 requires).
- **Remove** (spec Q4): no dialog. While the request runs the button is disabled (FR-020). On
  success the card disappears, a status message "Removed <name> from Saved." is announced, and focus
  moves to the next card's link, else the previous card's link, else the empty-state heading
  (research R12). On failure: an inline error on that card, the card stays, the button is enabled
  again.
- **Paging**: Load more button always present while there are more; automatic loading at the end of
  the list on phone widths (shared `useInfiniteScroll`). Newly loaded cards are announced; focus
  handling as Explore (005 FR-017).
- **States** (FR-009): loading ("Loading…", `role="status"`); empty — heading "No saved recipes
  yet", text "Open a recipe in Explore and choose Save to keep it here.", link "Browse Explore";
  end of list "That's all your saved recipes."; error with a Try again button.
- No search, filter or sort controls (spec Q2).

## Public recipe view (`/recipes/:id`, non-owner)

Placed after the creator line, before the recipe body:

| Viewer | Saved state | Shows |
|---|---|---|
| Signed in, non-owner | loading | Disabled button "Checking…" |
| Signed in, non-owner | not saved | Button **Save** (accessible name "Save <recipe name>") |
| Signed in, non-owner | saved | Text "Saved" and button **Remove from Saved** |
| Anonymous | — | Link **Log in to save** → `/login?returnTo=/recipes/<id>`; after login the visitor is back on the recipe, not saved (spec Q3) |
| Owner | — | Never reaches this view (owner details have no save control, FR-005) |

- Save success: status message "Saved. Find it in Saved." with a link to `/saved`. Remove success:
  "Removed from Saved." Both announced (`role="status"`).
- While a request runs the button is disabled (FR-020). Network or server error: an inline error, the
  previous state kept.
- `RECIPE_NOT_FOUND` from Save (made private or deleted meanwhile): the view is replaced by
  "Recipe unavailable".
- `BOOKMARK_OWN_RECIPE` cannot happen through the UI; if it does, it is shown as an inline error.
- **Way back**: "Back to Saved" (`/saved`) when opened from Saved, otherwise "Back to Explore" with
  the Explore query (005).

## Recipe unavailable

Unchanged wording. Its link is "Back to Saved" when the recipe was opened from Saved, otherwise
"Back to Explore" (FR-010).

## Unchanged

Explore cards (spec Q1), the owner recipe details, My Recipes, the make-private and delete
confirmations (their wording already mentions Saved collections), the account deletion warning.
