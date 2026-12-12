# Contract: Screens

New and changed screens for public profiles. Warm Cookbook design, in-app messages only, mobile and
desktop widths, WCAG 2.2 AA (spec FR-018). Research references are to [research.md](../research.md).

## Routes

| Route | Layout | Access | Screen |
|---|---|---|---|
| `/cooks/:username` | `OpenLayout` | Everyone | Public profile (FR-NAV-03 screen 11) — **new** |
| `/profile` | `SignedInLayout` | Signed in (`RequireAuth`) | Personal profile (screen 12) — **new** |

`safeReturnTo` additionally allows `/profile` and `/cooks/<value matching the username rule>`
(R14).

## Public profile — `/cooks/:username`

Page title: "{username} — CookNote". Shows `ProfileView`:

1. **Header**: avatar (R9, `aria-hidden`), the username as the page's `h1` (as returned by the API,
   not as typed in the address), and the count: "0 published recipes", "1 published recipe",
   "{n} published recipes".
2. **Recipe list**: cards like Explore cards without the creator line (spec FR-005): name as the
   link to `/recipes/{id}` with state `{ fromProfile: username }`, classification badge in words,
   "Total {n} min" or "Total time not specified". Paging as Explore: automatic near the end on
   mobile widths plus an always-visible **Load more** button while `nextCursor` is set; new cards
   are announced politely ("{n} more recipes loaded").

States:

| State | What shows |
|---|---|
| Loading | Header and list placeholders with "Loading profile…" for assistive technology |
| Empty | Header with "0 published recipes" and "{username} hasn't published any recipes yet." |
| End of list | "You've reached the end." after the last page |
| Not found | Heading "Profile not found", "This profile doesn't exist or is no longer available.", link **Go to Explore**. Shown for a 404 on either request, and for a `:username` that breaks the username rule without calling the API |
| Error | Friendly message with **Try again**; already loaded cards stay |

## Personal profile — `/profile`

The same `ProfileView` for the signed-in user's current username (from the auth context), using the
public API, so it shows exactly what others see (spec FR-013). Below the header:

- link **Account settings** → `/account`;
- button **Log out** (shared `useLogOut`, same behaviour and failure message as on `/account`).

Empty state text for the owner: "You haven't published any recipes yet." Page title "Your profile —
CookNote". No private recipe or count of any kind appears.

## Creator links (changed)

`CreatorLink`: `by <a href="/cooks/{username}">{username}</a>`, accessible name
"{username}, view profile" (R12). Replaces the plain username in:

| Where | Before | After |
|---|---|---|
| `PublicRecipeView` | `by <strong>{username}</strong>` | `by` + `CreatorLink` |
| `ExploreCard` | `by {username}` | `by` + `CreatorLink` |
| `SavedCard` | `by {username}` | `by` + `CreatorLink` |

The recipe name stays the card's recipe link; the creator link is a separate control. Touch target at
least 44 CSS px.

## Ways back (changed)

When the recipe was opened from a profile (`state.fromProfile`):

- `PublicRecipeView` shows **Back to {username}'s profile** → `/cooks/{username}` instead of Back to
  Explore;
- `RecipeUnavailable` shows the same link.

Saved and Explore ways back are unchanged.

## Navigation (changed)

Signed-in `AppNav` order: **My Recipes**, **Explore**, **Saved**, **Add Recipe** (action),
**Profile** → `/profile` (replaces Account, same icon). Profile is marked current
(`aria-current="page"`) on `/profile`, `/account`, `/account/password` and `/account/delete`.
The signed-out navigation (`PublicLayout`) is unchanged.

`/account` keeps its content, including its own Log out; its address and behaviour are unchanged.
