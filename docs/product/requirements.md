# CookNote — Product Requirements (MVP)

**Product:** CookNote
**Tagline:** Your recipes, your way.
**Document status:** Approved baseline — 2026-12-06; amended 2026-12-10 (OD-03, OD-04, OD-05, OD-06, OD-07, OD-09 resolved); amended 2026-12-13 (OD-08, OD-10 resolved); amended 2026-12-13 (guided recipe creation, feature 010); amended 2026-12-13 (OD-01 resolved, live AI analyzer, feature 012); amended 2026-12-14 (any language model, feature 013); amended 2026-12-14 (fake analyzer removed, feature 014)
**Owner:** Project owner (approval required for any change to this document)

---

## 0. About this document

This document is the single source of truth for **what** CookNote does in the MVP:
product scope, functional requirements, business rules, non-functional requirements
and exclusions.

It does **not** prescribe how CookNote is built. Engineering rules and technology
choices live elsewhere:

| Concern | Location |
|---|---|
| Permanent engineering principles | [`.specify/memory/constitution.md`](../../.specify/memory/constitution.md) |
| Architecture and technology decisions | [`docs/adr/`](../adr/README.md) |
| Repository working instructions | `CLAUDE.md` (repository root) |
| Individual implementation features | `specs/###-feature-name/` (Spec Kit) |

When a Spec Kit specification conflicts with this document, this document wins until
it is amended. Requirement IDs (for example `FR-AUTH-01`) are stable and should be
referenced from feature specifications.

This document supersedes `.github/COOKNOTE_COPILOT_INSTRUCTIONS.md`. Deployment,
hosting and DNS guidance from that document has been removed from MVP scope (see §12).

---

## 1. Product vision

CookNote is a simple digital recipe notebook. Users describe how they cook in natural
language; AI turns the description into a structured recipe that is saved privately and
that the user can then edit and publish.

Users can:

- Write down recipes they cook using natural language.
- Use AI to convert descriptions into structured recipes.
- Edit AI-generated recipes.
- Save recipes privately.
- Publish recipes publicly.
- Discover recipes shared by other users.
- Bookmark public recipes.
- Maintain a personal recipe collection.

CookNote should feel like a personal digital cookbook, not a food-blog platform or a
social network.

**Product philosophy:** simple, minimalistic, mobile-first, easy to use, AI-assisted,
privacy-conscious and focused on recipes.

---

## 2. Users and roles

| Role | Description |
|---|---|
| Anonymous visitor | Not logged in. Can browse public recipes and public profiles only. |
| `USER` | Registered account. Manages own recipes, submissions and bookmarks. |
| `ADMIN` | Operator. Monitors and retries AI analysis; views basic statistics. |

- Normal registration always creates a `USER` account.
- Public users can never register as administrators.
- The first `ADMIN` account is provisioned through a controlled local bootstrap
  process (see [ADR-0012](../adr/0012-first-admin-bootstrap.md)).
- Additional administrator creation and user promotion are future features.

---

## 3. Functional requirements

### 3.1 Accounts and authentication

Username and password authentication only. No email address is collected.

**Registration**

- **FR-AUTH-01** Registration requires username, password and password confirmation.
- **FR-AUTH-02** Registration clearly states that there is no password recovery in the MVP.

**Username rules**

- **FR-AUTH-03** Usernames are 3–30 characters: letters, numbers and underscores; no spaces.
- **FR-AUTH-04** Usernames are unique case-insensitively.
- **FR-AUTH-05** Reserved names are rejected, including at least `admin`, `api`,
  `support`, `root` and `cooknote`.
- **FR-AUTH-06** Users can change their username. Availability is validated before the
  change is applied.
- **FR-AUTH-07** The username is also the public display name. There is no separate
  display-name field.

**Password rules**

- **FR-AUTH-08** Passwords are at least 8 characters, with no mandatory character-class
  composition rules.
- **FR-AUTH-09** Common weak passwords are rejected.
- **FR-AUTH-10** Password fields offer show/hide.
- **FR-AUTH-11** Logged-in users can change their password.

**Sessions**

- **FR-AUTH-12** Users can log in and log out.
- **FR-AUTH-13** Login attempts are rate-limited and protected against brute force.
- **FR-AUTH-14** Password change, account deletion and logout invalidate the affected
  sessions.

**Account deletion**

- **FR-AUTH-15** Users can permanently delete their account after re-entering their password.
- **FR-AUTH-16** Before deletion the user sees a clear warning that it cannot be undone.
- **FR-AUTH-17** Account deletion permanently removes the account, all of the user's
  recipes (private and public), their photos, their submissions, their bookmarks, all
  other users' bookmarks referencing their recipes, and their public profile; it
  invalidates all of the user's active sessions (see BR-06).

### 3.2 AI-powered recipe creation

AI is the only way to create a structured recipe. There is no manual structured-recipe
creation workflow.

**Input**

- **FR-AI-01** Recipe creation uses three required free-text fields written in the user's
  own words, **Title**, **Ingredients** and **Method**, plus an optional finished-dish photo.
  Users describe how they cook naturally; the fields are not a structured template.
  *(Amended 2026-12-13, feature 010; previously one large free-text field.)*

  > Example: *I take two onions and three tomatoes, chop them finely. Heat some oil,
  > add mustard seeds and curry leaves. Then add onions and cook until golden. Add
  > tomatoes, turmeric, chilli powder and salt. Cook until soft. Add paneer and cook
  > for five more minutes.*

- **FR-AI-02** The submitted text is stored as an independent record, separate from any
  AI-generated output. It is never overwritten by analysis or retries. Only its owner can
  change it, and only while it is waiting for analysis or has failed (BR-07).
  *(Amended 2026-12-13, feature 010.)*

**Generated structure**

- **FR-AI-03** Analysis produces a structured result containing:
  1. Recipe name.
  2. Classification: Veg or Non-veg (only these two).
  3. Ingredients, each with quantity and unit as expressed by the user.
  4. Numbered cooking instructions in original sequence.
  5. Preparation duration in minutes, or unspecified.
  6. Cooking duration in minutes, or unspecified.
  7. Servings, if mentioned.

  *(Amended 2026-12-13, feature 010: item 8, notes on ambiguous information, removed.)*

**Measurements**

- **FR-AI-04** Indian-friendly and informal measurements are supported and preserved,
  including: kg, g, litre, ml, tbsp, tsp, cup, glass, piece, cloves, pinch, as required,
  a little, handful, half a coconut, lemon-sized tamarind, medium onion.
- **FR-AI-05** Measurements are not forced into standardized numeric values; the user's
  original terminology is preserved.

**Accuracy rules** (apply to every analyzer implementation)

- **FR-AI-06** Never invent ingredients.
- **FR-AI-07** Never invent quantities. Preserve vague quantities such as "a little" and
  "as required".
- **FR-AI-08** Never invent durations. A duration is populated only when the text
  explicitly states it; otherwise it is unspecified (see BR-09).
- **FR-AI-09** Marination, soaking or resting time is not treated as active preparation time.
- **FR-AI-10** Preserve original cooking techniques and the sequence of preparation and
  cooking.
- **FR-AI-11** Simplify language without changing meaning.
- **FR-AI-12** ~~Highlight ambiguous information in the draft.~~ *Removed 2026-12-13
  (feature 010): the finished recipe is shown as is and the owner edits it if needed.*
- **FR-AI-13** Missing optional fields never block saving.

**Output validation**

- **FR-AI-14** Analyzer output is never trusted blindly. It is validated against a strict
  schema and against business rules (allowed classification values, non-negative
  durations, non-empty name and instructions, size limits) before a recipe is saved.
- **FR-AI-15** The system handles invalid output, missing fields, unexpected formats,
  provider errors, timeouts, rate limits, empty and partial responses. Each results in a
  `FAILED` submission with recorded failure information, never in lost user text.

**Review workflow**

- **FR-AI-16** The workflow is *(amended 2026-12-13, feature 010)*:
  1. User enters Title, Ingredients and Method, and optionally adds one finished-dish photo.
  2. User clicks **Add recipe** and is told the recipe will appear in My Recipes, private,
     after the AI review. The user does not wait.
  3. The submission is stored and queued for analysis.
  4. Analysis runs asynchronously. Meanwhile the entry is shown in My Recipes; while it is
     waiting or has failed, the user can edit or delete it, but not while analysis runs.
  5. On success the structured recipe is saved automatically as private.
  6. The user edits the recipe like any other, and publishes it if they wish.
- **FR-AI-17** AI never publishes a recipe. A successful analysis saves the recipe as private
  for its owner; making it public is always the owner's own action.
  *(Amended 2026-12-13, feature 010; previously AI never saved a recipe either.)*
- **FR-AI-18** Optional follow-up clarification of the description may be offered before
  saving. *(Deferred by OD-06 on 2026-12-10; not part of the MVP AI recipe creation feature.)*

**AI provider**

- **FR-AI-19** Recipes are analysed only by a live analyzer that the owner configures with a
  supported provider and model ([ADR-0018](../adr/0018-provider-agnostic-ai-analysis.md)). Without
  one, entries are kept and wait for analysis. Automated tests use simulated provider servers only,
  never a live provider. *(Amended 2026-12-14, feature 014; previously a deterministic fake analyzer
  was the default. See [ADR-0019](../adr/0019-remove-fake-analyzer.md).)*
- **FR-AI-20** When the live analyzer is on, the recipe entry form names the configured provider
  that receives the title, ingredients and method. For a model on the owner's own machine it says
  that the text is analysed on this server and not sent to an outside service. In both cases it
  says that the photo and account details are not sent. When no analyzer is configured, the form
  says that the recipe is saved and will be analysed once AI analysis is set up. *(Added
  2026-12-13, feature 012; amended 2026-12-14, features 013 and 014.)*
- **FR-AI-21** The title, ingredients and method of an entry together hold at most a
  configurable number of characters (default 12,000). *(Added 2026-12-13, feature 012.)*
- **FR-AI-22** Each user has a configurable maximum number of analysis attempts in any
  24 hours (default 20), retries included. When it is reached, a new or changed entry is
  still saved and shows as needing attention with the time the user can retry.
  *(Added 2026-12-13, feature 012.)*
- **FR-AI-23** The app has a configurable monthly budget for estimated AI spending (default
  US$5). When it is used up, no further analyses are sent until the next calendar month
  (UTC) or until the budget is raised. *(Added 2026-12-13, feature 012.)*
- **FR-AI-24** Every analysis attempt that reaches an analyzer records which model and prompt
  version it used, its input and output token counts and its estimated cost. Attempts stopped
  by a usage limit before reaching an analyzer cost nothing and count toward no limit. These
  are numbers and identifiers only, never recipe text or AI output. *(Added 2026-12-13, feature 012.)*
- **FR-AI-25** An accuracy evaluation against the live model exists, can be run against any
  configured provider and model, is run only by the owner and is never part of the normal test
  run. A provider and model are switched on only when 100% of examples pass validation, none
  contains an invented ingredient, quantity or duration, and every other check passes in at least
  90% of examples. *(Added 2026-12-13, feature 012; amended 2026-12-14, feature 013.)*
- **FR-AI-26** The live provider, model, address and key are chosen in `.env`. Every other AI
  setting is optional. Anthropic and OpenAI-compatible services need no other change; any other
  provider that Spring AI supports needs at most its starter in `pom.xml`, never a code change.
  *(Added 2026-12-14, feature 013.)*
- **FR-AI-27** With no analyzer configured, the app starts, accepts entries and keeps them waiting
  for analysis, makes no analysis attempt, and refuses retries with a message that analysis is not
  set up. Analysis of waiting entries starts after the owner configures an analyzer and restarts.
  *(Added 2026-12-14, feature 014.)*

### 3.3 Submission lifecycle and retries

- **FR-SUB-01** Each submission has a status from a defined state model:

  | Status | Meaning |
  |---|---|
  | `PENDING_ANALYSIS` | Stored and waiting for analysis. |
  | `PROCESSING` | Analysis in progress. |
  | `FAILED` | Analysis failed; original text retained; retry possible. |
  | `SAVED` | Analysis succeeded and the private recipe was saved. |

  *(Amended 2026-12-13, feature 010: `ANALYSIS_READY` removed.)*

  Allowed transitions are defined in [ADR-0007](../adr/0007-async-ai-processing.md).

- **FR-SUB-02** Users see their pending, processing and failed submissions in My Recipes.
- **FR-SUB-03** For a failed submission the user sees their text, that analysis failed, and
  a **Retry** action. *(FR-SUB-02 and FR-SUB-03 amended 2026-12-13, feature 010.)*
- **FR-SUB-04** User retries are subject to a configurable cooldown; the UI shows when
  retry becomes available.
- **FR-SUB-05** Both the owner and administrators can retry a failed submission.
- **FR-SUB-06** Retries are idempotent; simultaneous retries of the same submission
  result in at most one analysis.
- **FR-SUB-07** Every attempt is tracked (who triggered it, when, outcome, failure details).
- **FR-SUB-08** An admin retry never publishes a recipe. If it succeeds, the owner's recipe
  is saved privately, as for any successful analysis. *(Amended 2026-12-13, feature 010.)*
- **FR-SUB-09** The owner can delete a submission that is waiting for analysis or has
  failed, after an in-app confirmation; its text, attempts and photo are removed.
  *(Added 2026-12-13, feature 010.)*

### 3.4 Recipe management

- **FR-REC-01** Users can list their own recipes, open details, edit, and permanently
  delete them.
- **FR-REC-02** Users can search their recipes by name, filter by Veg / Non-veg, and sort.
- **FR-REC-03** Only the owner can edit a recipe. Owners can edit at any time, including
  public recipes; changes are visible immediately to everyone with access.
- **FR-REC-04** Total time is shown when both preparation and cooking durations are
  specified. Unspecified durations are shown as "Not specified".
- **FR-REC-05** Before deletion the user sees a confirmation stating that the recipe will
  be permanently deleted, disappear from Explore, be removed from all Saved collections,
  have its photo deleted, and that this cannot be undone.

### 3.5 Recipe photos

- **FR-PHO-01** Each recipe has at most one optional finished-dish photo, uploaded
  separately from the AI input.
- **FR-PHO-02** Limits: maximum 5 MB; JPEG, PNG or WebP.
- **FR-PHO-03** Both file content and declared MIME type are validated on the server;
  invalid, oversized or corrupted files are rejected.
- **FR-PHO-04** Users can add a photo on the Add Recipe form or while the submission is
  waiting or failed, and add, replace or remove it on the recipe later.
  *(Amended 2026-12-13, feature 010.)*
- **FR-PHO-05** Optimized thumbnails are generated for recipe cards.
- **FR-PHO-06** Photos are deleted when their recipe is deleted.

### 3.6 Privacy and publishing

- **FR-PUB-01** Every recipe is `PRIVATE` by default.
- **FR-PUB-02** Owners can switch their recipes between `PRIVATE` and `PUBLIC`.
- **FR-PUB-03** A public recipe appears in Explore and on the owner's public profile.
- **FR-PUB-04** Anyone, without login, can browse, search, filter and view public
  recipes, share public recipe links, and view the creator's public profile.
- **FR-PUB-05** Making a public recipe private requires confirmation with the wording:
  > Making this recipe private will remove it from the Saved collections of everyone
  > who bookmarked it.
- **FR-PUB-06** Once private, the recipe is inaccessible to everyone except its owner:
  removed from Explore and the profile, its shared URL no longer resolves for others, and
  all bookmarks referencing it are removed (see BR-04).

### 3.7 Explore (public discovery)

- **FR-EXP-01** Browse public recipes.
- **FR-EXP-02** Search by recipe name: case-insensitive, partial match, debounced input.
- **FR-EXP-03** Filter by Veg / Non-veg.
- **FR-EXP-04** Sort by most recently published.
- **FR-EXP-05** Filtering and pagination are server-side; the client never loads the full
  recipe set.
- **FR-EXP-06** Clear empty-results state.
- **FR-EXP-07** Infinite scrolling on mobile where it helps, with an accessible fallback.
- **FR-EXP-08** Open recipe details, visit creator profiles, share recipe links.

### 3.8 Saved recipes (bookmarks)

- **FR-BMK-01** Authenticated users can bookmark public recipes owned by other users.
- **FR-BMK-02** A bookmark is a live reference to the original recipe, never a copy.

  | Event | Behaviour |
  |---|---|
  | User bookmarks a recipe | Reference to original recipe saved |
  | Creator edits recipe | Updated recipe appears in Saved |
  | Creator makes recipe private | All bookmarks to it removed |
  | Creator deletes recipe | All bookmarks to it removed |
  | Creator deletes account | All bookmarks to their recipes removed |
  | Bookmark owner removes bookmark | Only that bookmark removed |

- **FR-BMK-03** Saved collections never show unavailable recipes.
- **FR-BMK-04** Users cannot edit another user's recipe.

### 3.9 Public user profiles

- **FR-PRF-01** Each user has a public profile accessible without login, showing:
  username, a generated avatar using the first character of the username, the number
  of published recipes, and the list of published recipes.
- **FR-PRF-02** Private recipes are never exposed on a profile.
- **FR-PRF-03** Clicking a creator's username on a recipe opens their profile.
- **FR-PRF-04** Username changes update attribution everywhere; recipe links do not break
  because they use stable recipe identifiers.

### 3.10 Admin area

- **FR-ADM-01** The admin area is at `/admin` with a separate, functional layout using
  the same design language.
- **FR-ADM-02** Every admin capability requires the `ADMIN` role and is enforced on the
  server for every request.
- **FR-ADM-03** Dashboard statistics: total users, total recipes, pending submissions,
  failed submissions; and, for the current calendar month (UTC), estimated AI spending
  against the budget, the number of attempts sent to the live AI provider, and whether the
  budget has been reached. "Attempts sent to the live AI provider" means attempts sent to whichever
  live provider is configured, local ones included. The dashboard also shows whether AI analysis
  is set up. *(Amended 2026-12-13, feature 012, and 2026-12-14, features 013 and 014.)*
- **FR-ADM-04** AI analysis management: list submissions by status; view original text,
  owner, status, failure details and retry history; retry analysis.
- **FR-ADM-05** Admin actions are recorded in an audit log.
- **FR-ADM-06** Administrators cannot save, publish or edit user recipes.
- **FR-ADM-07** No user-promotion or admin-management UI in the MVP.

### 3.11 Navigation and screens

- **FR-NAV-01** Mobile navigation has four primary destinations: My Recipes, Explore,
  Saved, Profile — plus a prominent **Add Recipe** action that is not a fifth destination.
- **FR-NAV-02** Desktop uses a responsive layout with clear navigation and a visible
  Add Recipe action.
- **FR-NAV-03** MVP screens:
  1. Login
  2. Registration
  3. My Recipes
  4. Add Recipe
  5. ~~Pending AI submissions~~ *(removed 2026-12-13, feature 010; shown in My Recipes)*
  6. ~~AI-generated recipe review~~ *(removed 2026-12-13, feature 010)*
  7. Recipe details
  8. Edit recipe
  9. Explore
  10. Saved recipes
  11. Public user profile
  12. Personal profile
  13. Account settings
  14. Change password
  15. Delete account confirmation
  16. Admin login
  17. Admin dashboard
  18. Admin AI analysis management

  Admin login is the standard login with a role-based redirect to `/admin` (OD-10,
  resolved 2026-12-13).

---

## 4. Business rules

- **BR-01 Immutable ownership.** All ownership relationships use an immutable internal
  user ID, never the username.
- **BR-02 Stable recipe identity.** Shared recipe URLs use stable recipe identifiers.
- **BR-03 Private by default.** New recipes are private. Only the owner changes visibility.
- **BR-04 Privacy change is atomic.** Switching a recipe to private and removing every
  bookmark that references it happen in one transaction; no reader can observe a private
  recipe that is still bookmarked by another user.
- **BR-05 Recipe deletion is atomic.** Deleting a recipe and removing its bookmarks happen
  in one transaction. Photo files are removed after the transaction commits; a failed file
  removal never restores the recipe and is cleaned up later.
- **BR-06 Account deletion is atomic.** All database records owned by the user, and all
  bookmarks referencing their recipes, are removed in one transaction; sessions are
  invalidated; photo files are removed after commit as in BR-05.
- **BR-07 Original text belongs to its owner.** Submission text is stored before analysis
  begins and is never lost or changed by analysis, regardless of outcome. Only the owner may
  edit it, while it is waiting for analysis or has failed; while analysis runs and after it
  succeeds it cannot be changed. *(Amended 2026-12-13, feature 010.)*
- **BR-08 Private automatic save.** A recipe is created only from a successful analysis of
  its owner's text, always as private. *(Amended 2026-12-13, feature 010; previously the
  owner explicitly saved a draft.)*
- **BR-09 Durations.** Preparation and cooking durations are nullable whole minutes
  (≥ 0). `null` means unspecified. Total time is derived, not stored.
- **BR-10 Authorization on the server.** Hiding UI controls is never the access-control
  mechanism; every protected operation is authorized by the backend.

Transaction design for BR-04 to BR-06 is recorded in
[ADR-0011](../adr/0011-data-consistency-privacy-deletion.md).

---

## 5. Data requirements

Each saved recipe contains:

| Field | Required | Notes |
|---|---|---|
| Recipe ID | yes | Stable, used in URLs |
| Owner user ID | yes | Immutable (BR-01) |
| Name | yes | |
| Classification | yes | `VEG` or `NON_VEG` |
| Ingredients | yes | Ordered; each with name, quantity text and unit text as expressed |
| Instructions | yes | Ordered, numbered steps |
| Preparation minutes | no | Nullable integer (BR-09) |
| Cooking minutes | no | Nullable integer (BR-09) |
| Servings | no | |
| Photo | no | At most one |
| Visibility | yes | `PRIVATE` or `PUBLIC` |
| Created / updated timestamps | yes | |
| Published timestamp | when public | |
| Source submission | yes | Link to the original submission |

Core recipe data is stored as structured relational data, not opaque documents. Raw
analyzer output may be retained for diagnostics.

---

## 6. Non-functional requirements

### 6.1 Security and privacy

- **NFR-SEC-01** Passwords are stored with a modern adaptive hash (e.g. BCrypt or Argon2).
- **NFR-SEC-02** Server-side sessions using secure, HttpOnly cookies with CSRF protection
  ([ADR-0006](../adr/0006-server-side-session-authentication.md)).
- **NFR-SEC-03** Role-based authorization plus ownership checks on every protected operation.
- **NFR-SEC-04** Input validation on every API boundary; protection against SQL injection
  and XSS.
- **NFR-SEC-05** Rate limiting on login and AI retry endpoints.
- **NFR-SEC-06** Cross-origin access restricted to approved origins.
- **NFR-SEC-07** API responses never expose stack traces or secrets.
- **NFR-SEC-08** Logs never contain passwords, session identifiers, tokens or sensitive
  user data.
- **NFR-SEC-09** No credentials, keys or passwords are committed to source control.
- **NFR-SEC-10** Private recipes are never visible to anyone but their owner (including
  administrators through the UI).

### 6.2 Reliability

- **NFR-REL-01** No submission text is ever lost, including on process crash during
  analysis; interrupted analysis is recovered automatically
  ([ADR-0007](../adr/0007-async-ai-processing.md)).
- **NFR-REL-02** The UI prevents accidental duplicate submissions.

### 6.3 Performance

- **NFR-PERF-01** All list views use server-side pagination at the database layer.
- **NFR-PERF-02** Queries for discovery, ownership, bookmarks, visibility, name search and
  submission status are indexed; N+1 query patterns are avoided.

### 6.4 Accessibility

- **NFR-A11Y-01** Follow WCAG 2.2 AA where applicable: sufficient contrast, keyboard
  access, visible focus, labelled forms, screen-reader descriptions, touch targets around
  44–48 CSS px, and no information conveyed by colour alone.

### 6.5 User experience and visual design

**Warm Cookbook design** — a modern, beautifully organized personal cookbook.

| Colour | Hex | Purpose |
|---|---|---|
| Warm Ivory | `#F8F6EF` | Main backgrounds |
| Forest Green | `#244C3B` | Primary actions |
| Muted Sage | `#DDE7D9` | Secondary surfaces |
| Charcoal | `#343A35` | Main text |

- Clean, friendly sans-serif typography; comfortable whitespace; readable sizes.
- Subtle borders; tasteful rounded corners; natural food photography.
- Consistent recipe cards; clear buttons; minimal animation.
- Consistent loading, empty and error states with friendly messages.
- No browser alert dialogs for normal interactions; use in-app dialogs and notifications.
- The UI handles: loading, empty collections, no search results, API failures, AI
  processing, AI failure, retry cooldown, photo upload errors, authentication errors,
  unauthorized access and network interruptions.
- No dark mode in the MVP.

### 6.6 Local development and maintainability

- **NFR-DEV-01** The full application runs locally with documented steps and no cloud
  services ([ADR-0004](../adr/0004-local-development-environment.md)), except a hosted AI
  provider, which is used only when the owner switches a hosted live analyzer on
  ([ADR-0018](../adr/0018-provider-agnostic-ai-analysis.md)). Recipe analysis needs a configured
  analyzer; a model on the owner's machine keeps the app fully offline. *(Amended 2026-12-13,
  feature 012, and 2026-12-14, features 013 and 014.)*
- **NFR-DEV-02** Environment-specific settings come from environment configuration;
  an example configuration file documents every setting without real secrets.
- **NFR-DEV-03** Startup diagnostics are useful and never print secrets.
- **NFR-DEV-04** The API is versioned (e.g. `/api/v1`) and documented with OpenAPI.

---

## 7. Critical user journeys

The MVP is not complete until these journeys pass as automated end-to-end tests:

1. Register, add a recipe and see it appear, private, in My Recipes after AI analysis.
   *(Amended 2026-12-13, feature 010.)*
2. Publish a recipe and view it without logging in.
3. Bookmark a public recipe from another account.
4. Edit the original recipe and see the bookmark reflect the change.
5. Make the original recipe private and see the bookmark disappear.
6. Delete a recipe and confirm all associated bookmarks are removed.
7. Simulate AI failure and retry analysis as the owner.
8. Retry failed AI analysis as an administrator.
9. Delete an account and confirm all associated data is removed.

---

## 8. Explicitly excluded from the MVP

Do not implement these — including as hidden functionality or unused data structures —
unless explicitly approved later:

- Manual structured recipe creation
- Voice recipe input
- Image-based AI recipe extraction
- Multiple photos per recipe
- Nutrition information or calorie calculations
- Difficulty ratings
- Ingredient-based search
- AI recommendations
- Custom recipe collections
- Ratings, reviews, comments or likes
- Followers, following or messaging
- Social feeds or other social networking features
- Recipe duplication / remixing
- Cooking mode, step-by-step navigation, ingredient checklists or timers
- Meal categories beyond Veg / Non-veg
- Multiple languages
- Profile-picture uploads
- Notifications
- Report Recipe / content reporting / moderation workflows
- Complex analytics dashboards
- Email-based password recovery
- Dark mode
- Subscription payments

---

## 9. Out of scope for the current stage

These are not product exclusions but are deliberately deferred engineering concerns:

- Deployment, hosting, DNS, domains and cloud infrastructure.
- CI/CD pipelines ([ADR-0010](../adr/0010-ci-and-license-deferred.md)).
- Production photo storage (local filesystem storage behind an abstraction for now).

---

## 10. Open product decisions

To be resolved at or before the feature specification that needs them:

| # | Decision | Needed by |
|---|---|---|
| OD-01 | ~~Real AI provider, model and cost limits~~ **Resolved 2026-12-13** (see below) | Before any live AI integration |
| OD-02 | Repository license | Before public release |
| OD-03 | ~~User retry cooldown duration and maximum attempts~~ **Resolved 2026-12-10** (see below) | AI submission feature |
| OD-04 | ~~Session idle and absolute timeout values~~ **Resolved 2026-12-10** (see below) | Authentication feature |
| OD-05 | ~~Source of the common-weak-password list~~ **Resolved 2026-12-10** (see below) | Authentication feature |
| OD-06 | ~~Scope of optional follow-up clarification (FR-AI-18)~~ **Resolved 2026-12-10** (see below) | AI submission feature |
| OD-07 | ~~Sort options for My Recipes~~ **Resolved 2026-12-10** (see below) | Recipe management feature |
| OD-08 | ~~Thumbnail sizes and output format~~ **Resolved 2026-12-13** (see below) | Photo feature |
| OD-09 | ~~Whether servings is a number or free text~~ **Resolved 2026-12-10** (see below) | AI submission feature |
| OD-10 | ~~Separate admin login screen vs. standard login with role-based redirect~~ **Resolved 2026-12-13** (see below) | Admin feature |

### Resolved decisions

| # | Decision | Resolved | Recorded in |
|---|---|---|---|
| OD-04 | Sessions end after **24 hours** of inactivity (idle timeout) or **14 days** after sign-in (absolute timeout), whichever comes first. Both values are configurable. | 2026-12-10, project owner | `specs/002-accounts-auth/spec.md` (FR-019) |
| OD-05 | Weak passwords are checked **offline** against a bundled, openly licensed public list of about the **10,000** most common leaked passwords; the list's license must allow redistribution. An online breached-password service was rejected (local-first development, NFR-DEV-01). | 2026-12-10, project owner | `specs/002-accounts-auth/spec.md` (FR-011) |
| OD-03 | The user retry cooldown and the maximum number of user retries per submission are both **configurable**; defaults are a **60-second** cooldown and **5 retries** per submission. | 2026-12-10, project owner | `specs/003-ai-recipe-creation/spec.md` (FR-016, FR-017) |
| OD-06 | Optional follow-up clarification (FR-AI-18) is **deferred** and not part of the AI recipe creation feature. | 2026-12-10, project owner | `specs/003-ai-recipe-creation/spec.md` (Scope) |
| OD-09 | Servings is **free text**, preserving the user's wording. | 2026-12-10, project owner | `specs/003-ai-recipe-creation/spec.md` (FR-008, FR-022) |
| OD-07 | My Recipes offers four sorts: **recently updated** (default), **newest created**, **oldest created** and **name A–Z** (case-insensitive). | 2026-12-10, project owner | `specs/004-recipe-management/spec.md` (FR-004) |
| OD-08 | Every uploaded photo is re-encoded to **WebP** in two versions: a card **thumbnail** of at most **400 px** and a **display** version of at most **1600 px**, each on the longest side and never enlarged. The uploaded original is not kept. | 2026-12-13, project owner | `specs/008-recipe-photos/spec.md` (FR-010) |
| OD-10 | Administrators sign in on the **standard login** screen and are redirected to `/admin` by role; there is no separate admin login screen. An administrator account is **admin-only**: it uses the admin area, changes its own password and signs out, and every user feature is refused for it on the server. | 2026-12-13, project owner | `specs/009-admin-area/spec.md` (FR-006, FR-007) |
| OD-01 | Provider **Anthropic**, model **Claude Haiku 5.5**, called through Spring AI (the Anthropic Java SDK if Spring AI cannot meet the ADR's checks). Cost limits: at most **12,000 characters** of entry text, **4,096** output tokens per call, **20** analysis attempts per user per 24 hours, and an app-wide budget of **US$5** estimated spending per calendar month (UTC), all configurable; plus a spending limit set in the Anthropic Console as a backstop. The fake analyzer stays the default. | 2026-12-13, project owner | [ADR-0017](../adr/0017-live-ai-analyzer-claude-haiku.md); `specs/012-live-ai-analyzer/spec.md`. Widened by [ADR-0018](../adr/0018-provider-agnostic-ai-analysis.md) (2026-12-14): any provider and model may be switched on under its rules. |
