# Contract: Screens and Routes

> **Superseded in part by feature 010** — see the
> [010 contract](../../010-guided-recipe-creation/contracts/ui-screens.md). The submission, pending-list and review screens are replaced by My Recipes’ In review group and `/in-review/:id`.

Extends the [002 screens contract](../../002-accounts-auth/contracts/ui-screens.md): same Warm
Cookbook tokens, one `<h1>` per screen, document title "… · CookNote", focus moved to the `<h1>`
after navigation, WCAG 2.2 AA (NFR-A11Y-01), in-app messages only (§6.5).

## Routes (all signed-in; anonymous → `/login?returnTo=…`)

| Path | Screen | Spec |
|---|---|---|
| `/` | Landing (changed): adds an **Add Recipe** primary button and a **Pending AI submissions** link | FR-030 |
| `/recipes/new` | Add Recipe | FR-001, FR-002 |
| `/submissions` | Pending AI submissions | FR-020 |
| `/submissions/:id` | Submission (progress, failure and retry, or saved confirmation) | FR-007, FR-014, FR-025 |
| `/submissions/:id/review` | AI-generated recipe review | FR-021, FR-022 |

The new paths are added to the `returnTo` allow-list (patterns with an ID are matched by shape).

## Screens

| Screen | Content | Outcome |
|---|---|---|
| **Add Recipe** | Heading "Add a recipe"; hint "Describe how you cook it, in your own words."; one large labelled textarea "Recipe description" (at least 12 rows) with a live character count "N / 10,000" announced politely only near the limit; **Analyse Recipe** primary button (busy label "Sending…", disabled while busy, FR-032) | 201 → `/submissions/:id`. Errors on the field; the typed text is always kept |
| **Submission** — `PENDING_ANALYSIS` / `PROCESSING` | Status line in words ("Waiting to be analysed…", "Analysing your recipe…") inside a polite live region, with a progress indicator that is not the only signal; the original text (read-only, collapsible); link to Pending AI submissions | Polls (research R13) |
| **Submission** — `ANALYSIS_READY` | "Your recipe draft is ready." (announced); **Review draft** primary button | → `/submissions/:id/review` |
| **Submission** — `FAILED` | "We couldn't analyse this recipe." plus, for `ANALYSER_UNAVAILABLE`, "The analyser was unavailable."; the original text in full with a **Copy text** button; **Retry Analysis** button, disabled during cooldown with the visible text "You can retry in N s" (updated each second; announced only at start and when it becomes available); "Retries used: N of M"; at the limit, no button and "This submission has reached its retry limit. Copy your text into a new recipe to try again." with a link to Add Recipe | Retry 202/200 → polling view |
| **Submission** — `SAVED` | "Recipe saved. Only you can see it." Links: **Add another recipe**, Pending AI submissions | — |
| **Pending AI submissions** | List of cards, newest first: status as text plus an icon (not colour alone), submitted time (relative, with the absolute time in a `<time>` element), text preview; each card links to `/submissions/:id` (ready ones say "Review draft"); **Load more** button when `hasMore`; empty state "No recipes waiting. Add a recipe to get started." with a link to Add Recipe. Polls while any item is `PENDING_ANALYSIS` or `PROCESSING` | — |
| **Review** | Original text (collapsible, read-only) for comparison. Fields: Name (text); Classification (radio group "Veg" / "Non-veg"); Ingredients (one row per ingredient with Name, Quantity, Unit; row buttons **Move up**, **Move down**, **Remove**, each with an accessible name such as "Move onions up"; **Add ingredient**); Steps (numbered list of textareas with the same row buttons; **Add step**); Preparation minutes and Cooking minutes (numeric text inputs, empty means "Not specified", hint says so); Servings (text); **Notes from the analysis** (editable list, with the hint "Notes help you review. They are not saved with the recipe."). **Save Recipe** primary button (busy "Saving…"); Cancel → `/submissions/:id` | 201 → `/submissions/:id` (saved confirmation). 400 → field errors and summary; 409 already saved → go to the saved confirmation |

If the review route is opened for a submission that is not `ANALYSIS_READY`, the screen goes to
`/submissions/:id`.

After a reorder or removal, focus moves to the moved row's same button, or to the next row (or
**Add …** button) after a removal, and a polite live region states what happened
("Onions moved to position 2.").

## New shared components

- **`TextAreaField`** (`components/forms`): like `TextField`, for multi-line input, with the
  optional character count.
- **`usePolling`** hook (`features/submissions`): backoff 1 s × 1.5 up to 10 s; stops on a
  final status; pauses while `document.hidden`; cleans up on unmount.
- **`RetryCountdown`**: seconds from `retry.availableInSeconds`, counted down locally; re-reads
  the submission at zero.

## Error code → screen behaviour

| Code | Behaviour |
|---|---|
| `VALIDATION_FAILED` | Each `errors[]` item shown on its field (paths such as `ingredients[2].name` map to that row's field), plus the summary |
| `SUBMISSION_NOT_FOUND` | Not-found message with a link to Pending AI submissions |
| `RETRY_NOT_YET_AVAILABLE` | Restart the countdown from `retryAfterSeconds` |
| `RETRY_LIMIT_REACHED` | Re-read the submission; the limit message is shown |
| `SUBMISSION_STATUS_CONFLICT` | Re-read the submission and show its current state |
| `SUBMISSION_ALREADY_SAVED` | Go to `/submissions/:id` (saved confirmation) |
| `NOT_AUTHENTICATED`, `CSRF_TOKEN_INVALID`, 5xx, unreachable | As in 002; the Add Recipe text and the review edits stay on screen |
