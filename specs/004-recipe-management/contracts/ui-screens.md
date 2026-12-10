# Contract: Screens and Routes

This contract extends the [003 screens contract](../../003-ai-recipe-creation/contracts/ui-screens.md).
These rules carry over unchanged:

- the same Warm Cookbook tokens;
- one `<h1>` per screen;
- the document title "… · CookNote";
- focus moved to the `<h1>` after navigation;
- WCAG 2.2 AA (NFR-A11Y-01);
- in-app messages only (§6.5).

## Routes

Every route below is signed-in. Anonymous visitors go to `/login?returnTo=…`.

| Path | Screen | Spec |
|---|---|---|
| `/` | **My Recipes** (replaces the temporary landing page) | FR-001–FR-006, FR-020 |
| `/recipes/:id` | **Recipe details** | FR-007, FR-008, FR-013, FR-014 |
| `/recipes/:id/edit` | **Edit recipe** | FR-009–FR-012 |
| `/recipes/new`, `/submissions…`, `/account…` | Unchanged screens, now inside the signed-in layout | FR-021 |

- All signed-in routes are children of one layout route: `RequireAuth` → `SignedInLayout`
  (research R10).
- `/recipes/:id` and `/recipes/:id/edit` are added to the `returnTo` allow-list, matched by shape.
- `LandingPage` is removed.

## Signed-in layout and navigation (FR-021)

`SignedInLayout` renders, in this order:

1. A **Skip to content** link, visible on focus, that targets the page's `<main>`.
2. **`AppNav`**, a `<nav aria-label="Main">` containing:
   - **My Recipes** (`/`), a destination;
   - **Add Recipe** (`/recipes/new`), a primary-styled action;
   - **Account** (`/account`), a destination.

   The current destination has `aria-current="page"`. At widths of 640 px and below, it is a
   fixed bottom bar: each destination shows an icon and a text label, and Add Recipe is a raised
   central button. The page gets bottom padding so the bar never covers content. Above 640 px it
   is a top bar. Every target is at least 44 × 44 CSS px.
3. The page (`<Outlet/>`).

**Log out** moves to Account settings, as a secondary button at the end of the page with the
existing behaviour.

## Screens

### My Recipes (`/`)

- **Heading and links**:
  - Heading "My Recipes".
  - Link **Pending AI submissions** (`/submissions`).
- **Controls**, in one `<search>` / `role="search"` region:
  - **Search recipes**: a labelled text input. The URL updates 300 ms after the last keystroke,
    replacing the history entry.
  - **Show**: a radio group with All, Veg and Non-veg.
  - **Sort by**: a labelled `<select>` with Recently updated, Newest first, Oldest first and
    Name A–Z.

  Every control reads from and writes to the URL query: `q`, `type` (`veg`/`nonveg`), `sort`
  (`newest`/`oldest`/`name`). Default values are left out.
- **List**: a `<ul>` of recipe cards, each linking to `/recipes/:id`. The link text is the recipe
  name. Each card also shows:
  - a classification badge with the text "Veg" or "Non-veg" plus an icon, never colour alone;
  - the total time ("Total 30 min" or "Total time not specified");
  - "Updated" with the relative time and a `<time>` element.
- **Load more** button when `hasMore`. New items are appended, and focus stays on the button.
- **Live region**: a polite status announces the result count after each change, for example
  "3 recipes shown" or "No recipes match".
- **States**:
  - Loading: "Loading recipes…".
  - **Empty collection** (no recipes at all, no query): "You haven't saved any recipes yet." with
    a primary **Add Recipe** link.
  - **No results** (a query is active): "No recipes match your search." with a **Clear search
    and filters** button that resets to the defaults and moves focus to the search field.
  - **Error**: a friendly message with **Try again**.
- **Flash message**: after a deletion it shows "Recipe deleted." in a polite status region,
  passed through navigation state and shown once.

### Recipe details (`/recipes/:id`)

- **Heading**: the recipe name.
- **Facts**, as a `<dl>`:
  - Classification ("Veg" / "Non-veg").
  - Preparation, Cooking and Total time, each either "N minutes" (formatted as "1 hour 30
    minutes" from 60 minutes up; "0 minutes" for 0) or "Not specified".
  - Servings, which is left out when null.
- **Ingredients**: a `<ul>` in saved order, each item "quantity unit name" with empty parts left
  out (for example "two onions", "salt").
- **Steps**: an `<ol>` in saved order.
- **Dates**: "Created …" and "Last updated …" in `<time>` elements.
- **Actions**: **Edit** (a link to `/recipes/:id/edit`) and **Delete** (a button that opens the
  dialog). Then a link **Back to My Recipes**, which keeps the list query when the user came from
  the list.
- **Not found** (404): "This recipe could not be found." with a link to My Recipes.

### Delete confirmation (dialog on Recipe details; FR-014)

- A native `<dialog>` opened with `showModal()`. It is labelled by its heading "Delete this
  recipe?" and described by the text.
- **Text** (FR-REC-05 wording, unchanged):
  > This recipe will be permanently deleted. It will disappear from Explore, be removed from all
  > Saved collections, and its photo will be deleted. This cannot be undone.
- **Buttons**: **Cancel** gets the initial focus. **Delete recipe** is styled as danger and
  shows "Deleting…" while busy, disabled.
- **Escape** and **Cancel** close the dialog, and focus returns to **Delete**.
- **Outcomes**:
  - 204: navigate to `/` with the "Recipe deleted." flash.
  - 404: navigate to `/` with "This recipe no longer exists."
  - Network or 5xx error: the dialog stays open with the error message.

### Edit recipe (`/recipes/:id/edit`)

- **Heading**: "Edit recipe".
- **Fields**: the shared `RecipeContentFields` (research R12), with the same fields, labels,
  row buttons, hints and announcements as the 003 Review screen, prefilled from the recipe. There
  are no notes and no original text.
- **Actions**:
  - **Save changes** is the primary button and shows "Saving…" while busy, disabled (FR-024).
  - **Cancel** is a link to `/recipes/:id`.
- **Outcomes**:
  - 200: navigate to `/recipes/:id`, where a polite status says "Changes saved."
  - 400: field errors and the error summary, as on Review.
  - 409 `RECIPE_VERSION_CONFLICT`: a warning notice "This recipe was changed somewhere else." with
    **Reload latest version**. Reloading replaces the fields after the user confirms, and the
    user's edits stay until they reload (spec US2 scenario 6).
  - 404: "This recipe no longer exists." with a link to My Recipes.

### Submission — `SAVED` (changed, FR-022)

"Recipe saved. Only you can see it." Links: **View recipe** (`/recipes/{recipeId}`), **My
Recipes** (`/`), **Add another recipe**.

## New and moved frontend modules

| Module | Purpose |
|---|---|
| `components/SignedInLayout.tsx`, `components/AppNav.tsx` | Layout route, skip link, navigation |
| `components/recipe-editor/` | Moved `IngredientListEditor`, `StepListEditor`, `rowList`; new `RecipeContentFields`, `recipeForm.ts` |
| `features/recipes/recipesApi.ts` | Typed calls and error-code mapping (`RECIPE_NOT_FOUND`, `RECIPE_VERSION_CONFLICT`) |
| `features/recipes/MyRecipesPage.tsx`, `RecipeCard.tsx` | List screen |
| `features/recipes/RecipeDetailsPage.tsx`, `DeleteRecipeDialog.tsx` | Details and deletion |
| `features/recipes/EditRecipePage.tsx` | Edit screen |
| `features/recipes/formatMinutes.ts`, `useDebouncedValue.ts`, `listQuery.ts` | Formatting, debounce, URL ↔ query mapping |

## Error code → screen behaviour

| Code | Behaviour |
|---|---|
| `VALIDATION_FAILED` | On Edit: each `errors[]` item on its field, plus the summary. On the list (a hand-edited URL): the invalid parameter is reset to its default |
| `RECIPE_NOT_FOUND` | The not-found message with a link to My Recipes (details and edit); on delete, go to `/` with "This recipe no longer exists." |
| `RECIPE_VERSION_CONFLICT` | The conflict notice with **Reload latest version** |
| `NOT_AUTHENTICATED`, `CSRF_TOKEN_INVALID`, 5xx, unreachable | As in 002 and 003; the edit fields keep their values |
