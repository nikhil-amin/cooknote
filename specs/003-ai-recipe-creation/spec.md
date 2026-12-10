# Feature Specification: AI Recipe Creation

**Feature Branch**: `003-ai-recipe-creation`

**Created**: 2026-12-10

**Status**: Draft

**Input**: User description: "Feature 003: AI recipe creation (requirements §3.2 FR-AI-01..FR-AI-17, FR-AI-19 and §3.3 FR-SUB-01..FR-SUB-04, FR-SUB-06..FR-SUB-08; journeys §7.1 and §7.7). A signed-in user describes a recipe in one large free-text field and clicks "Analyse Recipe". The original text is stored as an immutable submission and analysed asynchronously by the deterministic FakeRecipeAnalyzer (ADR-0005, ADR-0007; no paid or live AI calls). The UI shows progress through the statuses PENDING_ANALYSIS, PROCESSING, FAILED, ANALYSIS_READY and SAVED. Analyzer output is validated against a strict schema and the business rules before a draft is offered; any invalid output, error or timeout makes the submission FAILED without losing the text. The owner reviews and edits the draft (name, Veg/Non-veg, ingredients with the user's own quantities and units, numbered steps, prep and cook minutes or unspecified, servings, ambiguity notes) and explicitly saves it as a private recipe. The user can see their pending, processing, failed and ready submissions, and retry a failed one. Retries are idempotent and every attempt is tracked. Decisions accepted by the owner on 2026-12-10 (record them in requirements §10): OD-03: the retry cooldown and the maximum number of retries are configurable; default 60 seconds and 5 retries per submission. OD-06: optional follow-up clarification (FR-AI-18) is deferred and not part of this feature. OD-09: servings is free text, preserving the user's wording. Out of scope for this feature: admin retry and the admin area (FR-SUB-05), photo upload (§3.5), recipe list/search/edit/delete (§3.4), publishing, Explore, bookmarks and profiles."

**Traces to**: FR-AI-01 to FR-AI-17, FR-AI-19; FR-SUB-01 to FR-SUB-04, FR-SUB-06 to FR-SUB-08
(FR-SUB-08 owner part only); FR-AUTH-17 (submissions and recipes part); FR-PUB-01; BR-01, BR-02,
BR-03, BR-06, BR-07, BR-08, BR-09, BR-10; requirements §5 (recipe data); NFR-SEC-03, NFR-SEC-04,
NFR-SEC-05, NFR-SEC-07, NFR-SEC-08, NFR-SEC-10; NFR-REL-01, NFR-REL-02; NFR-PERF-01, NFR-PERF-02;
NFR-A11Y-01; FR-NAV-03 screens 4, 5, 6; requirements §6.5; critical user journeys §7.1 and §7.7;
Constitution principles II, III, IV, V, VI; ADR-0005, ADR-0007, ADR-0009, ADR-0011, ADR-0014.
Resolves open decisions OD-03, OD-06 and OD-09.

## Scope

**In scope**: the Add Recipe screen, storing the original text as an immutable submission,
asynchronous analysis by the deterministic fake analyzer, validation of analyzer output, the
submission status model and progress display, the Pending AI submissions screen, owner retry of
failed analysis with cooldown and maximum, attempt tracking, automatic recovery of interrupted
analysis, the AI-generated recipe review screen, explicit saving of a private recipe, and
extending account deletion to remove the user's submissions, attempts and recipes.

**Out of scope for this feature** (delivered by later features):

- Admin retry, the admin area and admin audit log (FR-SUB-05, FR-SUB-08 admin part, FR-ADM-*).
- Photo upload during review and all of §3.5 (FR-AI-16 step 7 is skipped until the photo feature
  adds it to the review screen).
- My Recipes: listing, opening, searching, filtering, sorting, editing and deleting saved recipes
  (§3.4), and full app navigation (FR-NAV-01, FR-NAV-02).
- Publishing, Explore, bookmarks and public profiles (§3.6 to §3.9). Recipes created by this
  feature are private, and no data, setting or screen for changing visibility is added.
- Optional follow-up clarification of the description (FR-AI-18), deferred by OD-06.
- Any real or paid AI provider (OD-01, ADR-0005).

**Never built** (requirements §8): manual structured recipe creation, voice or image input,
nutrition, difficulty, categories beyond Veg / Non-veg, notifications, multiple languages.

## Clarifications

### Session 2026-12-10

- Q: What are the user retry cooldown and maximum retries (OD-03)? → A: Both are configurable;
  the defaults are a 60-second cooldown and 5 retries per submission (FR-016, FR-017).
- Q: Is follow-up clarification (FR-AI-18) part of this feature (OD-06)? → A: No; it is deferred
  and not built.
- Q: Is servings a number or free text (OD-09)? → A: Free text, preserving the user's wording
  (FR-008, FR-022).
- Q: Are ambiguity notes saved with the recipe? → A: No. They are shown and editable during
  review as an aid only and are not saved, matching requirements §5 (FR-022).

## User Scenarios & Testing *(mandatory)*

Actors: a **signed-in user** (`USER` role), who owns the submissions and recipes they create,
and the **system**, which analyses submissions in the background. Anonymous visitors cannot use
any part of this feature.

### User Story 1 - Describe a recipe and save it (Priority: P1)

A signed-in user opens Add Recipe, writes how they cook a dish in their own words in one large
text field, and clicks **Analyse Recipe**. Their text is stored immediately, and they see the
analysis progress. When the draft is ready they see a structured recipe: name, Veg or Non-veg,
ingredients with the quantities and units exactly as they wrote them, numbered steps in their
order, preparation and cooking minutes (or "Not specified"), servings if mentioned, and notes on
anything ambiguous. They correct what they want and click **Save Recipe**. The recipe is saved as
private, and they see a confirmation.

**Why this priority**: This is the core of CookNote and critical user journey 1: AI is the only
way to create a structured recipe.

**Independent Test**: Signed in, enter the FR-AI-01 example text, click Analyse Recipe, wait
for the draft, change the name, save, and confirm the confirmation is shown, the submission is
`SAVED`, and a private recipe exists with the edited name and the original ingredients.

**Acceptance Scenarios**:

1. **Given** a signed-in user on Add Recipe, **When** they enter a description and click
   Analyse Recipe, **Then** the text is stored before any analysis starts, the submission is
   `PENDING_ANALYSIS`, and the user sees a progress view for it.
2. **Given** a submission being analysed, **When** its status changes from `PENDING_ANALYSIS`
   to `PROCESSING` to `ANALYSIS_READY`, **Then** the progress view shows each status in words
   (not only colour or animation) without the user reloading the page, and offers the review
   when the draft is ready.
3. **Given** the FR-AI-01 example text, **When** analysis completes, **Then** the draft lists
   onions with quantity "two", tomatoes with "three", oil with "some", mustard seeds, curry
   leaves, turmeric, chilli powder, salt and paneer, and no ingredient that is not in the text;
   the steps follow the order of the text; preparation and cooking minutes are "Not specified";
   classification is Veg.
4. **Given** text containing "cook for 10 minutes" as the only stated duration, **When**
   analysis completes, **Then** cooking minutes is 10 and preparation minutes is "Not specified".
5. **Given** text with "marinate for 2 hours", **When** analysis completes, **Then** the
   marination time is not counted as preparation time.
6. **Given** text with informal measures such as "a little", "as required", "a handful",
   "lemon-sized tamarind" or "half a coconut", **When** analysis completes, **Then** those
   words are kept as written and are not converted to numbers or standard units.
7. **Given** a ready draft, **When** the user edits any field (name, classification,
   ingredients, steps, durations, servings, notes), adds, removes or reorders ingredients or
   steps, and clicks Save Recipe, **Then** a private recipe is created from the edited values
   (except the ambiguity notes, which are not saved), the submission becomes `SAVED`, and the
   original text is unchanged.
8. **Given** a ready draft without durations or servings, **When** the user saves without
   filling them in, **Then** the save succeeds (missing optional fields never block saving).
9. **Given** a ready draft, **When** the user clears the name, removes every step, removes every
   ingredient, or enters a negative or non-whole number of minutes, **Then** saving is refused
   with a message next to the field and nothing is saved.
10. **Given** the analysis has completed, **When** nobody clicks Save Recipe, **Then** no recipe
    exists; a recipe exists only after the owner's explicit save.
11. **Given** a saved submission, **When** the user tries to save it again (second click, second
    tab or repeated request), **Then** no second recipe is created and the user is told the
    recipe was already saved.

---

### User Story 2 - Recover from failed analysis (Priority: P1)

Analysis of a user's submission fails. The user sees that it failed, sees their original text
untouched, and a **Retry Analysis** action that becomes available after a short cooldown. They
retry, the analysis succeeds, and they continue to review and save as in User Story 1.

**Why this priority**: The user's own words must never be lost (BR-07), and recovery from
failure is critical user journey 7.

**Independent Test**: With failure simulation enabled, submit text that makes the first
analysis attempt fail; confirm the failed state, the original text and the cooldown; retry after
the cooldown; confirm the draft appears and can be saved, and that both attempts are recorded.

**Acceptance Scenarios**:

1. **Given** an analysis that fails for any reason (invalid or partial output, missing fields,
   unexpected format, empty response, provider error, rate limit, timeout), **When** the failure
   is recorded, **Then** the submission is `FAILED`, the original text is intact, and the failure
   category and details are recorded on the attempt.
2. **Given** a failed submission, **When** the owner opens it, **Then** they see their original
   text, a plain-language statement that analysis failed (without technical details), and a
   Retry Analysis action.
3. **Given** a submission that failed less than the cooldown ago, **When** the owner views it,
   **Then** the Retry Analysis action is unavailable and the screen states when it becomes
   available; it becomes available at that time without a page reload.
4. **Given** the cooldown has passed, **When** the owner retries, **Then** the submission goes
   back to `PENDING_ANALYSIS`, a new attempt is recorded as triggered by the owner, and the
   progress view is shown.
5. **Given** a retry request made before the cooldown has passed (for example a direct request
   that bypasses the screen), **When** it reaches the system, **Then** it is refused with the time
   at which retry becomes available, and nothing changes.
6. **Given** the owner retries the same failed submission twice at the same moment (two tabs or a
   double click), **When** both requests are handled, **Then** at most one new analysis runs and
   both requests report the submission's current state.
7. **Given** a submission that has already been retried the maximum number of times and failed
   again, **When** the owner views it, **Then** no Retry Analysis action is offered, the screen
   explains that the retry limit was reached and that they can copy their text into a new
   submission, and a retry request is refused.
8. **Given** a retry that succeeds, **When** the draft is ready, **Then** it is available to the
   owner only, and nothing is saved until the owner saves it.

---

### User Story 3 - See my submissions in progress (Priority: P2)

A signed-in user opens Pending AI submissions and sees every submission of theirs that is
waiting, being analysed, failed or ready for review, newest first, each with its status in words,
when it was submitted, and the start of its text. From there they open a submission to watch its
progress, retry it, or review its draft.

**Why this priority**: Users can leave while analysis runs and must be able to come back to their
work; it builds on User Stories 1 and 2.

**Independent Test**: Create submissions in each status (pending, processing, failed, ready,
saved) for one user and one submission for another user; confirm the list shows exactly the
first user's four unsaved submissions with correct statuses, and that each opens the right view.

**Acceptance Scenarios**:

1. **Given** a user with submissions in `PENDING_ANALYSIS`, `PROCESSING`, `FAILED`,
   `ANALYSIS_READY` and `SAVED`, **When** they open Pending AI submissions, **Then** they see the
   first four, newest first, and not the saved one.
2. **Given** another user's submissions exist, **When** the user opens the list or requests any
   of those submissions directly, **Then** they never see them; a direct request is answered as
   "not found" without revealing that the submission exists.
3. **Given** a user with no unsaved submissions, **When** they open the list, **Then** they see a
   friendly empty state with a link to Add Recipe.
4. **Given** more submissions than fit on one page, **When** the user moves through the list,
   **Then** further submissions are loaded page by page from the server.
5. **Given** the list is open while a submission is being analysed, **When** its status changes,
   **Then** the list shows the new status without the user reloading the page.

---

### User Story 4 - Analysis survives interruptions (Priority: P2)

If the application stops or hangs while a submission is being analysed, the submission is not
stranded: once the application is running again, the interrupted attempt is recorded and the
submission is analysed again automatically, up to a limit; beyond the limit it becomes `FAILED`
so the owner can retry.

**Why this priority**: No submission may ever be lost or stuck (NFR-REL-01), but interruptions are
rare compared with normal failures.

**Independent Test**: Leave a submission in `PROCESSING` with an expired claim, start the
recovery, and confirm the attempt is marked interrupted and the submission is analysed again;
repeat past the limit and confirm it becomes `FAILED` with the text intact.

**Acceptance Scenarios**:

1. **Given** a submission in `PROCESSING` whose analysis claim has expired, **When** recovery
   runs (periodically and at application start), **Then** the attempt is recorded as interrupted
   and the submission returns to `PENDING_ANALYSIS`.
2. **Given** a submission that has already been recovered the maximum number of times, **When**
   its claim expires again, **Then** it becomes `FAILED` with an "interrupted" failure recorded,
   and the owner can retry it as in User Story 2.
3. **Given** a stale analysis from an interrupted attempt finishes after the submission was
   recovered and claimed again, **When** it tries to store its result, **Then** its result is
   discarded and does not overwrite the newer attempt.

---

### Edge Cases

- **Empty or whitespace-only text**: Analyse Recipe is refused with a message; no submission is
  created.
- **Text longer than the maximum (10,000 characters)**: refused with a message stating the limit;
  the text the user typed stays in the field. Text is never silently truncated.
- **Text that describes no recipe at all** (for example "hello"): analysis either fails
  validation (no name or no steps can be produced), making the submission `FAILED`, or produces a
  draft with ambiguity notes; in neither case does the system invent ingredients, quantities or
  durations.
- **Text with no recognisable ingredients**: the draft may have an empty ingredient list with a
  note saying so; the user must add at least one ingredient before saving.
- **Double click on Analyse Recipe**: only one submission is created (NFR-REL-02).
- **Network failure while submitting**: the text stays in the field, a friendly error is shown,
  and the user can try again; the user can tell from the submissions list whether the earlier
  attempt was stored.
- **User leaves during analysis**: analysis continues; the submission appears in Pending AI
  submissions with its current status.
- **Analyzer returns a negative, fractional or non-numeric duration**: the output fails
  validation and the attempt is `FAILED`. A duration that is not stated in the text is never
  produced in the first place: the analyzer's accuracy rules (FR-010) forbid it and SC-006
  measures it; validation cannot detect it, because it does not compare output with the text.
- **Analyzer returns a classification other than Veg or Non-veg**, an empty name, no steps, or
  values beyond the size limits: the attempt fails validation and the submission is `FAILED`.
- **Analyzer takes longer than the analysis timeout**: the attempt is recorded as timed out and
  the submission is `FAILED`.
- **Retry or save on a submission in the wrong status** (for example retrying a ready submission
  or saving a failed one): refused with the current status; nothing changes.
- **Edits not yet saved when the user leaves the review screen**: the edits are lost, but the
  analysed draft remains, and the user can open the ready submission again to start over.
- **Session ends while reviewing**: saving is refused as signed out; after signing in again the
  user can reopen the ready submission.
- **Account deleted while a submission is being analysed**: the account, its submissions,
  attempts and recipes are removed; the in-flight analysis result is discarded without error.
- **Ingredient quantity or unit missing** (for example "salt"): saved with empty quantity and
  unit, or with "as required" only if the user wrote that.

## Requirements *(mandatory)*

### Functional Requirements

**Submission**

- **FR-001** (FR-AI-01): A signed-in user MUST be able to start recipe creation from one large
  free-text field with no template, and submit it with an action labelled **Analyse Recipe**.
- **FR-002** (NFR-SEC-04): The text MUST contain at least one non-whitespace character and at most
  10,000 characters. Text outside these limits MUST be refused with a message and MUST NOT create
  a submission.
- **FR-003** (FR-AI-02, BR-07, NFR-REL-01): The submitted text MUST be stored exactly as typed, as
  its own record separate from any analysis output, and stored durably before the user is told
  the submission was accepted and before analysis begins. It MUST never be changed by analysis,
  retries, edits, saving or recovery.
- **FR-004** (BR-01): Every submission MUST belong to the submitting user through their immutable
  internal identifier.

**Status model and processing**

- **FR-005** (FR-SUB-01, ADR-0007): Each submission MUST have exactly one of the statuses
  `PENDING_ANALYSIS`, `PROCESSING`, `FAILED`, `ANALYSIS_READY` or `SAVED`, and only these
  transitions are allowed:
  - new → `PENDING_ANALYSIS` (submit);
  - `PENDING_ANALYSIS` → `PROCESSING` (analysis starts);
  - `PROCESSING` → `ANALYSIS_READY` (valid output) or `FAILED` (any failure);
  - `PROCESSING` → `PENDING_ANALYSIS` (interrupted, automatic recovery within the limit) or
    `FAILED` (beyond the limit);
  - `FAILED` → `PENDING_ANALYSIS` (owner retry);
  - `ANALYSIS_READY` → `SAVED` (owner save).

  `SAVED` is final. Any other transition MUST be refused.
- **FR-006** (FR-AI-16, ADR-0007): Analysis MUST run in the background, separately from the
  user's request. Each submission MUST have at most one analysis running at a time, and a result
  from an attempt that is no longer current MUST be discarded.
- **FR-007** (FR-AI-16, ADR-0007): While a submission is `PENDING_ANALYSIS` or `PROCESSING`, the
  screen showing it MUST update its status automatically, checking less often the longer analysis
  takes, and stop checking once the status is no longer one of these two.

**Analyzer and output**

- **FR-008** (FR-AI-03, FR-AI-19): Analysis MUST be performed only by the deterministic fake
  analyzer, through the same contract a real provider will later implement. It MUST produce a
  draft with: recipe name; classification Veg or Non-veg; ingredients in order, each with name,
  quantity text and unit text as written by the user; numbered steps in the original order;
  preparation minutes or unspecified; cooking minutes or unspecified; servings as free text if
  mentioned (OD-09); and notes on ambiguous information.
- **FR-009** (FR-AI-19, ADR-0005): The same text and attempt context MUST always produce the
  same result from the fake analyzer. No paid or live AI service may be called.
- **FR-010** (FR-AI-04 to FR-AI-12, ADR-0009): The fake analyzer MUST follow the accuracy rules:
  it never invents ingredients, quantities or durations; it keeps vague and informal measures
  ("a little", "as required", "handful", "lemon-sized tamarind", "half a coconut", "medium
  onion", kg, g, litre, ml, tbsp, tsp, cup, glass, piece, cloves, pinch) exactly as written; it
  fills a duration only when the text states it explicitly; it never counts marination, soaking
  or resting as preparation time; it keeps the order of the steps and the techniques described;
  it may simplify wording without changing meaning; and it adds a note for each ambiguity it
  detects (for example an ingredient without a quantity, or a vague time such as "until golden").
- **FR-011** (ADR-0005): For testing and for manual exercise of the failure journey, the fake
  analyzer MUST be able to produce each failure category on purpose: invalid output, missing
  fields, unexpected format, empty response, partial response, provider error, rate limit and
  timeout. It MUST also be able to fail on a first attempt and succeed on a retry, so that
  journey §7.7 can be completed. This simulation MUST be controlled by a configuration setting,
  which the example configuration enables for local development.
- **FR-012** (FR-AI-14): Before a draft is offered, every analyzer result MUST be validated
  against a strict schema (required fields present, correct types, no unknown fields) and the
  business rules: classification is Veg or Non-veg; name is not blank; at least one step; each
  step and each ingredient name not blank; durations are whole numbers ≥ 0 or unspecified; and
  the size limits in FR-022 are respected.
- **FR-013** (FR-AI-15): Any analyzer failure, timeout, or result that fails validation MUST make
  the submission `FAILED` and record the failure category and details on the attempt. It MUST
  never lose or alter the original text. The analysis timeout MUST be a configuration setting.

**Retry and attempts**

- **FR-014** (FR-SUB-03): For a `FAILED` submission the owner MUST see the original text, a
  plain-language statement that analysis failed, and a **Retry Analysis** action while retries
  remain. Technical failure details MUST NOT be shown to the user.
- **FR-015** (FR-SUB-06): Retrying MUST be idempotent: simultaneous retries of the same submission
  MUST result in at most one new analysis, and every retry request MUST report the submission's
  current state.
- **FR-016** (FR-SUB-04, OD-03, NFR-SEC-05): An owner MUST NOT retry a submission until the
  cooldown has passed since its most recent failure. The cooldown is a configuration setting,
  60 seconds by default. The screen MUST show when retry becomes available, and the system MUST
  refuse an early retry with that time.
- **FR-017** (OD-03, NFR-SEC-05): An owner MAY retry a submission at most the maximum number of
  times, which is a configuration setting, 5 by default. Only owner retries count towards the
  maximum; automatic recoveries do not. When the maximum is reached the submission stays
  `FAILED` with its text visible, the Retry Analysis action is not offered, and retry requests
  are refused.
- **FR-018** (FR-SUB-07): Every analysis attempt MUST be recorded with: who or what triggered it
  (the owner's submission, the owner's retry, or automatic recovery), when it started and ended,
  its outcome (succeeded, failed, interrupted), and for failures the category and details.
  Attempts are kept as long as their submission exists.
- **FR-019** (NFR-REL-01, ADR-0007): Analysis that is interrupted (application stop, crash or
  hang) MUST be recovered automatically, both periodically and when the application starts: the
  attempt is recorded as interrupted and the submission returns to `PENDING_ANALYSIS`, up to a
  maximum number of automatic recoveries per submission; beyond that the submission becomes
  `FAILED`. The claim duration and the maximum number of recoveries MUST be configuration
  settings.

**Submissions list**

- **FR-020** (FR-SUB-02, NFR-PERF-01): The owner MUST be able to see their own submissions in
  `PENDING_ANALYSIS`, `PROCESSING`, `FAILED` and `ANALYSIS_READY`, newest first, each showing its
  status in words, submission time, and the beginning of its text, paged from the server.
  `SAVED` submissions are not listed.

**Review and save**

- **FR-021** (FR-AI-16, FR-SUB-08): For an `ANALYSIS_READY` submission the owner MUST see the
  draft as editable fields next to (or with access to) their original text. Only the owner can
  see the draft.
- **FR-022** (FR-AI-13, BR-09, OD-09): The owner MUST be able to edit every draft field, and to
  add, remove and reorder ingredients and steps. Rules applied on save:
  - name: required, at most 200 characters;
  - classification: required, Veg or Non-veg;
  - ingredients: at least 1 and at most 100; each has a name (required, at most 200 characters),
    quantity text and unit text (each optional, at most 100 characters);
  - steps: at least 1 and at most 100, each 1 to 2,000 characters, numbered in the order shown;
  - preparation and cooking minutes: each optional, a whole number from 0 to 10,080;
  - servings: optional free text, at most 100 characters;
  - notes on ambiguity: shown and editable during review as an aid only; they are NOT saved
    with the recipe (requirements §5 has no notes field).

  Missing optional fields MUST never block saving.
- **FR-023** (FR-AI-17, BR-08, BR-03, FR-PUB-01): A recipe MUST be created only when the owner
  explicitly saves a ready draft. Analysis, retries and recovery MUST never create, save or
  publish a recipe. Every saved recipe is private.
- **FR-024** (BR-02, requirements §5, ADR-0007): Saving MUST, in one all-or-nothing operation,
  move the submission from `ANALYSIS_READY` to `SAVED` and create the recipe with a stable
  identifier, the owner's internal identifier, the values from the review, creation and update
  times, and a link to its source submission. A second save of the same submission MUST NOT create
  a second recipe.
- **FR-025**: After saving, the user MUST see a confirmation that the recipe was saved and is
  private, with links to Add Recipe and Pending AI submissions.

**Authorization, privacy and errors**

- **FR-026** (BR-10, NFR-SEC-03, NFR-SEC-10): Every operation of this feature MUST require a
  signed-in user and MUST be authorized on the server against ownership. A request for another
  user's submission, draft or recipe MUST be answered as "not found".
- **FR-027** (NFR-SEC-04, ADR-0014): All input MUST be validated on the server, whatever the
  screens already check. Errors MUST use the project's standard error format with a stable error
  code per failure (for example text empty, text too long, retry cooldown active, retry limit
  reached, wrong status for this action, already saved, field invalid), and field-level problems
  MUST identify the field.
- **FR-028** (NFR-SEC-07, NFR-SEC-08): Submission text, draft contents and recipe contents MUST
  NOT be written to logs. Lifecycle events (submitted, analysis started, succeeded, failed with
  category, interrupted, retried, saved) MUST be logged with the submission identifier, the
  internal user identifier and the outcome.
- **FR-029** (FR-AUTH-17, BR-06, ADR-0011): Deleting an account MUST also remove all of the
  user's submissions, attempts and recipes in the same all-or-nothing operation as the account.

**Screens**

- **FR-030** (FR-NAV-03): The feature MUST provide these screens: Add Recipe; Pending AI
  submissions; a submission view that shows progress, failure and retry; and AI-generated recipe
  review. The signed-in landing page MUST link to Add Recipe (as a prominent action) and to
  Pending AI submissions.
- **FR-031** (§6.5, NFR-A11Y-01): The screens MUST use the Warm Cookbook design, consistent
  loading, empty and error states (including AI processing, AI failure and retry cooldown), in-app
  messages instead of browser alert dialogs, and work on mobile and desktop widths. They MUST meet
  WCAG 2.2 AA: labelled fields, errors shown next to and linked with their field and announced to
  assistive technology, status changes announced to assistive technology, keyboard access and
  visible focus, touch targets of at least 44 CSS px, and no information by colour alone.
- **FR-032** (NFR-REL-02): While Analyse Recipe, Retry Analysis or Save Recipe is in progress,
  the action MUST be disabled to prevent duplicate requests.

### Key Entities

- **Submission**: one recipe description a user asked to have analysed. Attributes: identifier;
  owner (internal user identifier); original text (immutable); status; time submitted; time of
  last status change; number of owner retries used; number of automatic recoveries used; the
  validated draft when ready; when the latest failure happened (for the cooldown). Removed with
  its owner's account.
- **Analysis attempt**: one run of the analyzer for a submission. Attributes: attempt number
  within the submission; trigger (submission, owner retry, automatic recovery) and who triggered
  it; start and end times; outcome (in progress, succeeded, failed, interrupted); failure
  category and details. Belongs to one submission.
- **Draft**: the validated structured result of a successful attempt, offered for review: name,
  classification, ordered ingredients (name, quantity text, unit text), ordered steps, preparation
  and cooking minutes (each optional), servings text (optional), ambiguity notes (review aid
  only, never copied to the recipe). It is never a recipe until saved.
- **Recipe**: a structured recipe the owner saved. Attributes: stable identifier; owner (internal
  user identifier); name; classification (Veg or Non-veg); ordered ingredients; ordered numbered
  steps; preparation and cooking minutes (each optional; total time is derived, not stored);
  servings text (optional); creation and update times; source submission. Always private in this
  feature. Removed with its owner's account.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A signed-in user can go from an empty Add Recipe screen to a saved recipe for the
  FR-AI-01 example text in under 2 minutes, and critical user journey §7.1 passes as an automated
  end-to-end test.
- **SC-002**: With the fake analyzer on a local machine, a submission's draft is shown on screen
  within 10 seconds of clicking Analyse Recipe in 95% of runs, without the user reloading.
- **SC-003**: In automated tests covering every failure category, interruption and retry, the
  original text of 100% of submissions is byte-for-byte identical to what was submitted.
- **SC-004**: When two retries of the same failed submission are sent at the same time, exactly
  one new analysis attempt is recorded in 100% of test runs; when two saves of the same draft are
  sent at the same time, exactly one recipe is created in 100% of test runs.
- **SC-005**: Critical user journey §7.7 (simulate AI failure, retry as the owner, save) passes as
  an automated end-to-end test.
- **SC-006**: For a set of at least 10 reference descriptions covering informal measures,
  explicit and missing durations, marination, Veg and Non-veg dishes, the fake analyzer produces
  zero invented ingredients, quantities or durations and keeps every measurement word as written.
- **SC-007**: 100% of analyzer results that break the schema or a business rule are rejected
  before a draft is offered, as shown by automated tests with one invalid case per rule.
- **SC-008**: No user can see or act on another user's submissions, drafts or recipes: 100% of
  cross-user requests in automated tests are answered as "not found".
- **SC-009**: After account deletion, none of the user's submissions, attempts or recipes remain,
  in 100% of test runs.
- **SC-010**: A search of all log output produced by the full automated test suite finds zero
  occurrences of any test submission text.
- **SC-011**: Automated accessibility checks report zero WCAG 2.2 AA violations on the new
  screens, and each can be completed using only the keyboard.

## Assumptions

- **Recording decisions**: the owner chose the OD-03, OD-06 and OD-09 answers on 2026-12-10. They
  are recorded as resolved in requirements §10 with the owner's approval.
- **Cooldown start**: the cooldown counts from the moment the most recent attempt failed, so a
  user always gets the full cooldown after seeing a failure.
- **Retry limit**: "5 retries" means 5 owner retries after the first analysis, so a submission
  can have up to 6 owner-triggered attempts plus any automatic recoveries. After the limit, the
  user starts a new submission with the same text.
- **Rate limiting of retries** (NFR-SEC-05): the per-submission cooldown and retry maximum are the
  rate limit for AI retries in the MVP; no separate per-user limit is added.
- **Submissions are not rate-limited** and have no per-user cap; the requirements ask for rate
  limiting only on login and retries. This can be added later if abuse appears.
- **No discarding of submissions**: no requirement lets a user delete or dismiss a submission, so
  it is not built. Failed submissions remain in the list until the account is deleted. If the
  owner wants a discard action, it needs a requirement first.
- **Text limit**: 10,000 characters is ample for a home recipe description and bounds analysis
  and storage cost. The draft and recipe size limits in FR-022 are reasonable defaults chosen for
  the same reason.
- **Upper bound for durations**: 10,080 minutes (one week) guards against nonsense values while
  allowing long slow-cooked or fermented dishes.
- **Ingredients required on save**: requirements §5 makes ingredients a required recipe field, so
  saving needs at least one ingredient; an analysed draft may still have none (the analyzer must
  not invent any), in which case the user adds them during review.
- **Unsaved edits**: edits in the review screen are kept only in the screen until saved; the
  analysed draft itself is stored, so leaving and returning shows the original draft again.
- **No recipe view yet**: after saving, the user cannot open the recipe until the My Recipes
  feature (§3.4) adds recipe lists and details. The confirmation and the `SAVED` status are the
  evidence of saving in this feature, and the journey §7.1 test checks the saved recipe through
  the system rather than a recipe screen.
- **Visibility**: because publishing is out of scope, every recipe of this feature is private.
  Whether a visibility value is stored now or added by the publishing feature is decided at
  planning, following the rule against unused columns.
- **Failure simulation in local development**: enabling failure simulation in the example
  configuration lets the owner and the end-to-end tests exercise journey §7.7 on a local run. It
  has no effect on submissions that do not ask for a failure.
- **Fake analyzer quality**: draft quality reflects simple rule-based parsing, not a real model
  (ADR-0005). The fake must handle the reference descriptions used in tests; for other text it
  produces a best-effort draft with ambiguity notes, or fails validation, but never invents data.
- **Raw analyzer output** may be kept on the attempt for diagnostics (requirements §5); it is
  never shown to users.
- **Navigation**: until the My Recipes feature adds full navigation, the signed-in landing page is
  where Add Recipe and Pending AI submissions are reached.
- **ADR-0007** states that cooldown and maximum attempts are OD-03; it will be updated to point to
  the resolved decision when the plan settles the configuration names.
