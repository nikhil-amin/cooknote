# Feature Specification: Guided Recipe Creation with Background AI Review

**Feature Branch**: `010-guided-recipe-creation`

**Created**: 2026-12-13

**Status**: Draft

**Input**: User description: "Feature 010: Guided recipe creation with background AI review. Replace
the single free-text create form with three required fields — Title, Ingredients, Method — plus one
optional finished-dish photo on the same form. The submit button is "Add recipe"; the user does not
wait for the AI. While waiting or being analysed the entry appears in My Recipes as an "In review"
card; a failed one as a "Needs attention" card with Retry. Opening such a card shows the same form,
prefilled and editable. When analysis succeeds the structured recipe is saved automatically as
PRIVATE with the photo attached; there is no draft review step. Afterwards the owner corrects the
recipe on the existing edit page with no further AI review. My Recipes cards and recipe details offer
a Private/Public switch. The Submissions pages and the draft review page are removed. AI never
publishes. Requirements changes approved by the owner on 2026-12-13: FR-AI-01, FR-AI-16, FR-AI-17,
BR-07, BR-08, FR-PHO-04, journey 1."

**Traces to**: FR-AI-01, FR-AI-02, FR-AI-03 to FR-AI-15 (FR-AI-03 and FR-AI-12 as amended), FR-AI-16, FR-AI-17, FR-AI-19 (all as
amended below); FR-SUB-01 to FR-SUB-08 (FR-SUB-01, FR-SUB-02, FR-SUB-03, FR-SUB-08 as amended), new FR-SUB-09;
FR-REC-01 to FR-REC-03; FR-PHO-01 to FR-PHO-06 (FR-PHO-04 as amended); FR-PUB-01, FR-PUB-02,
FR-PUB-05; FR-NAV-01, FR-NAV-03 (as amended); BR-03, BR-07, BR-08 (as amended), BR-10;
requirements §1, §5, §7 journey 1 (as amended); NFR-SEC-03, NFR-SEC-04, NFR-SEC-05, NFR-SEC-08,
NFR-SEC-10; NFR-REL-01, NFR-REL-02; NFR-PERF-01; NFR-A11Y-01; §6.5; Constitution; ADR-0005,
ADR-0007 (state model amended), ADR-0011, ADR-0014, ADR-0015.

## Scope

**In scope**: a new Add Recipe form with Title, Ingredients and Method (all required) and an
optional photo; sending it with **Add recipe** and leaving without waiting; showing unfinished
entries in My Recipes as **In review** and **Needs attention** cards; reopening them in the same form
to edit, add, replace or remove the photo, retry, or delete them while they are not being analysed; automatically saving a private, structured
recipe when analysis succeeds, with the photo attached; a Private/Public switch on My Recipes cards;
removing the Pending AI submissions and AI-generated recipe review screens; keeping the admin area
working with the new state model; amending the requirements document and ADR-0007 to match.

**Unchanged**: the analyzer contract and accuracy rules (FR-AI-03 to FR-AI-15), except that ambiguity
notes are dropped (FR-AI-03 item 8, FR-AI-12); only the
`FakeRecipeAnalyzer` is used (ADR-0005, OD-01). Retry cooldown and limits (OD-03). Recipe details,
the edit page, search, filter, sort, delete, photos on recipe details, Explore, Saved, profiles.

**Never built** (requirements §8): manual structured recipe creation — the user still writes free
text in their own words and only the AI produces the structure (quantities and units, numbered
steps, durations, classification); notifications of any kind when analysis finishes; automatic
publishing.

## Requirements document changes (approved by the owner on 2026-12-13)

This feature amends `docs/product/requirements.md` as follows (applied together with this spec,
after the clarifications below were answered).

- **§1** Product vision: AI turns the description into a structured recipe that is saved privately
  and that the user can then edit and publish.
- **FR-AI-01**: Recipe creation uses three free-text fields written in the user's own words: Title,
  Ingredients and Method, all required, plus an optional finished-dish photo.
- **FR-AI-02**: The text the user submits is stored separately from any AI output. Only its owner
  can change it, and only while it is waiting for analysis or has failed; analysis and retries
  never change it.
- **FR-AI-03**: item 8 (notes on ambiguous information) is removed; the analysis produces the
  structured recipe only.
- **FR-AI-12**: removed. Ambiguities are not highlighted; the owner sees the finished recipe and
  corrects it on the edit page if needed.
- **FR-AI-16**: New workflow — enter the recipe, optionally add a photo, click **Add recipe**; the
  entry is stored and queued; analysis runs in the background while the user carries on; while
  unfinished the entry is shown in My Recipes and can be edited or deleted unless analysis is
  running; on success a private recipe is
  saved automatically; the user then edits it like any other recipe.
- **FR-AI-17**: AI never publishes a recipe. A successful analysis saves the recipe as private for
  its owner; making it public is always the owner's own action.
- **FR-SUB-01**: `ANALYSIS_READY` is removed; a successful analysis moves the entry straight to
  `SAVED`.
- **FR-SUB-02 / FR-SUB-03**: users see their unfinished entries in My Recipes; a failed one shows its
  text, that analysis failed, and **Retry**.
- **FR-SUB-08**: An admin retry never publishes a recipe. If it succeeds, the owner's recipe is
  saved privately, the same as for any successful analysis.
- **FR-SUB-09** (new): The owner can delete an unfinished entry that is not being analysed, after an
  in-app confirmation. Its text, attempts and photo are removed.
- **FR-PHO-04**: Users can add a photo on the Add Recipe form or while the entry is in review, and
  add, replace or remove it on recipe details later.
- **FR-NAV-03**: screens 5 (Pending AI submissions) and 6 (AI-generated recipe review) are removed.
  Add Recipe also serves for viewing and editing an unfinished entry.
- **BR-07** *Original text belongs to its owner*: it is stored before analysis begins and is never
  lost or altered by analysis. The owner may edit it while it is waiting for analysis or has
  failed; while analysis runs and after it succeeds it cannot be changed.
- **BR-08** *Private automatic save*: a recipe is created only from a successful analysis of its
  owner's text, always as private.
- **§7 journey 1**: Register, add a recipe and see it appear, private, in My Recipes after
  analysis.

ADR-0007's state diagram and its Save row are amended in the same change: `PROCESSING → SAVED`
replaces `PROCESSING → ANALYSIS_READY → SAVED`.

## Clarifications

### Session 2026-12-13

- Q: What happens when the owner wants to edit an entry whose analysis is already running? → A: The
  form is locked (read-only) while analysis runs. It can be edited only while waiting for analysis
  or after a failure. Once the recipe is saved, the owner corrects it on the edit page (FR-013,
  FR-014).
- Q: May the owner delete an unfinished entry? → A: Yes. An In review entry that is not being
  analysed, or a Needs attention entry, can be deleted after an in-app confirmation. Its text,
  attempts and photo are removed (FR-024, new FR-SUB-09).
- Q: Keep the AI's ambiguity notes now that there is no draft review? → A: No. Drop them and amend
  FR-AI-03 item 8 and FR-AI-12. The finished recipe is shown in the clean recipe view, and the owner
  edits it there if they wish (FR-025).
- Q: What can the owner do with a failed entry that has used up all their retries? → A: The form is
  read-only with a message that the retry limit is reached. The owner can still delete it, and an
  administrator can still retry it (FR-014).

## User Scenarios & Testing *(mandatory)*

Actors: an **owner**, a signed-in `USER` adding or managing their own recipes; an
**administrator** (`ADMIN`) who monitors and retries analysis; **other people** (other users and
anonymous visitors).

### User Story 1 - Add a recipe and move on (Priority: P1)

The owner opens **Add Recipe** and sees three clearly labelled boxes: **Title**, **Ingredients** and
**Method**, each written in their own words, plus an optional **Add photo**. They fill them in, pick
a photo of the finished dish and click **Add recipe**. A confirmation says the recipe will appear in
My Recipes, private, once the AI review is finished, and that they can keep using CookNote in the
meantime. They are taken to My Recipes, where the new entry shows as **In review**. A little later,
without a page reload, the card becomes a normal private recipe card with their title, photo,
classification and times. Opening it shows the structured ingredients and numbered steps.

**Why this priority**: It is the new way to create every recipe and the amended critical journey 1.

**Independent Test**: Register, add a recipe with all three fields and a photo, land on My Recipes,
see the In review card turn into a private recipe with the photo, and open it to check the
structured ingredients and steps.

**Acceptance Scenarios**:

1. **Given** the Add Recipe form, **When** the owner leaves any of Title, Ingredients or Method
   empty (or only spaces) and clicks Add recipe, **Then** nothing is sent, and each missing field is
   marked with a message that names it.
2. **Given** a complete form, **When** the owner clicks Add recipe, **Then** the entry is stored,
   the owner sees the confirmation that it will appear privately in My Recipes after the AI review,
   and they are taken to My Recipes, where it shows as In review.
3. **Given** a photo that is not JPEG, PNG or WebP, is larger than 5 MB, or is corrupted, **When**
   the owner adds it to the form, **Then** it is refused with the same messages as photos on recipe
   details, and the typed text is kept.
4. **Given** an In review entry, **When** analysis succeeds, **Then** a private recipe exists whose
   name is the owner's title exactly as typed (trimmed), whose ingredients, steps, classification,
   durations and servings come from the analysis, and whose photo is the one added on the form;
   the entry no longer appears as In review.
5. **Given** My Recipes is open while an entry is In review, **When** analysis finishes,
   **Then** the card updates on its own within a few seconds, without a page reload and without
   any notification outside the page.
6. **Given** a recipe just created by analysis, **When** the owner opens it, **Then** it is marked
   Private and nobody else can see it.

---

### User Story 2 - Edit or retry an unfinished entry (Priority: P1)

Right after sending, the owner remembers a missing ingredient. They open the In review card and see
the same form, filled in exactly as they left it, with their photo. Because the AI has not started
on it yet, they can add the ingredient and save, and the entry stays In review on the new text. If
the AI had already started, the form would be read-only and they would fix the recipe afterwards on
its edit page. Another entry failed analysis. Its card says
**Needs attention**. They open it, see that the review failed, fix the wording and save, or just
click **Retry** and leave it unchanged. A third entry they no longer want, they delete.

**Why this priority**: The owner asked for this. Their own text stays theirs to fix before the AI
starts and after a failure, and failures must be recoverable (FR-SUB-03, journey 7).

**Independent Test**: Add a recipe with failure simulation on so it fails; open the Needs attention
card, check the form is prefilled, retry, and see it become a private recipe. Separately, edit an In
review entry before analysis finishes and confirm the saved recipe reflects the edited text.

**Acceptance Scenarios**:

1. **Given** an In review or Needs attention entry, **When** the owner opens it, **Then** they see
   the Add Recipe form with Title, Ingredients, Method and photo exactly as last saved, a short
   status line ("Being reviewed by AI" or "AI review failed"), and for a failed entry a **Retry**
   action that follows the existing cooldown and limit (FR-SUB-04, OD-03).
2. **Given** an entry still waiting for analysis, **When** the owner saves changes, **Then** the
   new text replaces the old one and the analysis that runs uses the new text.
3. **Given** an entry whose analysis is already running, **When** the owner saves changes,
   **Then** the form is read-only, with a message that the AI is reviewing it and that the recipe
   can be edited once it is saved. A save sent from a form loaded earlier is refused with that same
   message, and the analysis continues on the text it started with.
4. **Given** a failed entry, **When** the owner saves changes, **Then** the text is updated and
   analysis starts again; this counts as one of the owner's retries (same limit), but the cooldown
   does not apply to an edit.
5. **Given** an entry waiting for analysis or failed, **When** the owner adds, replaces or removes
   the photo, **Then** the change is kept and the saved recipe carries the latest photo (or none).
6. **Given** an entry waiting for analysis or failed, **When** the owner chooses **Delete** and
   confirms, **Then** the entry, its attempts and its photo are removed and it leaves My Recipes; on
   cancelling, nothing changes. **Given** an entry being analysed, **Then** Delete is not offered.
7. **Given** an entry whose analysis has succeeded, **When** the owner opens an old link to it,
   **Then** they are taken to the recipe, and the original form can no longer be edited.
8. **Given** two browser tabs open on the same entry, **When** the second tab saves older content,
   **Then** it is refused with a message to reload, and the first tab's changes are kept.

---

### User Story 3 - Make a recipe public or private from My Recipes (Priority: P2)

Browsing My Recipes, the owner sees on each recipe card whether it is Private or Public, and can
switch it right there without opening the recipe. Making a public recipe private asks for
confirmation first, as it does on recipe details.

**Why this priority**: Every new recipe now starts private without the owner having reviewed it, so
publishing should be one step from the list. Recipe details already have the control (feature 005).

**Independent Test**: From My Recipes, make a private recipe public and confirm it appears in
Explore; make it private again, confirm the in-app warning, and confirm it leaves Explore and other
users' Saved lists.

**Acceptance Scenarios**:

1. **Given** a private recipe card, **When** the owner switches it to Public, **Then** it becomes
   public immediately, the card says Public in words, and it appears in Explore and on the owner's
   profile.
2. **Given** a public recipe card, **When** the owner switches it to Private, **Then** they first see
   the FR-PUB-05 confirmation wording; on confirming, it becomes private with the effects of
   FR-PUB-06; on cancelling, nothing changes.
3. **Given** an In review or Needs attention card, **Then** it has no Private/Public switch.
4. **Given** the switch fails (network or server error), **Then** the card shows the visibility it
   really has and an in-app error message.

---

### User Story 4 - Administrators keep monitoring analysis (Priority: P2)

The administrator still sees waiting, in-progress and failed entries, reads the owner's Title,
Ingredients and Method, and can retry a failed one. When an admin retry succeeds, the owner's recipe
is saved privately. The administrator never sees it, and never publishes it.

**Why this priority**: Keeps journey 8 and the admin area (feature 009) working under the new state
model.

**Independent Test**: Make an entry fail and use up the owner's retries; retry as administrator;
confirm the owner then has a private recipe, and that the administrator's lists no longer show the
entry.

**Acceptance Scenarios**:

1. **Given** an unfinished entry, **When** the administrator opens it, **Then** they see the Title,
   Ingredients and Method as separate labelled texts, plus everything feature 009 shows today. They
   never see the photo.
2. **Given** an admin retry that succeeds, **Then** the owner's private recipe is created, the entry
   leaves every admin list, and the dashboard's pending and failed counts drop accordingly.
3. **Given** the admin filter for status, **Then** it offers waiting, in progress and failed;
   "ready" no longer exists.

---

### Edge Cases

- **Edit or delete races the start of analysis**: an entry is usually waiting only briefly. If
  analysis starts between loading the form and saving or deleting, the action is refused with the
  read-only message. Nothing is half-applied.
- **Deleting an entry an administrator is viewing or retrying**: the delete wins if it lands first;
  a later admin retry finds nothing and changes nothing (as for account deletion in feature 009).
- **Pressing Add recipe twice**: the button is disabled while sending; only one entry is created
  (NFR-REL-02).
- **Photo upload fails but text is valid**: nothing is created; the owner sees the photo error and
  keeps everything typed (the form is sent as a whole).
- **Text over the limits**: refused with a message naming the field and its limit; nothing is
  created.
- **Leaving the form with unsaved typing**: the browser's own leave-page warning is not used (§6.5);
  unsaved edits are simply not kept. Edits are kept only when the owner clicks Add recipe or Save
  changes.
- **Analysis output fails validation** (FR-AI-14, FR-AI-15): the entry becomes Needs attention; no
  recipe is created; the owner's text and photo are kept.
- **Ingredient mentioned only in the Method**: the analyzer may include it (it is the owner's text,
  not an invention, FR-AI-06), and must not add anything not in the owner's text.
- **Retry limit reached**: the Needs attention form is read-only and says the retry limit is
  reached. The owner can read their text and delete the entry, but cannot edit or retry it. An
  administrator can still retry it (FR-SUB-05).
- **App stops during analysis**: interrupted analysis is recovered automatically (NFR-REL-01,
  ADR-0007). The entry stays In review.
- **Entries created before this feature**: an unfinished entry with a single free text shows it
  in Method, with Title and Ingredients empty. Retry works as before. Editing requires all three
  fields. If analysis succeeds without a title, the recipe name comes from the analysis. Any entry
  that was ready but not saved when this feature ships is saved automatically as a private recipe
  from its existing draft.
- **Account deleted with entries in review**: entries, attempts and photo files are removed as today
  (BR-06). Any analysis still running finishes without effect.
- **Search, filter and sort in My Recipes**: unfinished entries are shown in their own "In review"
  group above the recipe list. They are hidden while a search or Veg/Non-veg filter is active,
  because they have no classification yet. The recipe list's paging and sort are unchanged.
- **My Recipes with only unfinished entries**: the In review group is shown instead of the
  "no recipes yet" empty state.
- **Old addresses** (`/submissions`, `/submissions/:id`, `/submissions/:id/review`): they lead to
  the matching entry's form, or to its recipe if already saved, or to My Recipes. They never end
  in a dead page.

## Requirements *(mandatory)*

### Functional Requirements

**Add Recipe form**

- **FR-001** (FR-AI-01 amended): A signed-in user MUST be able to create a recipe from a form with
  three free-text fields, **Title**, **Ingredients** and **Method**, each clearly labelled with a
  short hint ("one ingredient per line, in your own words" for Ingredients), and an optional
  finished-dish photo.
- **FR-002** (NFR-SEC-04): Each of the three fields MUST contain at least one non-whitespace
  character. Title MUST be at most 200 characters, Ingredients at most 5,000 and Method at most
  10,000. Input outside these limits MUST be refused on the server with a message naming the
  field, and MUST NOT create anything.
- **FR-003** (FR-PHO-01 to FR-PHO-03, ADR-0015): The optional photo MUST follow the existing photo
  rules: JPEG, PNG or WebP, at most 5 MB and 40 MP, checked by content, re-encoded to the display
  and thumbnail versions (OD-08). The text and photo MUST be accepted or refused together.
- **FR-004** (FR-AI-16 amended): The submit action MUST be labelled **Add recipe**. On success the
  owner MUST see a confirmation that the recipe will appear in My Recipes, private, after the AI
  review, and MUST be taken to My Recipes without waiting for analysis.
- **FR-005** (NFR-REL-02): While Add recipe, Save changes or Retry is in progress, the action MUST
  be disabled so a double click creates or starts nothing twice.

**Stored text and states**

- **FR-006** (FR-AI-02, BR-07 amended): The three texts MUST be stored exactly as typed, separately
  from any AI output, before analysis is queued. Analysis and retries MUST never change them. Only
  the owner can change them, and only as FR-013 and FR-014 allow (waiting for analysis, or failed
  and below the retry limit).
- **FR-007** (FR-SUB-01 amended, ADR-0007 amended): An entry MUST have exactly one of the statuses
  `PENDING_ANALYSIS`, `PROCESSING`, `FAILED` or `SAVED`. A successful analysis MUST move it from
  `PROCESSING` to `SAVED` and create the recipe in one all-or-nothing operation. A result from an
  attempt that is no longer current MUST be discarded.
- **FR-008** (FR-AI-17, BR-08, BR-03 amended): A recipe created by analysis MUST be private, owned
  by the entry's owner, linked to its source entry (requirements §5), and named with the owner's
  Title (trimmed). The rest of its structure (classification, ingredients with quantity and unit text
  as written, numbered steps, prep and cook minutes or unspecified, servings) MUST come from the
  validated analysis (FR-AI-03 to FR-AI-14 as amended). Nothing is ever published automatically.
- **FR-009** (FR-PHO-04 amended): A photo on the entry when analysis succeeds MUST become the
  recipe's photo in the same operation. A replaced or removed photo's files MUST be removed after the
  change commits, as feature 008 does today.

**Unfinished entries in My Recipes**

- **FR-010** (FR-SUB-02 amended, NFR-PERF-01): My Recipes MUST show the owner's unfinished entries,
  newest first, in an "In review" group above the recipe list. Each card shows the Title, the photo
  thumbnail if any, and the status in words: **In review** (waiting or in progress) or **Needs
  attention** (failed). Status MUST NOT be shown by colour alone.
- **FR-011**: While any entry is unfinished, My Recipes MUST refresh their state on its own, so that
  a finished entry turns into its recipe card without a reload. Polling MUST stop when none is left
  unfinished.
- **FR-012** (FR-SUB-03 amended): Opening an unfinished entry MUST show the Add Recipe form prefilled
  with its current text and photo, its status line, and for a failed entry the failure message and
  **Retry** with the cooldown countdown (FR-SUB-04).
- **FR-013** (BR-07 amended): The owner MUST be able to save changes to the text and photo of an
  entry that is `PENDING_ANALYSIS` or `FAILED`. While it is `PROCESSING` the form MUST be
  read-only, with a message that the recipe can be edited once saved. Saving MUST be refused if the
  entry is `PROCESSING` or `SAVED`, or if the form was loaded from an older version of the entry,
  with a message to reload.
- **FR-014**: Saving changes to a `PENDING_ANALYSIS` entry MUST NOT start an extra attempt; the
  analysis that runs uses the new text. Saving changes to a `FAILED` entry MUST start analysis
  again, counting toward the owner's retry limit but not subject to the cooldown. When the limit is
  reached the form MUST be read-only, with a message that the retry limit is reached; saving changes
  MUST be refused on the server, and only **Delete** remains for the owner (an administrator can
  still retry, FR-SUB-05).
- **FR-015** (FR-SUB-04 to FR-SUB-07): Retry, cooldown, limits, idempotency and attempt tracking
  MUST work as today. An edit that starts analysis MUST be recorded as an owner-triggered attempt.
- **FR-024** (FR-SUB-09 new): The owner MUST be able to delete an entry that is `PENDING_ANALYSIS`
  or `FAILED`, from its form, after an in-app confirmation stating that the text and photo will be
  permanently deleted. Deleting MUST remove the entry, its attempts and its photo record in one
  operation, and the photo files after commit. Delete MUST be refused for a `PROCESSING` or
  `SAVED` entry. Saved recipes are deleted as today (FR-REC-01), which also removes their entry.

**Recipes after analysis**

- **FR-025** (FR-AI-03, FR-AI-12 amended): Analysis MUST NOT produce or store ambiguity notes. The
  new recipe is shown in the normal recipe view, with nothing extra to dismiss.
- **FR-016** (FR-REC-03): After a recipe is created, the owner corrects it only through the existing
  recipe edit page; no further AI analysis is offered or run.
- **FR-017** (FR-PUB-02, FR-PUB-05): Each recipe card in My Recipes MUST show its visibility in words
  and offer a control to switch between Private and Public, with the FR-PUB-05 confirmation before
  making a public recipe private. Recipe details keep their existing control.

**Removed screens and admin**

- **FR-018** (FR-NAV-03 amended): The Pending AI submissions screen and the AI-generated recipe
  review screen MUST be removed, and their old addresses redirected as described in Edge Cases. The
  main navigation MUST keep the Add Recipe action (FR-NAV-01).
- **FR-019** (FR-ADM-03, FR-ADM-04, FR-SUB-08 amended): The admin lists, filter, details and
  dashboard MUST work with the new statuses. Details MUST show the three texts separately and never
  the photo. A successful admin retry creates the owner's private recipe and never publishes it.

**Security and quality**

- **FR-020** (BR-10, NFR-SEC-03, NFR-SEC-10): Every operation on an entry MUST require a signed-in
  `USER` who owns it (admin operations as in feature 009). Another user's entry MUST be answered as
  not found. An entry's photo MUST be served only to its owner.
- **FR-021** (NFR-SEC-08): The owner's texts, analysis output and photos MUST NOT be written to
  logs or audit entries.
- **FR-022** (§6.5, NFR-A11Y-01): The form, cards and switch MUST use the Warm Cookbook design,
  labelled fields, visible focus, keyboard access, 44–48 px touch targets and consistent loading,
  error, AI processing, AI failure and retry cooldown states, with in-app dialogs only.
- **FR-023** (§7 journey 1 amended, Constitution III): The end-to-end test for journey 1 MUST cover
  registering, adding a recipe with all three fields, and seeing it appear privately in My Recipes.
  Journeys 7 and 8 MUST be updated to the new screens.

### Key Entities

- **Recipe entry** (today's submission): the owner's Title, Ingredients and Method texts as typed,
  an optional photo, status, version (for edit conflicts), retry bookkeeping, timestamps, and its
  analysis attempts. It belongs to one owner and becomes linked to exactly one recipe when saved.
- **Analysis attempt**: unchanged (trigger, times, outcome, failure details). It now records an
  edit-triggered restart of a failed entry as an owner attempt.
- **Recipe**: unchanged structure (requirements §5). Created only from a successful analysis,
  always private at first.
- **Recipe photo**: one optional photo, attached to an entry until analysis succeeds and to the
  recipe afterwards.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: An owner can go from opening Add Recipe to being back on My Recipes, with the entry
  sent, in under 2 minutes for a typical recipe, without waiting for analysis.
- **SC-002**: With the fake analyzer, 100% of successful analyses produce a private recipe visible
  in My Recipes within 10 seconds of analysis finishing, without a page reload.
- **SC-003**: No entry's text or photo is ever lost: in tests covering failures, retries, edits,
  stale results and application restarts, 100% of entries end as a saved recipe, an unfinished
  entry with the owner's latest text intact, or deleted by the owner's own confirmed action.
- **SC-004**: 0 recipes are made public by anything other than the owner's own action.
- **SC-005**: Switching a recipe's visibility from My Recipes takes at most 2 interactions (3 with
  the make-private confirmation).
- **SC-006**: All nine critical journeys pass as automated end-to-end tests after the change, with
  journey 1 as amended.

## Assumptions

- The analyzer receives the three texts together. The Title helps it but the recipe name is always
  the owner's Title (except for entries created before this feature, which have none).
- The Ingredients box is plain free text. The owner may write one ingredient per line, but no
  format is enforced. Structuring it is the AI's job, so this is not manual structured creation.
- The existing per-submission retry limit and cooldown (OD-03 defaults: 5 retries, 60 s) are
  reused. Edits that restart a failed entry's analysis share the same limit, which bounds analysis
  cost.
- Only the owner's latest text is kept. Earlier edits of an unfinished entry are not versioned for
  the owner.
- The confirmation after Add recipe is an in-app message on My Recipes, not a notification
  (notifications are excluded, §8).
- The admin dashboard's figures keep their meaning. "Pending" covers waiting and in progress.
- An entry usually waits only a few seconds before analysis starts, so in practice owners edit an
  entry mainly after a failure. That is acceptable (Clarifications, Q1).
- Administrators cannot delete entries (FR-ADM-06 unchanged).
- No new open decision is introduced.
