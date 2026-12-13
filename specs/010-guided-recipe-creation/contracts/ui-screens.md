# Contract: Screens and Routes (feature 010)

This contract supersedes the Add Recipe, Submission, Pending AI submissions and Review rows of
`specs/003-ai-recipe-creation/contracts/ui-screens.md`, and adds to the My Recipes screen of
`specs/004-recipe-management/contracts/ui-screens.md`. Every screen uses `SignedInLayout`, the Warm
Cookbook design, in-app dialogs only, and the NFR-A11Y-01 rules (labels, visible focus, 44–48 px
targets, status in words).

## Routes

| Path | Screen | Spec |
|---|---|---|
| `/recipes/new` | Add Recipe (new form) | FR-001–FR-005 |
| `/in-review/:id` | Recipe in review: the same form, prefilled | FR-012–FR-014, FR-024 |
| `/` | My Recipes: adds the In review group and the visibility switch | FR-010, FR-011, FR-017 |
| `/submissions` | Redirect (replace) → `/` | FR-018 |
| `/submissions/:id`, `/submissions/:id/review` | Redirect (replace) → `/in-review/:id` | FR-018 |

The main navigation is unchanged: the **Add Recipe** action stays (FR-NAV-01).

## Shared component `RecipeEntryForm` (`features/submissions`)

| Part | Detail |
|---|---|
| **Title** | Text input, label "Title", `maxLength` 200, required |
| **Ingredients** | Textarea (8 rows), label "Ingredients", hint "One ingredient per line, in your own words, for example '2 onions' or 'a little oil'.", required |
| **Method** | Textarea (12 rows), label "Method", hint "How you cook it, in your own words.", required |
| **Photo** | The existing `PhotoPicker`: optional "Add a photo of the finished dish". On the in-review page it can replace the photo or remove it |
| Errors | Required fields are checked in the browser before sending, and each message names its field ("Add a title."). Server `errors[]` items are shown on their fields; photo errors on the picker. A summary list at the top receives focus |
| Busy | The primary button is disabled, with a busy label, while sending (FR-005) |
| Read-only mode | All inputs `readOnly`; the photo picker is hidden; the existing photo is shown |

## Add Recipe (`/recipes/new`)

Heading "Add a recipe" and the intro "Write it the way you cook it. Our AI turns it into a tidy
recipe in the background." Then `RecipeEntryForm`, and the primary button **Add recipe** (busy
label "Adding…").

- On 201: go to `/` with the flash notice "Recipe added. It will appear in My Recipes, private,
  once the AI has reviewed it." (FR-004).
- On an error: everything typed, and the chosen photo, stays on screen.

## Recipe in review (`/in-review/:id`)

Heading: the entry's title, or "Recipe in review" for legacy entries. A status line in words, in a
polite live region:

| State | Status line | Actions |
|---|---|---|
| `PENDING_ANALYSIS` (editable) | "Waiting for the AI review. You can still make changes." | **Save changes** (primary), **Delete** |
| `PROCESSING` (`lockReason: ANALYSING`) | "The AI is reviewing your recipe. You can edit it once it is saved." | None. The form is read-only |
| `FAILED`, retries left | "The AI review failed." (+ "The analyser was unavailable." for `ANALYSER_UNAVAILABLE`). "Fix your recipe and save it, or try again." | **Save changes** (primary), **Retry** with the existing `RetryCountdown` and "Retries used: N of M", **Delete** |
| `FAILED`, `lockReason: RETRY_LIMIT_REACHED` | "This recipe has reached its retry limit. You can delete it and add it again." | **Delete** only. The form is read-only |
| `SAVED` | — | Replace the URL with `/recipes/{recipeId}` |

- **Polling**: the page polls while the entry is `PENDING_ANALYSIS` or `PROCESSING`. When it
  becomes `PROCESSING` while the owner is typing, the form turns read-only and the status line
  announces the change. Unsaved typing is lost; the message says so.
- **Save changes** sends `PUT` with `version`. On 200: stay on the page, with "Changes saved."
  announced.
  - 409 `SUBMISSION_VERSION_CONFLICT`: "This recipe was changed somewhere else." and a **Reload**
    button.
  - 409 `SUBMISSION_LOCKED`: switch to read-only.
  - 409 `SUBMISSION_ALREADY_SAVED`: go to the recipe.
- **Delete** opens `DeleteEntryDialog`:

  > Delete this recipe? Your text and photo will be permanently deleted. This cannot be undone.

  Its buttons are **Delete** (destructive) and **Cancel**. On 204: go to `/` with the flash notice
  "Recipe deleted." On 409: re-read the entry and show its state.
- **Not found** (404): the existing not-found view, with a link to My Recipes.

## My Recipes (`/`, changes)

- **In review group**: shown above the controls when the owner has unfinished entries and no search
  or Veg/Non-veg filter is active. It has the heading "In review (N)", followed by `EntryCard`s.
  Each card shows the thumbnail or a placeholder, the title, and a status chip in words, "In review"
  or "Needs attention", with an icon (never colour alone). Each card is a link to `/in-review/:id`.
  More than 20 entries add **Show more**.
- **Polling**: as research R11 describes; a finished entry's card disappears, and its recipe card
  appears in the list.
- **Recipe cards**: they gain `VisibilitySwitch`, a button that reads "Private" or "Public", with
  the accessible name "Private: {recipe name}" or "Public: {recipe name}". The name starts with the
  visible word (WCAG 2.5.3); it has no `aria-pressed`, which would contradict a changing name.
  - Turning a recipe Public calls the API at once.
  - Turning it Private opens the existing `MakePrivateDialog`.
  - On failure, the card shows the real value and an inline error.
  - The switch sits outside the card's link, so it never opens the recipe.
- **Empty state**: with entries but no recipes, only the In review group shows.

## Error code → screen behaviour (changes)

| Code | Behaviour |
|---|---|
| `SUBMISSION_LOCKED` | Re-read the entry; read-only view |
| `SUBMISSION_VERSION_CONFLICT` | Conflict message with **Reload**; the typed text stays until the owner reloads |
| `RETRY_LIMIT_REACHED` | Re-read; the limit view |
| `SUBMISSION_ALREADY_SAVED` | Go to `/recipes/{recipeId}` |
| `PHOTO_*` | The message on the photo picker; the texts stay |

## Removed

The screens Pending AI submissions (`SubmissionsPage`), Submission (`SubmissionPage`) and Review
(`ReviewPage`), and the `NotesEditor` component.
