# Contract: Screens and Routes

This contract extends the [004 screens contract](../../004-recipe-management/contracts/ui-screens.md).
These rules carry over unchanged:

- the Warm Cookbook tokens;
- one `<h1>` per screen;
- the document title "… · CookNote";
- focus moved to the `<h1>` after navigation;
- WCAG 2.2 AA (NFR-A11Y-01);
- in-app messages only (§6.5);
- touch targets of at least 44 × 44 CSS px.

## Routes

| Path | Who | Screen | Spec |
|---|---|---|---|
| `/` | Signed in | My Recipes (unchanged, plus visibility labels) | FR-007 |
| `/` | Signed out | Redirect (replace) to `/explore`. If the session just ended, go to Login with the "session ended" notice, as today | FR-025, research R11 |
| `/explore` | **Everyone** | **Explore** (new) | FR-012–FR-020 |
| `/recipes/:id` | **Everyone** (was signed-in only) | Owner: Recipe details with visibility and Share. Others: **Public recipe view** (new). Otherwise "no longer available" | FR-008–FR-011, FR-020 |
| `/recipes/new`, `/recipes/:id/edit`, `/submissions…`, `/account…` | Signed in | Unchanged | — |
| `/login`, `/register` | Signed out | Unchanged, plus a **Browse public recipes** link to `/explore` | FR-025 |

- `/explore` and `/recipes/:id` are children of the new `OpenLayout` route (research R11). It
  renders `SignedInLayout` for a signed-in user and `PublicLayout` otherwise, and shows the
  loading state while the session is checked.
- `safeReturnTo` also allows `/explore` (with its query string).

## Layouts and navigation

- **`AppNav`** (signed in), in order:
  1. **My Recipes** (`/`);
  2. **Explore** (`/explore`, new);
  3. **Add Recipe** (raised, centre);
  4. **Account**.

  Explore is a destination with an icon and a text label, and `aria-current="page"` when active.
- **`PublicLayout`** (signed out):
  - A **Skip to content** link.
  - A `<header>` with **CookNote** (a link to `/explore`) and `<nav aria-label="Main">`:
    - **Explore**;
    - **Log in**: a link to `/login?returnTo=<current path and query>`;
    - **Register**: a link to `/register`.
  - The page (`<Outlet/>`).

  It is a single top bar at every width, because there is no bottom bar for visitors.

## Screens

### Explore (`/explore`)

- **Heading**: "Explore". Under it the intro line "Recipes shared by CookNote cooks."
- **Controls**: in a `role="search"` region:
  - **Search recipes**: a labelled text input. The URL updates 300 ms after the last keystroke,
    replacing the history entry.
  - **Show**: a radio group with All, Veg and Non-veg.

  Both read from and write to the URL query `q` and `type` (`veg`/`nonveg`), as in My Recipes.
  There is no sort control (FR-013).
- **List**: a `<ul>` of `ExploreCard`s. Each card links to `/recipes/:id`, with the recipe name as
  the link text, and shows:
  - the classification badge in words;
  - the total time ("Total 30 min" or "Total time not specified");
  - "by *username*" as plain text (profile links come with the profile feature).
- **Paging** (FR-017, research R12):
  - A **Load more** button whenever more recipes exist. Focus stays on it, or moves to the end
    message when the end is reached.
  - At widths of 640 px and below, an invisible sentinel after the list loads the next page when
    it scrolls into view. Loads never overlap.
  - At the end: "You've reached the end." with no button.
- **Live region** (polite):
  - "N recipes shown" after a query change;
  - "N more recipes loaded" after each page;
  - "You've reached the end."
- **States**:
  - Loading: "Loading recipes…".
  - **Nothing shared yet** (no query and no results): "No recipes have been shared yet." For a
    signed-in user it adds "Make one of your recipes public from its page to share it here." with
    a link to My Recipes.
  - **No results** (a query is active): "No recipes match your search." with **Clear search and
    filters**, which moves focus to the search field.
  - **Error**: a friendly message with **Try again**.
- **Going back**: returning from a recipe restores the query from the URL and reloads from the
  first page.

### Recipe details — owner (`/recipes/:id`, changed)

The 004 screen, with these additions placed after the facts and before the Edit / Delete actions:

- **Visibility section**: a `<section aria-labelledby>` with the heading "Visibility".
  - **Status line**, in words, not colour alone:
    - Private: "**Private** — only you can see this recipe."
    - Public: "**Public** — published *date*. Anyone with the link can see it, and it appears in
      Explore."
  - **Make public** (when Private): one click with no dialog. While busy it shows "Making
    public…", disabled. On 200 a polite status says "This recipe is now public. Anyone with the
    link can see it, and it appears in Explore." The status line updates.
  - **Make private** (when Public): opens the **Make-private dialog**.
  - **Share** (only when Public): the `ShareRecipe` controls (Copy link, and Share… where available).
- **Dates**: "Published …" is added next to Created / Last updated while Public.
- **My Recipes card**: gains a "Public" or "Private" label in text.

### Make-private dialog (FR-005)

- A native `<dialog>` opened with `showModal()`, labelled by its heading "Make this recipe
  private?".
- **Text**, exactly:
  > Making this recipe private will remove it from the Saved collections of everyone who
  > bookmarked it.

  A second line follows: "It will also disappear from Explore, and its link will stop working for
  everyone but you."
- **Buttons**:
  - **Cancel** gets the initial focus.
  - **Make private** is the primary button. While busy it shows "Making private…", disabled.
- **Escape** and **Cancel** close the dialog, and focus returns to **Make private** on the page.
- **Outcomes**:
  - 200: close the dialog, show the status "This recipe is now private.", move focus to the
    status line.
  - 404: "This recipe no longer exists." with a link to My Recipes.
  - Network or 5xx error: the dialog stays open with the error message.

### Share (`ShareRecipe`, FR-011)

Two buttons in a group labelled "Share this recipe":

- **Copy link**, always shown. It copies the link with `navigator.clipboard.writeText` and shows
  "Link copied." in a polite status. If copying fails, it shows a read-only text input labelled
  "Recipe link", with its text selected, and the hint "Copy the link above."
- **Share…**, shown only when `navigator.share` exists. It opens the share sheet with the title and
  the link. A cancelled sheet shows nothing.

The share sheet never replaces Copy link, because desktop browsers on Windows also offer it
(FR-011). The link is `<origin>/recipes/<id>`.

### Public recipe view (`/recipes/:id`, new)

- **Heading**: the recipe name, then "by *username*" and "Published *date*".
- **Body**: the same facts, ingredients and steps markup as the owner view (shared `RecipeBody`).
  There are no Created / Last updated dates.
- **Actions**: the `ShareRecipe` controls only. There is no Edit, Delete or visibility control.
- **Links**: **Back to Explore**, which keeps the Explore query when the visitor came from
  Explore (navigation state).
- **Signed-out header**: as in `PublicLayout`. Log in returns here.

### No longer available (`/recipes/:id`, FR-020)

Shown when neither the owner nor the public endpoint finds the recipe:

- **Heading** "Recipe not available".
- **Text**: "This recipe isn't available. It may have been made private or deleted."
- **Links**: **Browse Explore**, plus **My Recipes** for a signed-in user.

## New and changed frontend modules

| Module | Purpose |
|---|---|
| `components/OpenLayout.tsx`, `components/PublicLayout.tsx` (+ CSS) | Frame for open routes (R11) |
| `components/AppNav.tsx` | + Explore |
| `auth/RequireAuth.tsx`, `auth/returnTo.ts` | `/` → `/explore` for signed-out visitors; `/explore` allowed |
| `features/explore/exploreApi.ts` | `GET /api/v1/public/recipes` (list and one) |
| `features/explore/ExplorePage.tsx`, `ExploreCard.tsx`, `exploreQuery.ts`, `useInfiniteScroll.ts` | Explore screen |
| `features/recipes/RecipePage.tsx` | `/recipes/:id`: chooses the owner view, the public view or not available (R10) |
| `features/recipes/RecipeBody.tsx` | Facts, ingredients and steps, extracted from `RecipeDetailsPage` |
| `features/recipes/PublicRecipeView.tsx`, `RecipeUnavailable.tsx` | Public view; not available |
| `features/recipes/VisibilitySection.tsx`, `MakePrivateDialog.tsx`, `ShareRecipe.tsx` | Owner controls and share |
| `features/recipes/recipesApi.ts` | + `visibility`, `publishedAt`, `setVisibility` |
| `features/recipes/RecipeCard.tsx` | + visibility label |
| `features/auth/LoginPage.tsx`, `RegistrationPage.tsx` | + Browse public recipes link |

## Error code → screen behaviour

| Code | Behaviour |
|---|---|
| `RECIPE_NOT_FOUND` | Public view: "no longer available". Visibility change: "This recipe no longer exists." |
| `VALIDATION_FAILED` | Explore with a hand-edited URL: the invalid parameter is reset to its default. A cursor error restarts from the first page |
| `NOT_AUTHENTICATED`, `CSRF_TOKEN_INVALID`, 5xx, unreachable | As in 002–004; the visibility stays as it was shown, and the owner can try again |
