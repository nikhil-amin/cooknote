# Contract: Admin UI Screens

**Feature**: [../spec.md](../spec.md) | **Research**: [../research.md](../research.md) (R4, R16)

Warm Cookbook design tokens (`styles/tokens.css`), WCAG 2.2 AA (FR-021), no browser alerts
(FR-017). Code in `frontend/src/features/admin/`.

## Routes

| Route | Screen | Guard |
|---|---|---|
| `/admin` | Admin dashboard (FR-NAV-03 #17) | `RequireAdmin` |
| `/admin/submissions?status=FAILED` | AI analysis management list (#18) | `RequireAdmin` |
| `/admin/submissions/:id` | Submission details and retry (#18) | `RequireAdmin` |
| `/admin/password` | Change password (shared form) | `RequireAdmin` |
| `/login` | Sign in (#1 and #16, OD-10) | `RequireAnonymous` |

`safeReturnTo` additionally accepts `/admin`, `/admin/password`, `/admin/submissions` (with its
`status` query) and `/admin/submissions/{uuid}`.

## Guards and redirects

| Who | Opens | Result |
|---|---|---|
| Anonymous | `/admin/*` | `/login?returnTo=<path>` |
| `USER` | `/admin/*` | **No access** screen: heading "You don't have access to this page", text, link "Go to My Recipes". Inside the user layout |
| `ADMIN` | Any user route (`/`, `/saved`, `/profile`, `/recipes/new`, `/recipes/:id/edit`, `/submissions*`, `/account*`) | Redirect to `/admin` |
| `ADMIN` | `/login`, `/register` | Redirect to `/admin` |
| `ADMIN` | `/explore`, `/recipes/:id`, `/cooks/:username` | Public layout with "Admin area" and "Log out" in place of Sign in / Register; no save control; owner controls never shown |
| `ADMIN` signs in | — | `returnTo` if it is an admin route, else `/admin` |
| `USER` signs in with an admin `returnTo` | — | That route, which shows No access |
| Session ends in the admin area | — | `/login?ended=1&returnTo=<admin path>` (existing behaviour) |

## `AdminLayout`

- Skip link to main content (existing `skipToContent`).
- Header: "CookNote admin" and the administrator's username.
- Navigation (`<nav aria-label="Admin">`): Dashboard (`/admin`), AI analysis
  (`/admin/submissions?status=FAILED`), Change password (`/admin/password`), Log out (button, uses
  `useLogOut`). The current item has `aria-current="page"`.
- Functional and plain: no recipe imagery; same colours, type and focus styles as the app.
- Page titles via `usePageTitle`: "Admin dashboard", "AI analysis – Failed", "Submission details",
  "Change password".

## Admin dashboard (`/admin`)

- Heading "Dashboard".
- Four figures in a description list (`<dl>`): Total users, Total recipes, Pending submissions,
  Failed submissions. Each figure is plain text with its label (no colour coding).
- The Pending label says what it counts: "Pending submissions (waiting or in progress)", because
  it adds two statuses (FR-010).
- Pending and Failed figures are links. Pending → `/admin/submissions?status=PENDING_ANALYSIS`
  (the Waiting list; In progress is the next status link there), with link text "View waiting
  and in-progress submissions"; Failed → `?status=FAILED`, link text "View failed submissions".
- **Refresh** button reloads the figures; a polite live region announces "Figures updated".
- Loading: "Loading figures…". Error: "We couldn't load the figures." + **Try again**. Never
  partial numbers.

## AI analysis list (`/admin/submissions?status=…`)

- Heading "AI analysis".
- Status choice as four links styled as tabs (`aria-current` on the active one): Waiting (`PENDING_ANALYSIS`),
  In progress (`PROCESSING`), Failed (`FAILED`), Ready for review (`ANALYSIS_READY`). Default and
  invalid values → Failed. No "Saved" option.
- Table with caption "Failed submissions" (per status), columns: Submitted text (preview; link to
  details), Owner, Submitted, Last change, Attempts. Times as local date and time.
- **Load more** button while `nextCursor` is present; moves focus to the first new row.
- Empty state per status, e.g. "No failed submissions right now."
- Error state with **Try again**.

## Submission details (`/admin/submissions/:id`)

- Heading "Submission details"; back link "Back to AI analysis" (keeps the status).
- Summary list: Status (text label), Owner, Submitted, Last change.
- "Original text": the full text in a preserved-whitespace block, rendered as text only.
- "Attempts": table with columns #, Triggered by ("Submission", "Owner retry", "Automatic
  recovery", "Admin retry by kitchen_ops"), Started, Ended ("—" while in progress), Outcome
  ("Succeeded", "Failed", "Interrupted", "In progress"), Failure (category label and the detail
  text; "—" when none).
- **Retry analysis** button only when the status is Failed. While sending: disabled with
  "Retrying…". Results announced in a live region and shown inline:
  - 202: "Analysis queued again." The page then polls (existing `usePolling`) the unaudited
    `GET …/{id}/status` while the status is Waiting or In progress, stopping on Failed or Ready,
    and reloads the audited details only when the status or its time has changed.
  - 200: "This submission is already being analysed."
  - 409: "This submission is no longer failed. It is now <status>." and the page refreshes.
  - 404: replaces the page with the not-found state.
  - 429: "Too many retries. Try again in N seconds."
- Ready for review: text "The owner can now review the draft." No draft is shown, no other action.
- Not found (404, including saved submissions): heading "This submission no longer exists", link
  back to the list.

## Change password (`/admin/password`)

The existing `ChangePasswordPage` form, rendered in `AdminLayout`; its back link and success
destination are `/admin` (prop), otherwise unchanged (FR-008).

## No access

`NoAccessPage`, shown in the user layout for a signed-in `USER` at any `/admin` address. No admin
data is requested.
