# Contract: Screens and Routes

Warm Cookbook design tokens from `frontend/src/styles/tokens.css`. WCAG 2.2 AA
(NFR-A11Y-01). Every screen has one `<h1>`, a document title such as "Log in · CookNote", and
moves focus to the `<h1>` after navigation.

## Routes

| Path | Screen | Access | Redirect rule (FR-030) |
|---|---|---|---|
| `/` | Landing | signed-in | Anonymous → `/login?returnTo=/` |
| `/login` | Login | anonymous | Signed-in → `/` |
| `/register` | Registration | anonymous | Signed-in → `/` |
| `/account` | Account settings | signed-in | Anonymous → `/login?returnTo=/account` |
| `/account/password` | Change password | signed-in | as above |
| `/account/delete` | Delete account | signed-in | as above |
| `/status` | System status (001, moved from `/`) | anyone | — |
| anything else | Not found, with a link to `/` | anyone | — |

`returnTo` is honoured only if it is one of the routes above. Otherwise the user goes to `/`.

## Screens

| Screen | Content | Success outcome |
|---|---|---|
| **Login** | Username, password (show/hide), "Log in", link to Registration. Shows a notice from `?ended=1` ("Your session has ended. Please log in again.") or after a deletion ("Your account has been deleted.") | `returnTo` or `/` |
| **Registration** | **No-recovery notice placed above the fields** (FR-002): "CookNote has no password recovery. If you forget your password, your account cannot be recovered." Username (with rule hint), password and confirmation (show/hide each, rule hint "At least 8 characters"), "Create account", link to Login | `/` |
| **Landing** | "Signed in as **{username}**", link "Account settings", "Log out" button. Temporary until My Recipes | — |
| **Account settings** | Current username; field "New username" with a "Check availability" button whose result is announced in a polite live region; "Save username"; links to Change password and Delete account; back link to `/` | Inline confirmation "Username changed to {name}" |
| **Change password** | Current password, new password, confirmation (show/hide each); "Change password"; Cancel back to `/account` | Inline confirmation "Password changed. Other devices have been signed out." |
| **Delete account** | **Warning first** (FR-016): "Deleting your account is permanent and cannot be undone." Password field (show/hide); "Delete my account" (destructive style, not colour-only: a text label and an icon); Cancel back to `/account` | `/login` with the deletion notice |

## Shared components

- **`PasswordField`**: input `type="password"` by default (FR-012). It has a toggle button with
  the label "Show password" / "Hide password" and `aria-pressed`. Toggling keeps the value and
  the caret, and the button is at least 44×44 CSS px.
- **`TextField`**: visible `<label>`, optional hint, and an error linked through
  `aria-describedby` with `aria-invalid`.
- **`FormErrorSummary`**: on a failed submit it lists the field errors as links to the fields
  and receives focus (`role="alert"` is not used, to avoid double announcement).
- **Submit buttons**: disabled with a busy label while a request is in progress (FR-033).
- **Server errors**: ADR-0014 `detail` shown in an in-app message; never `window.alert`
  (§6.5). On a network failure, the inputs are kept and password fields cleared (spec edge
  case).

## Error code → screen behaviour

| Code | Behaviour |
|---|---|
| `VALIDATION_FAILED` | Each `errors[]` item shown on its field, plus the summary |
| `USERNAME_UNAVAILABLE` | "This username is not available." on the username field |
| `INVALID_CREDENTIALS` | Form-level message; password field cleared |
| `LOGIN_THROTTLED` | Form-level message "Too many attempts. Try again in N minutes." |
| `CURRENT_PASSWORD_INCORRECT` | Message on the current-password field |
| `NOT_AUTHENTICATED` (while signed in) | Signed-out state; go to `/login?ended=1&returnTo=…` |
| `CSRF_TOKEN_INVALID` | Refresh the token via `GET /api/v1/session`; message "Something went wrong. Please try again." No automatic resubmission |
| `ALREADY_AUTHENTICATED` | Should not occur, because signed-in users are redirected away from Registration. If it does, update the auth state and go to `/` |
| `ACCOUNT_CHANGED_CONCURRENTLY` | "Your account was changed elsewhere. Please try again." |
| 5xx / unreachable | Generic friendly message; inputs kept |
