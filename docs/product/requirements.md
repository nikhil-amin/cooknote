# CookNote — Product Requirements (MVP)

**Product:** CookNote
**Tagline:** Your recipes, your way.
**Document status:** Approved baseline — 2026-12-06; amended 2026-12-10 (OD-03, OD-04, OD-05, OD-06, OD-07, OD-09 resolved); amended 2026-12-13 (OD-08, OD-10 resolved)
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
language; AI turns the description into a structured recipe that the user reviews,
edits and saves.

Users can:

- Write down recipes they cook using natural language.
- Use AI to convert descriptions into structured recipes.
- Review and edit AI-generated recipes.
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

- **FR-AI-01** Recipe creation starts from one large free-text field. Users describe
  how they cook naturally, without a template.

  > Example: *I take two onions and three tomatoes, chop them finely. Heat some oil,
  > add mustard seeds and curry leaves. Then add onions and cook until golden. Add
  > tomatoes, turmeric, chilli powder and salt. Cook until soft. Add paneer and cook
  > for five more minutes.*

- **FR-AI-02** The original submitted text is stored as an independent, immutable
  record, separate from any AI-generated output. It is never overwritten by analysis,
  retries, edits or saving.

**Generated structure**

- **FR-AI-03** Analysis produces a draft containing:
  1. Recipe name.
  2. Classification: Veg or Non-veg (only these two).
  3. Ingredients, each with quantity and unit as expressed by the user.
  4. Numbered cooking instructions in original sequence.
  5. Preparation duration in minutes, or unspecified.
  6. Cooking duration in minutes, or unspecified.
  7. Servings, if mentioned.
  8. Notes on ambiguous information.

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
- **FR-AI-12** Highlight ambiguous information in the draft.
- **FR-AI-13** Missing optional fields never block saving.

**Output validation**

- **FR-AI-14** Analyzer output is never trusted blindly. It is validated against a strict
  schema and against business rules (allowed classification values, non-negative
  durations, non-empty name and instructions, size limits) before a draft is offered.
- **FR-AI-15** The system handles invalid output, missing fields, unexpected formats,
  provider errors, timeouts, rate limits, empty and partial responses. Each results in a
  `FAILED` submission with recorded failure information, never in lost user text.

**Review workflow**

- **FR-AI-16** The workflow is:
  1. User enters a recipe description.
  2. User clicks **Analyse Recipe**.
  3. The submission is stored and queued for analysis.
  4. Analysis runs asynchronously; the UI shows progress.
  5. The structured draft is shown to the user.
  6. The user reviews and edits the draft.
  7. The user optionally uploads one finished-dish photo.
  8. The user explicitly saves the recipe.
- **FR-AI-17** AI never saves or publishes a recipe automatically.
- **FR-AI-18** Optional follow-up clarification of the description may be offered before
  saving. *(Deferred by OD-06 on 2026-12-10; not part of the MVP AI recipe creation feature.)*

**AI provider**

- **FR-AI-19** The MVP uses a deterministic fake analyzer that conforms to the same
  contract a real provider will implement. No paid AI calls are made. Selection of a real
  provider, model and cost limits is a separate, explicitly approved decision
  (see [ADR-0005](../adr/0005-recipe-analyzer-abstraction.md)).

### 3.3 Submission lifecycle and retries

- **FR-SUB-01** Each submission has a status from a defined state model:

  | Status | Meaning |
  |---|---|
  | `PENDING_ANALYSIS` | Stored and waiting for analysis. |
  | `PROCESSING` | Analysis in progress. |
  | `FAILED` | Analysis failed; original text retained; retry possible. |
  | `ANALYSIS_READY` | A validated draft is available to the owner for review. |
  | `SAVED` | The owner saved a recipe from the draft. |

  Allowed transitions are defined in [ADR-0007](../adr/0007-async-ai-processing.md).

- **FR-SUB-02** Users can see their pending, processing, failed and ready submissions.
- **FR-SUB-03** For a failed submission the user sees the original text, that analysis
  failed, and a **Retry Analysis** action.
- **FR-SUB-04** User retries are subject to a configurable cooldown; the UI shows when
  retry becomes available.
- **FR-SUB-05** Both the owner and administrators can retry a failed submission.
- **FR-SUB-06** Retries are idempotent; simultaneous retries of the same submission
  result in at most one analysis.
- **FR-SUB-07** Every attempt is tracked (who triggered it, when, outcome, failure details).
- **FR-SUB-08** A successful retry makes the draft available to the owner only. An admin
  retry never saves or publishes a recipe on the user's behalf.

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
- **FR-PHO-04** Users can upload a photo while reviewing a draft, and replace or remove
  it later.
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
  failed submissions.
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
  5. Pending AI submissions
  6. AI-generated recipe review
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
- **BR-07 Original text is sacred.** Submission text is stored before analysis begins and
  is never modified or lost, regardless of analysis outcome.
- **BR-08 Explicit save.** A recipe exists only after its owner explicitly saves a draft.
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
  services ([ADR-0004](../adr/0004-local-development-environment.md)).
- **NFR-DEV-02** Environment-specific settings come from environment configuration;
  an example configuration file documents every setting without real secrets.
- **NFR-DEV-03** Startup diagnostics are useful and never print secrets.
- **NFR-DEV-04** The API is versioned (e.g. `/api/v1`) and documented with OpenAPI.

---

## 7. Critical user journeys

The MVP is not complete until these journeys pass as automated end-to-end tests:

1. Register, create a recipe through AI analysis and save it.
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
- Paid or live AI provider integration ([ADR-0005](../adr/0005-recipe-analyzer-abstraction.md)).
- Production photo storage (local filesystem storage behind an abstraction for now).

---

## 10. Open product decisions

To be resolved at or before the feature specification that needs them:

| # | Decision | Needed by |
|---|---|---|
| OD-01 | Real AI provider, model and cost limits | Before any live AI integration |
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
