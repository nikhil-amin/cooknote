# Product

CookNote is a simple, mobile-first recipe notebook. You describe a recipe in your own words, AI
turns it into a structured private recipe, and you edit and publish it if you like. It should
feel like a personal cookbook, not a food blog or a social network.

## Who uses it

| Role | Can do |
|---|---|
| Visitor (signed out) | Browse and search public recipes and profiles |
| `USER` | Manage their own recipes, entries and saved recipes |
| `ADMIN` | See figures, list unfinished AI entries and retry failed ones; nothing else |

Registration always creates a `USER`. The first admin comes from a one-time bootstrap
(see README). There is no admin management or user promotion yet.

## What it does

- **Accounts.** Username and password only, no email and no password recovery. Usernames are
  3–30 letters, digits or underscores, unique ignoring case, with reserved names refused.
  Passwords are at least 8 characters and not on the common-password list. Logins are rate
  limited. Sessions end after 24 h idle or 14 days. Users can change username and password and
  delete their account, which removes everything they own.
- **Adding a recipe.** Title, ingredients and method in the user's own words (12,000 characters
  together at most), plus an optional photo. The text is kept as written. While waiting or failed,
  the owner can edit or delete it; a failed one can be retried after 60 s, up to 5 times. A
  successful analysis saves the recipe as private.
- **What AI produces.** Name, Veg or Non-veg, ingredients with the user's own quantities and units
  (informal Indian measures like "a pinch" or "lemon-sized tamarind" kept), numbered steps in the
  original order, prep and cook minutes, servings as free text. AI must never invent ingredients,
  quantities or times; a time is set only when the text states it, and marination or soaking is
  not prep time. Output is validated before saving.
- **AI limits.** A monthly budget (default US$5), 20 attempts per user per day, and 4,096 output
  tokens per call, all configurable. With no provider set up, entries wait.
- **My Recipes.** Search by name, filter Veg / Non-veg, sort by recently updated, newest, oldest or
  name. Edits use a version number, so a stale save is refused.
- **Photos.** One per recipe, JPEG, PNG or WebP up to 5 MB, checked by content and stored as two
  WebP files (1600 px and 400 px). It is exactly as private as its recipe.
- **Publishing.** Every recipe starts private. Public recipes appear in Explore (newest first,
  search and Veg / Non-veg filter, no sign-in needed) and on the cook's profile at
  `/cooks/<username>`.
- **Saved recipes.** Users can save other people's public recipes. A saved recipe is a live link,
  not a copy, and disappears if the recipe is made private or deleted.
- **Cooking from a recipe.** On a recipe's page, private or public, the cook can tick ingredients
  off as they gather them ("N of M ready") and have the steps read aloud by the browser's own
  speech synthesis, the step being read highlighted. No AI is involved and CookNote saves and
  sends nothing for either. Read aloud is hidden where the browser cannot speak.

## Rules that must always hold

1. Ownership uses the internal user ID, never the username.
2. Recipe links use stable IDs and survive a username change.
3. Recipes are private by default; only the owner changes that. AI never publishes.
4. Making a recipe private removes all bookmarks of it in the same transaction.
5. Deleting a recipe or account removes its data in one transaction; photo files go after commit.
   In production, hidden copies of photos are kept for 30 days, like database backups, then
   removed for good; only the site operator's own AWS account can reach them.
6. The original entry text is never changed or lost by analysis.
7. Every protected action is checked on the server, never only by hiding a button.
8. Nobody but the owner sees a private recipe, admins included. Logs hold no passwords, session
   IDs or recipe content.
9. The app runs locally for development (Docker for the database) and on AWS in production, with
   its database on Neon once feature 016 has switched the site's address (decisions 0020 and 0026). The only
   outside services are AWS, Neon and an AI provider the owner chooses to switch on.
10. Screens meet WCAG 2.2 AA and never show state by colour alone. There is no dark mode.

## Not in the MVP

Do not build these, even hidden or as unused tables or flags: manual structured recipe entry,
voice or image input, more than one photo, nutrition or calories, difficulty, ingredient search,
AI recommendations, collections, ratings, reviews, comments or likes, followers or messaging,
social feeds, recipe copying, a separate cooking mode, step-by-step screens or timers (the
ingredient checklist and Read aloud above are the only cooking helpers), categories beyond
Veg / Non-veg, multiple languages, profile pictures, notifications, reporting or moderation,
analytics dashboards, email password recovery, dark mode, payments.
