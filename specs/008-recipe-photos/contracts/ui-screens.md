# Contract: Screens and Components for Recipe Photos

**Feature**: 008-recipe-photos | Warm Cookbook design, WCAG 2.2 AA (FR-022). No new routes. In-app
dialogs only; no browser alerts.

## Shared photo components (`frontend/src/components/photo/`)

### `PhotoPicker` (draft review and recipe details)

- A visible label, **"Finished-dish photo (optional)"**, and a hint linked with
  `aria-describedby`: **"JPEG, PNG or WebP, up to 5 MB."**
- A native file input with `accept="image/jpeg,image/png,image/webp"`, operated through a button
  styled as **Choose photo** that is keyboard reachable, has visible focus and a target of at least
  44 × 44 CSS px.
- On choice, checks the type and the size in the browser. When either fails, it shows the matching
  message from [photos-api.md](photos-api.md) and attaches nothing (spec US1 scenario 4).
- When a file is attached: a preview (object URL, revoked on change or unmount) with alt text
  "Preview of your photo", the file's size, and the actions **Choose a different photo** and
  **Remove photo**.
- Errors appear next to the picker and are announced through `role="alert"`; they are also listed in
  the form's existing error summary when Save fails because of the photo.

### `PhotoThumbnail` (every recipe card)

- A fixed 4:3 frame at the top of the card. With a photo: `<img src={thumbnailUrl} alt=""
  loading="lazy" decoding="async">` filling the frame with `object-fit: cover`. Without one: a
  Muted Sage (`#DDE7D9`) placeholder with a simple plate outline in Forest Green, `aria-hidden`.
- The image is decorative here because the card's link already names the recipe (spec US3
  scenario 4).
- If the image fails to load (for example the recipe was made private since the list loaded), the
  placeholder is shown instead. No error message on cards.

### `RecipePhotoImage` (recipe details and public view)

- `<img src={displayUrl} width={width} height={height} alt="Photo of {recipe name}">`, shown in
  full up to the content width, with height following the width, so space is reserved and the page
  does not jump while it loads.

## Draft review (`/submissions/:id/review`, `ReviewPage`)

- `PhotoPicker` sits below the recipe editor, above the Save button (FR-AI-16 step 7).
- **Save** with a photo attached sends one multipart request (contract `POST …/recipe`); without
  one, the JSON request as today.
- While saving: the button reads **"Saving…"**, Save and the photo actions are disabled, and a
  polite live region says **"Saving recipe and photo…"**.
- Photo rejected by the server: nothing is saved; the edits and the chosen file stay; the photo
  error shows at the picker, and focus moves to the error summary as for other save errors.
- Leaving the screen discards the chosen photo with the other unsaved edits (spec US1 scenario 7).

## Recipe details, owner view (`/recipes/:id`, `RecipeDetailsPage`)

New **`PhotoSection`** between the recipe heading and the recipe body:

| State | Shows |
|---|---|
| No photo | Placeholder frame, **Add photo** (opens the file chooser) and the format hint |
| Has photo | `RecipePhotoImage`, **Replace photo** and **Remove photo** |
| Uploading | Photo actions disabled; polite live region **"Uploading photo…"** |
| Upload rejected | The error message at the section (`role="alert"`); the current photo, if any, unchanged |
| Network or server failure | "Your photo could not be uploaded. Check your connection and try again." and **Try again**, which resends the same file |
| Removed | Polite status **"Photo removed."**, placeholder and **Add photo** |

- Choosing a file uploads it straight away (`PUT …/photo`); there is no separate confirm step.
- **Remove photo** opens **`RemovePhotoDialog`**: title "Remove this photo?", text "The photo will
  be deleted from this recipe everywhere it appears. This cannot be undone.", buttons **Remove
  photo** (primary, destructive style) and **Keep photo**. Focus is kept inside the dialog; Escape
  closes it; focus returns to the Remove photo button.
- A successful change updates the page's recipe (photo and "updated" time) without a full reload.
  An edit already open in another tab is unaffected.
- The recipe edit page (`/recipes/:id/edit`) has **no** photo controls (spec Clarifications).

## Cards

`PhotoThumbnail` is added to: `RecipeCard` (My Recipes), `ExploreCard` (Explore), `SavedCard`
(Saved) and the profile list cards in `ProfileView`. The rest of each card is unchanged. Cards keep
one shape with or without a photo.

## Public recipe view (`/recipes/:id`, `PublicRecipeView`)

Shows `RecipePhotoImage` below the heading and creator line when the recipe has a photo; nothing
(no placeholder) when it has none.

## Delete confirmations

The recipe delete dialog keeps its existing FR-REC-05 wording, which already mentions the photo
(spec FR-019). The account deletion warning is unchanged.
