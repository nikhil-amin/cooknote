# UI Contract: Screens

The per-screen layout for phone (390 px reference, 320 px minimum) and desktop (1280 px). Every
screen keeps its current route, content, actions, copy and behaviour (spec FR-022). The components
are those in [design-system.md](design-system.md). "Primary" is the action the accessibility test
already looks for.

Where this table names a structure (radio tiles, table, rows, tabs), it describes how the existing
element is presented. Elements, roles and DOM order of interactive controls stay as they are today:
the classification control is already a radio `fieldset`, the admin list is already a `table`, and
the admin status filter is already a list of tabs. Layout changes use CSS (grid, order of visual
columns) and do not reorder controls against the reading and focus order.

| Route | Screen | Phone layout | Desktop layout |
|---|---|---|---|
| `/` | **My Recipes** (lead) | Wordmark; 34 px title + count line; search field + sort button; chips All/Veg/Non-veg; *In review* section of packets (when any); section heading + 2-column packet grid; "Load more" quiet button; tab bar | Same order in a 72 rem frame; the search and chips on one row; In review packets in a row; a 3–4 column grid |
| `/recipes/new` | **Add Recipe** | Title "Add recipe" + one-line explainer; Title field; Ingredients (5 rows); Method (8 rows); photo picker (4:3 preview); a full-width **Add recipe** primary button at the end of the form | A 40 rem centred form; the button auto width, right-aligned |
| `/in-review/:id` | **Recipe in review** | StateBadge banner (In review / Needs attention with the failure text and retry countdown); the same form as Add Recipe, prefilled or read-only as today; Retry, Save changes, and Delete apart | Same, 40 rem |
| `/recipes/:id` (owner) | **Recipe details** | A 4:3 photo (≤ 50svh) with a "Change photo" control below it; FoodMark + title; StateBadge (Private/Public) + visibility switch; InfoStrip Prep/Cook/Total/Serves; *Ingredients* list (hairline rows, quantity in bold); *Method* numbered steps (forest numerals in label face); Created/Updated/Published meta; actions Edit (secondary), Share, Delete (destructive, apart) | Two columns ≥ 64 rem: left = photo, strip, ingredients (sticky); right = title, visibility, method, meta, actions |
| `/recipes/:id` (public) | **Public recipe** | As owner details without owner controls; "By *username*" link; Save control | As owner layout |
| `/recipes/:id/edit` | **Edit recipe** | 40 rem form: name, classification (two large radio tiles with FoodMark), durations and servings in a 2- or 3-column row, ingredient rows (quantity / unit / name with a remove icon button), step rows (numbered), add-row quiet buttons; Save primary, Cancel quiet | Same, centred |
| `/explore` | **Explore** | Title; search; chips; packet grid (strip: Total, By); infinite scroll + visible "Load more" (FR-EXP-07); no-results EmptyState with "Clear search" | 3–4 column grid |
| `/saved` | **Saved** | Title + count; packet grid (strip: Total, By) with the Unsave control in the footer; EmptyState linking to Explore | Grid |
| `/profile` | **Your profile** | Username as title; published-recipe count; packet grid of public recipes; *Account settings* and *Log out* as a grouped list (Apple-style rows with chevrons) | Same in the frame; the settings list at most 40 rem |
| `/cooks/:username` | **Cook profile** | Username title; count; packet grid; EmptyState when none; PROFILE_NOT_FOUND EmptyState | Grid |
| `/account` | **Account settings** | Grouped sections: Username form; links to Change password and Delete account as rows | 40 rem |
| `/account/password` | **Change password** | Form: current, new, confirm (show/hide) | 40 rem |
| `/account/delete` | **Delete account** | A danger notice with the irreversible-action warning (existing text); password field; a destructive "Delete my account" button on its own row | 40 rem |
| `/login` | **Log in** | Wordmark + tagline "Your recipes, your way."; a card holding username, password and **Log in**; a link to Create account | A centred 26 rem card on ivory |
| `/register` | **Create account** | As Log in, with the no-recovery notice (FR-AUTH-02) as an info notice | Same |
| `/admin` | **Admin dashboard** | Stat tiles (label caps over a 34 px number) in a 2-column grid; links to the submission list | A 4-column tile row; the recent list below |
| `/admin/submissions` | **Admin submissions** | Status filter chips; rows as compact cards (status badge, owner, times); Load more | Table with aligned columns (status, owner, created, attempts), a sticky header |
| `/admin/submissions/:id` | **Admin submission** | Status badge; original text in a read-only paper block; failure details; attempt history as a timeline list; Retry primary | Two columns: text left, status, history and actions right |
| `/admin/password` | **Admin password** | Change-password form | 40 rem |
| `/status` | **Status** | Wordmark, tagline, status rows with StateBadge-style indicators | Centred 40 rem |
| `*` | **Not found** | EmptyState with a link home | Same |

All dialogs follow design-system §3 *Dialogs*. Every list screen has a loading skeleton, an empty
state and an error state per design-system §3.
