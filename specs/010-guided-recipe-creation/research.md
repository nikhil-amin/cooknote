# Research: Guided Recipe Creation with Background AI Review

**Feature**: [spec.md](spec.md) | **Plan**: [plan.md](plan.md) | **Date**: 2026-12-13

Every decision below builds on the code of features 003, 008 and 009. Nothing new is added to
either project's dependencies. The term **entry** in the spec is the existing `submission` row; the
code keeps the name `submission`.

## R1. Storing the three texts (FR-001, FR-002, FR-006, BR-07)

**Decision**: in migration `V12`, rename `submission.original_text` to `method_text` and add
`title varchar(200)` and `ingredients_text text`. Both are nullable, but only for entries created
before this feature. A check makes them both null or both set, and a length check covers each of
the three: title 1–200, ingredients 1–5,000, method 1–10,000 code points. The API refuses blank
text, as it does today. The `submission_immutable_columns` trigger is replaced:

- `owner_id` and `planned_recipe_id` (R4) can never change.
- The three texts may change only when the old status is `PENDING_ANALYSIS` or `FAILED`.

So BR-07 as amended is enforced by the database, not only by the service.

**Rationale**: renaming keeps every existing text in place without copying it. Three columns, not
one combined text, let the form show each field back exactly as it was typed (FR-012), and let the
admin show them separately (FR-019).

**Alternatives**: one JSON column (rejected: no per-field length checks, and text would be stored
in a document, contrary to requirements §5). Keeping `original_text` and adding `method_text`
(rejected: two sources of truth).

## R2. Optimistic version for edits (FR-013, spec US2 scenario 8)

**Decision**: add `submission.version integer NOT NULL DEFAULT 0`. Every edit sends the version it
was loaded with, and the update is one conditional statement:

```sql
UPDATE submission SET title = :title, ingredients_text = :ing, method_text = :method,
       version = version + 1, … (from FAILED also: status = 'PENDING_ANALYSIS', retry_count + 1,
       next_attempt_trigger = 'OWNER_RETRY', next_attempt_triggered_by = :owner)
 WHERE id = :id AND owner_id = :owner AND version = :version
   AND (status = 'PENDING_ANALYSIS' OR (status = 'FAILED' AND retry_count < :maxRetries))
```

If zero rows change, the service reads the row again to report why:
- 409 `SUBMISSION_LOCKED` while `PROCESSING`;
- 409 `SUBMISSION_ALREADY_SAVED` with `recipeId`;
- 409 `RETRY_LIMIT_REACHED`;
- 409 `SUBMISSION_VERSION_CONFLICT` for a stale version;
- 404 for an unknown entry or someone else's.

**Race with the claim**: the poller claims with `FOR UPDATE SKIP LOCKED`, so it skips a row that an
edit is holding. If the claim commits first, PostgreSQL re-checks the edit's `WHERE` against the
row as the claim left it (`PROCESSING`), and the edit changes nothing. Either way the edit and the
analysis never mix: analysis uses exactly the text it claimed (FR-007).

**Alternatives**: a JPA `@Version` (rejected: the table is accessed with `JdbcClient` and conditional
SQL throughout, per ADR-0007). Last write wins (forbidden by Constitution VI).

## R3. Automatic save on success (FR-007, FR-008, BR-08, Constitution V 2.0.0)

**Decision**: `AnalysisWorker.completeReady` becomes `completeSaved`.

1. Outside any transaction: the validated `Draft` becomes `RecipeContent` with
   `name = title.strip()` when the entry has a title. Entries from before this feature have none
   and keep the analyzer's name. The content is then checked with
   `RecipeContentRules.validate(..., Mode.SAVE)`.
2. If that check fails (for example, no ingredient was recognised), the attempt fails with
   category `RULE_VIOLATION` and a detail listing only field paths and codes. No recipe is made, and
   the owner sees Needs attention.
3. Otherwise, one short transaction:
   - a fenced `UPDATE submission SET status = 'SAVED' … WHERE id = ? AND status = 'PROCESSING'
     AND attempt_count = ?`;
   - `RecipeService.createFromAnalysis(ownerId, submissionId, plannedRecipeId, content, now)`, which
     is private by construction;
   - `PhotoService.promoteSubmissionPhoto(submissionId, recipeId, now)` (R5);
   - the attempt is finished as `SUCCEEDED`.

   Zero rows from the fenced update means a stale result. It is discarded, and nothing is created.

**Draft storage**: the `draft` column is dropped. The analysis output is used directly inside the
completion. Requirements §5 allows keeping raw output for diagnostics, but does not require it
(Constitution II).

**Rationale**: one transaction makes "submission SAVED" and "recipe exists" inseparable. The
existing attempt-number fence already prevents double saves (ADR-0007 as amended).

## R4. Reserving the recipe ID at submission (FR-009)

**Decision**: add `submission.planned_recipe_id uuid NOT NULL UNIQUE`, generated when the entry is
created. The recipe created on success uses this ID: `Recipe.create` takes the ID as a parameter.
Photo files are written from the start under `{owner}/{planned_recipe_id}/{photoId}-{variant}.webp`,
the layout feature 008 already uses. When the recipe is created, no file moves or is renamed.

**Rationale**: file operations cannot be part of the database transaction (ADR-0011). Without a
reserved ID, every success would need a rename after commit, and an orphan cleanup on failure. With
it, success touches database rows only.

**Alternatives**: a separate folder per submission plus a move after commit (rejected: a crash
between the commit and the move leaves a recipe photo with missing files). A flat `{owner}/{photoId}`
layout (rejected: it changes feature 008's storage and sweeper).

## R5. The photo of an unfinished entry (FR-003, FR-009, FR-013, FR-020, FR-024)

**Decision**: a new table `submission_photo`, owned by the `photo` package:

| Column | Notes |
|---|---|
| `submission_id` | Primary key; cascades from `submission` |
| `id` | Photo ID, unique |
| `width`, `height` | |
| `created_at` | |

It has the same shape as `recipe_photo`. `PhotoService` gains:
- `attachToNewSubmission`, `replaceOnSubmission` and `removeFromSubmission`. Each runs in the
  caller's transaction: files first, then the row; released files are removed after commit
  (feature 008's `PhotoFilesWritten` and `PhotoFilesReleased`);
- `promoteSubmissionPhoto`: inside the success transaction, inserts the `recipe_photo` row with the
  same photo ID, size and time, and deletes the `submission_photo` row.

**Serving**: `GET /api/v1/photos/{photoId}/{variant}` also looks in `submission_photo`. Such a photo
is served only to the entry's owner, with private caching. Every refusal stays the same 404
`PHOTO_NOT_FOUND`. Administrators never get it (FR-019).

**Sweeper**: `existsFor(photoId, folderId, ownerId)` is true if either table holds the photo. For
`submission_photo`, the folder must equal the entry's `planned_recipe_id`.

**Deletion**:
- An entry deleted by its owner: the row cascades, and `PhotoFilesReleased` removes the files after
  commit.
- Account deletion: unchanged. `storage.deleteOwner` already removes every file of the owner.

**Image work** (validation and WebP conversion) happens before any transaction, as in feature 008.
A refused photo creates or changes nothing (FR-003).

## R6. API shape (FR-001 to FR-005, FR-012 to FR-015, FR-024)

**Decision** (details in [contracts/submissions-api.md](contracts/submissions-api.md)):

| Endpoint | Change |
|---|---|
| `POST /api/v1/submissions` | `multipart/form-data` with an `entry` JSON part `{title, ingredients, method}` and an optional `photo` part. `application/json` with the same body stays accepted, for clients without a photo |
| `GET /api/v1/submissions` | Lists unfinished entries for the In review group. Each item has a title (legacy entries: a preview of the method), status, thumbnail photo, `submittedAt` |
| `GET /api/v1/submissions/{id}` | Returns the three texts, `version`, `photo`, an `editable` flag and a `lockReason` |
| `PUT /api/v1/submissions/{id}` | **New**. Multipart: an `entry` part `{title, ingredients, method, version, removePhoto}` and an optional `photo` part. Text and photo change in one transaction (R2, R5) |
| `DELETE /api/v1/submissions/{id}` | **New**. 204, or the R2 conflicts |
| `POST /api/v1/submissions/{id}/retry` | Unchanged |
| `POST /api/v1/submissions/{id}/recipe` | **Removed**, both the JSON and the multipart variant (FR-018). It answers 404 like any unknown path |

**Rationale**: one `PUT` for text and photo means a single **Save changes** action, so the analysis
can never start halfway through an edit. The JSON variant of create keeps API tests and the
end-to-end helpers simple.

## R7. Editing a failed entry counts as a retry (FR-014, FR-015)

**Decision**: an edit that moves `FAILED → PENDING_ANALYSIS` sets `retry_count + 1`, trigger
`OWNER_RETRY` and `triggered_by = owner`, which is what a retry records. It does not check the
cooldown (`last_failed_at`). At the limit, the edit is refused with `RETRY_LIMIT_REACHED`, and
`GET` answers `editable: false, lockReason: "RETRY_LIMIT_REACHED"`. An edit of a
`PENDING_ANALYSIS` entry leaves `retry_count` and the trigger as they were.

**Rationale**: this matches the clarifications exactly, and reuses the attempt tracking of
FR-SUB-07 without a new trigger value.

## R8. Deleting an unfinished entry (FR-024, FR-SUB-09)

**Decision**: `DELETE FROM submission WHERE id = :id AND owner_id = :owner AND status IN
('PENDING_ANALYSIS','FAILED')`. Attempts and `submission_photo` go by cascade, and the photo files
go after commit.
- Zero rows: the service reads the row again, then answers 409 `SUBMISSION_LOCKED`, 409
  `SUBMISSION_ALREADY_SAVED`, or 404.
- A delete and a claim at the same moment are serialized by the row lock: the claim skips a locked
  row, and the delete re-checks the status after a claim.
- Admin retries of a deleted entry find nothing (404), as for account deletion today.

No version is needed: deleting stale content is what the owner asked for, and the confirmation
names the entry. **Event log**: `ENTRY_DELETED` (IDs only).

## R9. Analyzer contract (FR-008, FR-025; contracts/analyzer-contract.md)

**Decision**:
- `AnalysisRequest(@Nullable String title, @Nullable String ingredients, String method,
  int attemptNumber)`. `toString` still never includes text.
- The output schema loses the `notes` member. `DraftValidator` now refuses `notes` like any unknown
  member, and `Draft` has no notes.

**FakeRecipeAnalyzer** (still the only implementation, ADR-0005):
- **name**: the title when given. Otherwise the existing first-line detection, for legacy entries.
- **ingredients**: read from the Ingredients text when given, one ingredient per non-blank line.
  Quantity and unit are taken with the existing patterns, and the rest of the line is the name.
  When nothing is recognised, the whole line is the name (copied, never invented, FR-AI-06).
  Legacy entries keep the existing word-list detection over the method.
- **steps, durations, servings, classification**: as today. Steps come from the Method text.
  Classification reads all three texts.
- **failure simulation**: `#fake:<mode>[-once]` lines are still recognised. They are looked for in
  the Method field, so existing tests and the end-to-end failure journeys keep their mechanism.

**Rationale**: the contract stays provider-neutral. A future real provider gets the same three
texts the user wrote.

## R10. Migration of existing data (spec Edge Cases)

**Decision**: `V12__guided_recipe_creation.sql`, in one transaction (Flyway default):

1. Add the new columns. Backfill `planned_recipe_id`: the saved recipe's ID for `SAVED` rows,
   `gen_random_uuid()` for the rest. Then set it `NOT NULL UNIQUE`.
2. For each `ANALYSIS_READY` row whose draft has at least one ingredient:
   - insert a `recipe` (ID = `planned_recipe_id`, name and values from the draft, `PRIVATE`, version
     0, created and updated now);
   - insert its `recipe_ingredient` and `recipe_step` rows from the draft arrays
     (`jsonb_array_elements … WITH ORDINALITY`, positions from 0, as `@OrderColumn` expects);
   - set the row to `SAVED`.

   An `ANALYSIS_READY` row with zero ingredients cannot become a valid recipe. It becomes `FAILED`
   with category `RULE_VIOLATION`, so its owner sees Needs attention and can delete it or retry it.
3. Drop the `draft` column and its check. Narrow the status check to the four statuses. Replace the
   immutability trigger (R1).
4. Create `submission_photo`.

Legacy photos do not exist: feature 008 attached photos only at save time.

**Rationale**: drafts were validated when they were stored, so they meet the recipe limits, except
for the zero-ingredient case, which is handled above. Doing this in SQL keeps the migration
self-contained and runs it exactly once. A Java runner would be extra code that lives forever
(Constitution II).

## R11. My Recipes: the In review group and the visibility switch (FR-010, FR-011, FR-017)

**Decision**:
- `MyRecipesPage` loads `GET /submissions?size=20` next to the recipe list. When entries exist, and
  no search or Veg/Non-veg filter is active, it shows an **In review** group above the list. More
  than 20 entries show a **Show more** button, which pages with `page`/`size` (NFR-PERF-01).
- **Polling**: while any listed entry is `PENDING_ANALYSIS` or `PROCESSING`, the group polls with
  `usePolling`. It starts at 1 s, backs off by 1.5×, and is capped at **5 s** for this page
  (SC-002: visible within 10 s). When an entry leaves the open list, the recipe list reloads its
  current page, so the new private recipe card appears without a reload (FR-011). Polling stops
  when nothing is open.
- **Recipe cards** get a `VisibilitySwitch`. It is a button that shows "Private" or "Public" in
  words, and its accessible name starts with that word (WCAG 2.5.3). It calls the existing `PUT /recipes/{id}/visibility`, and
  reuses `MakePrivateDialog` with the FR-PUB-05 wording. After a failure, the card shows the
  server's real value and an inline error (spec US3 scenario 4).
- In review cards are links to `/in-review/:id`. Each shows the title, the thumbnail and the status
  word, never colour alone.
- **Empty state**: with no recipes but some entries, only the In review group shows, with no "no
  recipes yet" message.
- After **Add recipe**, the page shows the flash notice: "Your recipe will appear here, private,
  once the AI has reviewed it." It uses the existing `useNavigationNotice`.

## R12. Screens and routes (FR-004, FR-012, FR-018)

**Decision** (details in [contracts/ui-screens.md](contracts/ui-screens.md)):

| Route | What it is |
|---|---|
| `/recipes/new` | The new Add Recipe form |
| `/in-review/:id` | **New**. The same form, prefilled |
| `/submissions` | Redirects to `/` |
| `/submissions/:id` and `/submissions/:id/review` | Redirect to `/in-review/:id` |

`/in-review/:id`:
- **Editable** when `editable` is true: **Save changes** and **Delete**, plus **Retry** for a
  failed entry with retries left.
- **Read-only** with an explanation while `PROCESSING` or at the retry limit (Delete is still
  offered at the limit).
- Polls while `PENDING_ANALYSIS` or `PROCESSING`. When the entry is `SAVED`, it replaces the URL
  with `/recipes/{recipeId}`. A 404 shows the existing not-found view.

Both pages share one new `RecipeEntryForm` component (`features/submissions`), with three labelled
textareas, the existing `PhotoPicker`, and field errors from the problem details.

**Removed frontend modules**: `ReviewPage`, `SubmissionsPage`, `SubmissionPage`, `NotesEditor`, and
their tests and CSS. `RetryCountdown` and `usePolling` stay. The recipe editor in
`components/recipe-editor` stays for the edit page.

## R13. Admin area (FR-019, spec US4)

**Decision**:
- `AdminQueryRepository`: status lists, filter and `lockForAdmin` drop `ANALYSIS_READY`.
- List preview: the title, or the first 120 code points of the method for legacy entries.
- Details: `originalText` becomes `title`, `ingredients` and `method`, the first two nullable for
  legacy entries.
- The dashboard's "pending" (`PENDING_ANALYSIS` + `PROCESSING`) and "failed" figures keep their
  meaning.
- The admin retry is unchanged. Its success now runs the R3 completion, which creates the owner's
  private recipe (FR-SUB-08 as amended). No query reads `submission_photo`.
- The admin frontend shows three labelled blocks of text.

## R14. Tests and end-to-end journeys (FR-023, SC-001 to SC-006)

**Decision**:

**Backend unit tests**:
- `SubmissionStatus` transitions;
- the entry text rules;
- `FakeRecipeAnalyzer` with three inputs, including line-per-ingredient parsing and title use;
- `DraftValidator` without notes;
- the completion's content building.

**Backend integration tests** (Testcontainers):
- create (JSON and multipart);
- edit (pending, failed, processing refused, stale version, limit);
- delete (each status);
- automatic save with and without a photo;
- a stale result discarded after an edit;
- the claim racing an edit (two threads);
- serving a submission photo (owner only, admin 404);
- the sweeper keeping files that belong to entries;
- admin retry creating the recipe;
- the V12 migration on seeded legacy rows (ready, zero-ingredient ready, failed, saved);
- the trigger refusing a text change while `PROCESSING`.

**Frontend component tests**: `RecipeEntryForm`, `AddRecipePage`, `InReviewPage` (each lock
reason), the In review group and polling, `VisibilitySwitch`, the redirects.

**End-to-end**:
- `ai-recipe-journey.spec.ts` rewritten for amended journey 1;
- `ai-failure-retry.spec.ts` (journey 7) and `admin-retry.spec.ts` (journey 8) moved to the new
  screens;
- `recipe-photos.spec.ts` adds a photo on the create form;
- `e2e/helpers.ts` gets `createRecipe(page, {title, ingredients, method})`, which adds the recipe
  and waits for its card, and every journey uses it.

**Rationale**: Constitution III. Every journey must still pass (SC-006).

## R15. Logging and audit (FR-021, NFR-SEC-08)

**Decision**: `SubmissionEventLog` gains `ENTRY_EDITED`, `ENTRY_DELETED` and `RECIPE_CREATED`, and
drops `RECIPE_SAVED`. Each event logs IDs, status and attempt number only. The `toString` of every
request and row record keeps excluding text. Audit entries are unchanged: owner actions were never
audited, and admin retries stay audited.
