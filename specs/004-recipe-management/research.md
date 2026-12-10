# Research: Recipe Management

**Feature**: `004-recipe-management` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

Each section records a decision, why it was made, and what else was considered. No new
dependency is needed (R12). Everything uses what features 001–003 already put on the classpath:
Spring Boot 4.2, Spring Data JPA, `JdbcClient`, React 19, React Router 8.

## R1. Where the code lives

- **Decision**: All new backend code goes into the existing `recipe` capability package: the
  controller, the list, details, edit and delete use cases, and the DTOs. The `submission`
  package gets one small listener that deletes a source submission when its recipe is deleted
  (R6). The dependency direction stays `submission → recipe`, as feature 003 set it (003
  research R1).
- **Rationale**: Constitution I (capability packages). Recipe management is the `recipe`
  capability; 003 research R1 planned this.
- **Alternatives considered**: A new `myrecipes` package: it would split one capability in two.

## R2. List query: `JdbcClient` projection with whitelisted sort clauses

- **Decision**: `RecipeQueryRepository` runs the My Recipes query with `JdbcClient`. It reads only
  the card columns (`id`, `name`, `classification`, `prep_minutes`, `cook_minutes`,
  `updated_at`) and never loads ingredients or steps (NFR-PERF-02, no N+1):

  ```sql
  SELECT id, name, classification, prep_minutes, cook_minutes, created_at, updated_at
    FROM recipe
   WHERE owner_id = :ownerId
     AND (:classification IS NULL OR classification = :classification)
     AND (:q IS NULL OR strpos(lower(name), lower(:q)) > 0)
   ORDER BY <clause from RecipeSort>
   LIMIT :size + 1 OFFSET :page * :size
  ```

  The `ORDER BY` clause comes from a Java enum, never from request text:

  | `sort` | Enum | `ORDER BY` |
  |---|---|---|
  | `updated` (default) | `UPDATED` | `updated_at DESC, id DESC` |
  | `newest` | `NEWEST` | `created_at DESC, id DESC` |
  | `oldest` | `OLDEST` | `created_at ASC, id ASC` |
  | `name` | `NAME` | `lower(name) ASC, created_at ASC, id ASC` |

  The last `id` column makes every order total, so offset paging never repeats or skips a
  recipe while the data does not change (FR-004, SC-003). Fetching `size + 1` rows gives
  `hasMore` without a count query, as the submissions list does.
- **Rationale**: A projection with a dynamic filter and four fixed orders reads most clearly as
  SQL. The case-insensitive name order needs `lower(name)`, which Spring Data `Sort` cannot
  express without `JpaSort.unsafe`.
- **Alternatives considered**:
  - Spring Data JPA derived queries or JPA Specifications with `Pageable`: four sorts × optional
    filters gives either many methods or a Criteria builder; the `lower(name)` order needs unsafe
    sorts; entities would be loaded for a card view.
  - Keyset (cursor) paging: stable under concurrent edits, but the spec accepts shifting while
    paging (spec Edge Cases), and offset paging matches the submissions list.

## R3. Name search without pattern characters

- **Decision**: Search uses `strpos(lower(name), lower(:q)) > 0`: a plain substring test. Because
  it is not `LIKE`, `%`, `_` and `\` in the search text match themselves with no escaping
  (spec Edge Cases). The server strips the search text; an empty result counts as "no search".
  The limit is 200 code points (FR-018), counted as in 003 research R12. Text containing U+0000
  is refused (`INVALID`), because PostgreSQL text cannot hold it.
- **Rationale**: The simplest correct partial, case-insensitive match. `lower()` on both sides in
  the database avoids differences between Java and PostgreSQL case folding.
- **Alternatives considered**: `ILIKE '%' || :q || '%' ESCAPE '\'` with escaping in Java: the
  same result with escaping code that can be wrong.

## R4. Indexes and NFR-PERF-02 (owner decision)

- **Decision**: Migration `V6__recipe_list_indexes.sql` replaces `recipe_owner_idx` with three
  composite indexes, each leading with `owner_id`, one per sort order:
  - `recipe_owner_updated_idx (owner_id, updated_at DESC, id DESC)`
  - `recipe_owner_created_idx (owner_id, created_at, id)` (used backwards for `newest`)
  - `recipe_owner_name_idx (owner_id, lower(name), created_at, id)`

  The search and classification filters are checked on the owner's rows, reached through these
  indexes. **No trigram (`pg_trgm`) index is added.** A substring search can only use an index
  through trigrams, but My Recipes always searches within one owner's recipes. With the owner
  index that is at most a few thousand rows, which SC-002 (1,000 recipes, 1 s) measures.
  Searching across all users is Explore (FR-EXP-02). That feature should add `pg_trgm`, which
  ships with the official PostgreSQL image, together with a trigram index on public recipe names.
- **Owner decision**: NFR-PERF-02 lists "name search" among the indexed queries. This plan reads
  it as "the name search runs on an indexed path": the owner index narrows the rows first, and the
  trigram index waits for Explore, where it is needed. See plan, Owner decisions, item 3.
- **Rationale**: Constitution II (no speculative infrastructure). A trigram index on every
  recipe would be maintained on every write but would never be chosen by the planner for
  owner-scoped queries.
- **Alternatives considered**: Add `pg_trgm` now: it would be the first extension, and it would
  not speed up the owner-scoped search.

## R5. Edit: full replacement with an optimistic version

- **Decision**:
  - `PUT /api/v1/recipes/{id}` carries the full recipe content (the 003 `RecipeContent` shape)
    plus the `version` the screen loaded.
  - In one transaction, `RecipeService.update` does the following:
    1. Loads the recipe by `id` and `owner_id` (404 if either does not match).
    2. Compares the versions, refusing a mismatch with **409 `RECIPE_VERSION_CONFLICT`**.
    3. Normalises and validates the content with the existing `RecipeContentRules` in `SAVE` mode
       (FR-010; the same rules and field paths as 003).
    4. Calls `Recipe.update(content, now)`, which replaces the scalar fields and both element
       collections and sets `updated_at` from the injected `Clock`.
    5. Flushes.
  - Hibernate's `@Version` check (`… WHERE id = ? AND version = ?`) still catches two edits that
    both passed step 2 at the same time. The losing transaction's `OptimisticLockingFailureException`
    is mapped to the same 409 (SC-005).
  - `id`, `owner_id`, `source_submission_id` and `created_at` are `updatable = false` already.
- **Rationale**: ADR-0011 ("a stale edit fails with a conflict"); Constitution VI. Sending the
  version in the body is the simplest scheme for a JSON client. A full replacement matches the
  edit screen, which always sends every field.
- **Alternatives considered**:
  - `ETag` / `If-Match` with 412: more HTTP-idiomatic, but needs header plumbing on both sides
    for the same guarantee. The body member keeps the version next to the content it protects.
  - `PATCH` with partial content: the screen never sends partial content.
  - Pessimistic lock while editing: impossible across a user's think time.

## R6. Delete: lock, delete, and remove the source submission in the same transaction

- **Decision**: In one transaction, `RecipeService.delete(ownerId, id)` does the following:
  1. `findByIdAndOwnerIdForUpdate` locks the recipe row (`@Lock(PESSIMISTIC_WRITE)`, i.e.
     `SELECT … FOR UPDATE`), as ADR-0011 requires. A missing or foreign recipe → 404
     `RECIPE_NOT_FOUND`.
  2. `recipes.delete(recipe)` and `recipes.flush()`. The recipe's ingredient and step rows go
     with it.
  3. Publishes `RecipeDeleted(recipeId, ownerId, sourceSubmissionId)` through Spring's
     `ApplicationEventPublisher`.
  4. `submission.SourceSubmissionCleanup` (a synchronous `@EventListener`, so it runs in the
     same thread and transaction) executes
     `DELETE FROM submission WHERE id = :sourceSubmissionId AND owner_id = :ownerId`.
     `analysis_attempt` rows cascade (V4 `ON DELETE CASCADE`).

  If anything throws, everything rolls back (FR-015, SC-006).
  - The flush in step 2 is required: `recipe.source_submission_id` references `submission` with
    `NO ACTION`, so the recipe row must be gone before the submission row is deleted.
  - A second, simultaneous delete waits on the row lock, then finds nothing and answers 404
    (spec US4 scenario 5).
- **Rationale**:
  - ADR-0011 "Delete recipe": lock, verify ownership, delete, publish an internal event.
  - The event keeps `recipe` from depending on `submission`, which would create a package cycle,
    because `submission` already calls `RecipeService` to save.
  - Later features attach to the same event: bookmarks cascade by foreign key (ADR-0011), and the
    photo feature's after-commit file deletion is a `@TransactionalEventListener(AFTER_COMMIT)`
    on the same event.
- **ADR impact**: ADR-0011's "Delete recipe" section does not mention the source submission.
  Deleting it is the owner's decision from the spec (Clarifications 2026-12-10). A dated note on
  ADR-0011 is proposed for owner approval (plan, Owner decisions, item 1).
- **Alternatives considered**:
  - Change `recipe_source_submission_fk` and delete the submission so the recipe cascades: the
    use case would then start in `submission`, and "delete a recipe" would be modelled as
    "delete a submission".
  - `RecipeService` deletes the submission row with its own SQL: one capability writing another's
    table.
  - Keep the submission: rejected by the owner in the spec.

## R7. Not found and ownership

- **Decision**: Every recipe statement includes `owner_id = :currentUserId`. A missing recipe, a
  recipe of another user and a malformed ID all answer **404 `RECIPE_NOT_FOUND`** (FR-017,
  SC-007), like 003 research R14.
- **Rationale**: NFR-SEC-03, NFR-SEC-10, BR-10; no existence oracle.

## R8. Total time is computed on read

- **Decision**: The API returns `totalMinutes`, computed when a response is built:
  `prep + cook` when both are non-null, otherwise `null`. It is never stored (BR-09). The list
  card and the details screen show `null` as "Not specified" (FR-008).
- **Rationale**: One place computes the rule, and it is unit-tested. The screens only format it.
  0-minute values count as specified (spec Edge Cases).

## R9. Logging

- **Decision**: A `RecipeEventLog` (logger `cooknote.recipe`) mirrors `SubmissionEventLog`. Its
  inputs are an event (`RECIPE_UPDATED`, `RECIPE_UPDATE_CONFLICT`, `RECIPE_DELETED`), the recipe
  ID and the internal user ID. `SubmissionEventLog` gains `SOURCE_SUBMISSION_DELETED` (with the
  submission ID). Neither log can take a name, any content or the search text (FR-019).
  `SensitiveLoggingIT` is extended with a unique marker in a recipe name, in edited content and in
  a search (SC-009).
- **Rationale**: NFR-SEC-08; same pattern as 002 and 003.

## R10. Screens, routes and the signed-in layout

- **Decision**:
  - **Routes**:
    - `/` is My Recipes (it replaces the temporary landing page, FR-020).
    - `/recipes/:id` is Recipe details.
    - `/recipes/:id/edit` is Edit recipe.
    - `/recipes/new` stays Add Recipe. React Router ranks the static segment above `:id`.
  - **Layout**: all signed-in routes are nested under one layout route
    (`RequireAuth` → `SignedInLayout` → `<Outlet/>`). The layout renders a "Skip to content"
    link and the `AppNav`, so each page no longer repeats `RequireAuth`.
  - **`AppNav` (FR-021)**:
    - Destinations: **My Recipes** and **Account**, plus a prominent **Add Recipe** action.
    - On mobile widths it is a bottom bar: the destinations with icon and text, and Add Recipe
      as a raised central button.
    - On desktop widths it is a top bar with the same items.
    - `aria-current="page"` marks the active destination.
    - Explore, Saved and Profile are added by their own features.
  - **Other moves**:
    - **Pending AI submissions** is linked from My Recipes (and from the existing submission
      screens), not from the navigation, because FR-NAV-01 allows only four destinations.
    - **Log out** moves from the old landing page to Account settings.
  - **URL state**: search, filter and sort live in the URL (`/?q=…&type=veg&sort=name`, through
    `useSearchParams`). Typing replaces the history entry, so Back does not step through
    keystrokes. Default values are left out of the URL (FR-006).
  - **Debounce**: a hand-written `useDebouncedValue` hook (300 ms).
  - **Paging**: a **Load more** button, pages of 20, as in the submissions list (003 research
    R18). Returning from details reloads page 1 with the same query. The spec keeps the query, not
    the scroll position.
- **Rationale**: FR-NAV-01–03, FR-006, FR-020, FR-021. A layout route removes repetition and is
  the natural place for the navigation and the skip link (WCAG 2.4.1).
- **Alternatives considered**: My Recipes at `/recipes` with `/` redirecting: one more route for
  no user benefit. Infinite scroll: needs an accessible fallback anyway (FR-EXP-07 asks this of
  Explore).

## R11. Delete confirmation dialog

- **Decision**: `DeleteRecipeDialog` uses the native `<dialog>` element opened with
  `showModal()`.
  - The browser makes the rest of the page inert, keeps focus inside, and closes it on Escape.
  - Initial focus goes to **Cancel**, the safe choice. On close, focus returns to the **Delete**
    button that opened it (FR-023).
  - The dialog is labelled by its heading and described by the FR-REC-05 text (FR-014). The text
    is shown unchanged, as the owner decided.
  - **Delete recipe** shows "Deleting…" and is disabled while the request runs (FR-024).
  - Component tests stub `showModal` and `close` where jsdom lacks them.
- **Rationale**: The platform dialog gives the modal focus behaviour without a library, and it is
  an in-app dialog, not a browser `confirm()` (§6.5).
- **Alternatives considered**: A hand-rolled modal with a focus trap: more code and easier to get
  wrong. A separate confirmation page, as account deletion uses: account deletion needs a
  password field, but recipe deletion is a single confirmation, which a dialog suits.

## R12. Sharing the recipe editor with the review screen

- **Decision**: Move `IngredientListEditor`, `StepListEditor` and `rowList` from
  `features/submissions/` to `components/recipe-editor/`, and extract from `ReviewPage`:
  - a `RecipeContentFields` component: name, classification, ingredients, steps, minutes and
    servings, with the live region;
  - `recipeForm.ts`: `parseMinutes`, `emptyToNull`, `toRecipeContent` and the field order for
    the error summary.

  `ReviewPage` keeps the notes editor and its own save. `EditRecipePage` uses the same fields with
  the recipe's values. Behaviour and tests of the review screen are unchanged; its tests move or
  are adjusted to the new import paths.
- **No new dependencies.** Debounce, the dialog and the navigation are hand-written.
- **Rationale**: FR-010 requires the same rules as review, and one editor guarantees the same
  behaviour and accessibility (Constitution II, no duplication).

## R13. Recipe saved confirmation

- **Decision**: The `SAVED` view of `/submissions/:id` (003) says "Recipe saved. Only you can see
  it." and links to **View recipe** (`/recipes/{recipeId}`, already in `SubmissionResponse`) and
  **My Recipes** (`/`), as well as Add another recipe (FR-022).
- **Rationale**: The submission response already carries `recipeId`; no API change is needed.
