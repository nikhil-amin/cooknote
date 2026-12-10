# Research: AI Recipe Creation

**Feature**: `003-ai-recipe-creation` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

Each section records a decision, why it was made, and what else was considered. No new
dependency is needed in this feature (R16); everything below uses libraries already on the
classpath from features 001 and 002 (Spring Boot 4.2, Spring Data JPA, Spring JDBC, Jackson 3,
React 19, React Router 8).

## R1. Capability packages

- **Decision**: Two new backend capability packages:
  - `submission`: submitting, listing, status, retry, attempts, the background analysis
    (poller, worker, recovery), the analyzer contract, the fake analyzer and output validation
    (sub-package `submission.analysis`), and the save endpoint.
  - `recipe`: the `Recipe` entity, its repository and `RecipeService.createFromReview(...)`,
    which the submission save use case calls inside its transaction.

  Dependency direction is `submission → recipe`, never the reverse. Shared content rules (name,
  ingredient and step limits) live in `recipe.RecipeContentRules`, because they are rules of a
  recipe; the draft validator in `submission.analysis` uses them too.
- **Rationale**: Constitution I (organise by capability). Recipe management (feature 004) will
  grow `recipe` without touching submissions; admin retry (admin feature) will call
  `submission` services.
- **Alternatives considered**: One `ai` package containing recipes too: recipes outlive
  submissions and get their own features, so they would have to be moved later.

## R2. Persistence style: JDBC for the job table, JPA for recipes

- **Decision**:
  - **Submissions and attempts** use Spring's `JdbcClient` with hand-written SQL.
  - **Recipes** use a JPA entity (`Recipe`) with two ordered `@ElementCollection`s
    (ingredients and steps, each with an `@OrderColumn`) and an `@Version` column.

  Both run in the same transaction through the existing `JpaTransactionManager`, which exposes
  its connection to JDBC code (as `AccountSessions` already does in 002).
- **Rationale**:
  - The job table is driven by statements JPA expresses poorly: `FOR UPDATE SKIP LOCKED`
    claims, conditional `UPDATE … WHERE status = ? AND attempt_no = ?` fencing that must report
    the affected row count, and `RETURNING`. ADR-0007 specifies these statements directly.
  - The draft is stored as `jsonb` (R6). Writing it with `?::jsonb` from JDBC avoids relying on
    Hibernate's JSON mapping with Jackson 3, which would be a new integration to prove.
  - The recipe is ordinary relational data with children and an optimistic-lock version
    (ADR-0011), which is what JPA does well, and feature 004 will edit it.
- **Alternatives considered**:
  - JPA for submissions with `@Lock(PESSIMISTIC_WRITE)` and a `SKIP_LOCKED` hint: works on
    PostgreSQL but hides the exact SQL that ADR-0007's correctness argument depends on.
  - JDBC for recipes: more mapping code now, and feature 004 would want JPA for editing anyway.

## R3. Background processing: scheduled poller and bounded executor

- **Decision**:
  - `@EnableScheduling` (new, in `shared/config/SchedulingConfig`).
  - `AnalysisPoller` runs every second (fixed delay). It asks `AnalysisWorker` to claim up to
    the number of free executor slots and hands each claimed submission to a dedicated
    `ThreadPoolTaskExecutor` named `analysisExecutor` with **2 threads** and no queue beyond the
    claimed rows. Claiming only what can run immediately keeps unclaimed rows `PENDING_ANALYSIS`
    (visible as waiting) and leaves them for other instances.
  - The 1-second interval and the pool size are constants, not settings (Constitution II: no
    premature configurability). They are ample for a local MVP.
  - A test-only property `cooknote.analysis.poller-enabled` (default `true`, `false` in the
    `test` profile) lets integration tests drive claim, analyse and complete deterministically
    through `AnalysisWorker.runOnce()`; one integration test enables the poller to prove the
    end-to-end background path. It is not an environment variable and is not in `.env.example`.
- **Rationale**: ADR-0007 (scheduled poller, bounded concurrency, no broker). A fixed small
  pool is the simplest bound.
- **Alternatives considered**:
  - Start analysis directly from the submit request on an executor: loses work on crash and
    bypasses the claim/lease model.
  - `LISTEN/NOTIFY` to avoid polling latency: extra moving parts; 1-second polling meets SC-002.
  - Spring Batch, Quartz, JobRunr: rejected in ADR-0007.

## R4. Claim, complete, fence, retry and save statements

- **Decision** (columns in [data-model.md](data-model.md)):
  - **Claim** (one short transaction):
    ```sql
    UPDATE submission s
       SET status = 'PROCESSING', attempt_count = s.attempt_count + 1,
           lease_expires_at = :now + :lease, status_changed_at = :now
     WHERE s.id IN (SELECT id FROM submission
                     WHERE status = 'PENDING_ANALYSIS'
                     ORDER BY created_at
                     LIMIT :n FOR UPDATE SKIP LOCKED)
    RETURNING s.id, s.owner_id, s.original_text, s.attempt_count,
              s.next_attempt_trigger, s.next_attempt_triggered_by
    ```
    followed by one `INSERT INTO analysis_attempt` per returned row (outcome `IN_PROGRESS`).
  - **Analyse**: outside any transaction (R5).
  - **Complete** (one short transaction): `UPDATE submission SET status = 'ANALYSIS_READY',
    draft = :draft::jsonb, lease_expires_at = NULL … WHERE id = :id AND status = 'PROCESSING'
    AND attempt_count = :attemptNo` (or the `FAILED` variant that also sets `last_failed_at` and
    `last_failure_category`). If **zero rows** are updated, the result is discarded and logged
    as `STALE_RESULT_DISCARDED` (spec US4 scenario 3). Otherwise the attempt row is finalised.
  - **Retry**: `UPDATE submission SET status = 'PENDING_ANALYSIS', retry_count = retry_count + 1,
    next_attempt_trigger = 'OWNER_RETRY', next_attempt_triggered_by = :userId, … WHERE id = :id
    AND owner_id = :userId AND status = 'FAILED' AND retry_count < :maxRetries AND
    last_failed_at <= :now - :cooldown`. Zero rows → re-read the row to report why (not found,
    wrong status, cooldown, limit) or, if it is now `PENDING_ANALYSIS`/`PROCESSING`, answer
    with the current state (a simultaneous retry won; FR-015).
  - **Save** (one transaction): `UPDATE submission SET status = 'SAVED' … WHERE id = :id AND
    owner_id = :userId AND status = 'ANALYSIS_READY'`; only if one row is updated is the recipe
    inserted. The unique constraint on `recipe.source_submission_id` is a second guard.
- **Rationale**: Exactly the ADR-0007 transaction table. Conditional updates make retries and
  saves idempotent without application locks (SC-004); `attempt_count` doubles as the fencing
  token.
- **Alternatives considered**: `SELECT … FOR UPDATE` then update for retry and save: also
  correct, but two round trips and the same guarantee.

## R5. Analyzer contract and timeout enforcement

- **Decision**:
  ```java
  public interface RecipeAnalyzer {
      AnalyzerResult analyze(AnalysisRequest request);   // may block; must honour interruption
  }
  record AnalysisRequest(String originalText, int attemptNumber) {}
  sealed interface AnalyzerResult {
      record RawOutput(String body) implements AnalyzerResult {}            // untrusted text
      record ProviderFailure(FailureCategory category, String detail) implements AnalyzerResult {}
  }
  ```
  - The worker calls the analyzer on a **virtual thread** and waits with `Future.get(timeout)`.
    On expiry it cancels the future (interrupting the call) and records `TIMEOUT`. Any exception
    thrown by the analyzer is recorded as `PROVIDER_ERROR`; an exception in our own code after
    the call is recorded as `UNEXPECTED_ERROR`. No path leaves the submission `PROCESSING`
    except a crash, which recovery handles (R8).
  - `attemptNumber` is part of the request so that a deterministic analyzer can behave
    differently on a retry (R11). Real providers will ignore it.
- **Rationale**: ADR-0005 (contract returns raw output or a classified failure). Returning raw
  text, not a typed object, makes the strict validation (R7) meaningful for the fake as well as
  for a future real provider. Virtual threads (Java 25) make the per-call timeout thread cheap.
- **ADR impact**: ADR-0005 says the input is "the original submission text". Adding the attempt
  number is a small clarification of that contract. A dated note on ADR-0005 is proposed for
  owner approval (plan, Owner decisions).
- **Alternatives considered**:
  - Typed result object from the analyzer: a real LLM returns text; validating only typed
    objects would skip the "unexpected format" and "malformed output" cases.
  - `CompletableFuture.orTimeout`: does not interrupt the running call.

## R6. Where the draft lives

- **Decision**: The validated draft is stored as `jsonb` in `submission.draft`, written only by
  the complete step and only after validation (R7). It is kept after saving (the recipe holds
  the reviewed values; the draft is the analyzer's version). The saved recipe is fully
  relational (R2).
- **Rationale**: Requirements §5 requires *saved recipe* data to be relational; the draft is an
  intermediate, read-only result that is displayed and then copied. One column is the simplest
  store. Keeping it after saving costs little and helps diagnose analysis quality.
- **Alternatives considered**: Draft tables mirroring the recipe tables: three more tables and
  a copy step, for data that is never queried relationally.

## R7. Strict validation of analyzer output

- **Decision**: `DraftValidator` parses the raw output with Jackson 3 into a tree and checks it
  by hand, in this order, stopping at the first failing stage:
  1. **Empty** (null, empty or whitespace) → `EMPTY_RESPONSE`.
  2. **Not JSON**, or truncated JSON → `MALFORMED_OUTPUT`.
  3. **Not a JSON object** (array, string, number) → `UNEXPECTED_FORMAT`.
  4. **Schema** ([contracts/analyzer-contract.md](contracts/analyzer-contract.md)): every
     required key present, no unknown keys, correct JSON types, integers without fractions →
     `SCHEMA_VIOLATION` (covers "missing fields" and "partial response").
  5. **Business rules** (`RecipeContentRules` in analyzer mode): classification `VEG` or
     `NON_VEG`; name and each step and ingredient name not blank; at least one step; durations
     0–10,080; every size limit (FR-022) → `RULE_VIOLATION`.

  The failure detail names the rule and the field path (for example
  `steps: at least 1 required`) but never echoes any value, because values are user content
  (FR-028). Success yields a typed `Draft` record that is serialised back to canonical JSON for
  storage.
- **Rationale**: FR-012 and FR-AI-14. A hand-written check of one small schema is shorter and
  clearer than a JSON Schema library plus a schema file, and gives exact failure categories.
- **Alternatives considered**: A JSON Schema validator library (networknt, everit): a new
  dependency for one schema, and it would still need the business-rule stage.

## R8. Lease and automatic recovery

- **Decision**:
  - Claim sets `lease_expires_at = now + lease` (default **2 minutes**; must be greater than the
    analysis timeout, checked at startup).
  - `AnalysisRecovery` runs every 30 seconds (constant) and once on `ApplicationReadyEvent`.
    In one transaction it selects `PROCESSING` rows with `lease_expires_at < now`
    `FOR UPDATE SKIP LOCKED`, marks their current attempt `INTERRUPTED`, and:
    - if `recovery_count < maxRecoveries` (default **3**): sets `PENDING_ANALYSIS`,
      `recovery_count + 1`, `next_attempt_trigger = 'RECOVERY'`,
      `next_attempt_triggered_by = NULL`, `lease_expires_at = NULL`;
    - otherwise: sets `FAILED` with `last_failure_category = 'INTERRUPTED'`,
      `last_failed_at = now` and `lease_expires_at = NULL`.

    Both branches clear the lease, as the data-model `CHECK` on `lease_expires_at` requires.
  - A worker that finishes late is fenced out by `attempt_count` (R4).
- **Rationale**: ADR-0007 recovery section; NFR-REL-01. At startup, rows whose lease has not
  yet expired are left for the periodic run, so a fast restart never steals work from another
  still-running instance.
- **Alternatives considered**: Resetting every `PROCESSING` row at startup: unsafe once more
  than one instance runs.

## R9. Retry cooldown and limit (OD-03)

- **Decision**:
  - Cooldown counts from `last_failed_at` (the end of the most recent failed attempt, or the
    recovery that gave up). Default **60 s**.
  - The limit counts owner retries (`retry_count`), default **5**. Automatic recoveries and the
    first analysis do not count.
  - The API returns `retry.availableInSeconds` (server-computed) rather than only an absolute
    time, so the browser's clock does not matter; the screen counts down locally and re-reads
    the submission when the countdown ends.
  - An early retry is refused with **429** `RETRY_NOT_YET_AVAILABLE`, `Retry-After` and
    `retryAfterSeconds`; a retry past the limit with **409** `RETRY_LIMIT_REACHED`.
  - Cooldown and limit together are the AI-retry rate limit required by NFR-SEC-05 (spec
    Assumptions).
- **Rationale**: Spec FR-016, FR-017. Server-side enforcement in the conditional update (R4)
  means the screen is never the control (BR-10).

## R10. The fake analyzer's parsing rules

- **Decision**: `FakeRecipeAnalyzer` is a deterministic, rule-based parser that produces the
  output JSON of the analyzer contract. Word lists are plain-text resources under
  `backend/src/main/resources/submission/fake-analyzer/` (`ingredients.txt`, `non-veg.txt`,
  `units.txt`, `vague-quantities.txt`, `main-ingredients.txt`), each with a comment header.
  1. **Steps**: split into sentences on `.`, `!`, `?` and line breaks; drop empty ones; strip
     leading connectives ("Then", "Now", "After that", "Next"); capitalise the first letter;
     collapse whitespace. Order is kept (FR-AI-10, FR-AI-11).
  2. **Ingredients**: every word-list entry found in the text (whole words, singular or plural,
     case-insensitive), in order of first mention, each once. Only names that appear in the text
     can be produced, so nothing is invented (FR-AI-06). Ingredients not in the list are missed;
     the draft then still lets the user add them.
  3. **Quantity and unit**: from the words directly before the ingredient in the same clause:
     a number (digits, fractions such as `1/2`, number words "one" to "twelve", "half",
     "half a"), optionally followed by a unit from `units.txt` (kg, g, litre, ml, tbsp, tsp, cup,
     glass, piece, cloves, pinch, handful…) and "of"; or a vague phrase from
     `vague-quantities.txt` ("a little", "some", "a handful of", "a pinch of"); or a size word
     ("medium", "large", "small", "lemon-sized"); or "as required" / "to taste" directly after
     the ingredient. The words are copied exactly as written (FR-AI-04, FR-AI-05, FR-AI-07).
     If nothing matches, quantity and unit are `null` and a note is added
     ("No quantity given for salt."). When one quantity is shared by a list ("two onions and three
     tomatoes") each ingredient takes only its own preceding words.
  4. **Durations** (FR-AI-08, FR-AI-09, ADR-0009): explicit amounts only ("10 minutes",
     "ten mins", "1 hour", "1½ hours", "half an hour").
     - A labelled total wins: "preparation time / prep time: …", "cooking time / cook time: …".
     - Otherwise each amount is assigned to the sentence it appears in: sentences with a
       marination, soaking, resting or fermenting word are **ignored** (with a note); sentences
       with a cooking verb (cook, fry, boil, simmer, bake, roast, steam, pressure-cook, sauté,
       heat, temper) count as cooking; sentences with a preparation verb (chop, cut, slice, grind,
       knead, mix, peel, grate) count as preparation.
     - A total is filled in only if **every** sentence of that kind states an explicit amount;
       if any of them has a vague end ("until golden", "till soft", "for a while", "for some
       time") the total is `null` and a note says which part was vague. This is why the
       FR-AI-01 example yields "Not specified" for cooking even though one step says "five more
       minutes": the other cooking steps end "until golden" and "until soft".
  5. **Classification**: `NON_VEG` if any word from `non-veg.txt` (chicken, mutton, fish, prawn,
     egg, meat, beef, pork, lamb, crab, …) appears; otherwise `VEG`. If egg is the only
     non-veg word, a note says so, because some cooks treat egg differently.
  6. **Name**: a first line of at most 60 characters with no cooking verb, or a "Recipe:" /
     "… recipe" phrase, is used as written. Otherwise "<Main ingredient> recipe" using the first
     ingredient that is in `main-ingredients.txt` (paneer, chicken, dal, rice, potato…), else the
     first ingredient, else "Untitled recipe"; in each of these cases a note asks the user to
     check the name.
  7. **Servings**: "serves N", "for N people/persons", "N servings/portions", "makes N …" →
     the matched phrase as written (OD-09). Otherwise `null`.
  8. **Notes**: every rule above that falls back or meets something vague adds one short note
     (at most 20 notes; FR-AI-12).
- **Rationale**: ADR-0005 requires the fake to be deterministic and to obey the accuracy rules;
  SC-006 measures it against a reference set. Copying words rather than interpreting them is the
  safest way to never invent anything.
- **Reference set (SC-006)**: at least 10 descriptions with expected drafts in
  `backend/src/test/resources/submission/fake-analyzer/reference/` (`NN-name.txt` and
  `NN-name.expected.json`): the FR-AI-01 example; informal measures (lemon-sized tamarind,
  half a coconut, a handful, as required, to taste); explicit prep and cook times; a labelled
  total; marination and soaking; one dish with vague and explicit cooking steps; a chicken and a
  fish dish; an egg-only dish; servings phrases; a text with a title line; a text with no
  recognisable ingredient.
- **Alternatives considered**: A local model (rejected in ADR-0005); fixed canned answers keyed
  on exact text (would not exercise the accuracy rules or work for manual use).

## R11. Deliberate failure simulation (FR-011)

- **Decision**: When `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`, a line in the text of the
  form `#fake:<mode>` or `#fake:<mode>-once` selects a simulated outcome. The directive line is
  removed before normal parsing (so it never becomes a step). `-once` applies to attempt 1 only;
  later attempts parse normally, which gives the fail-then-retry journey (§7.7).

  | Mode | Analyzer returns | Recorded category |
  |---|---|---|
  | `empty` | `""` | `EMPTY_RESPONSE` |
  | `malformed` | truncated JSON | `MALFORMED_OUTPUT` |
  | `wrong-format` | a JSON array | `UNEXPECTED_FORMAT` |
  | `missing-fields` | object without `name` and `steps` | `SCHEMA_VIOLATION` |
  | `partial` | object with only `name` | `SCHEMA_VIOLATION` |
  | `rule-violation` | complete object with `classification: "VEGAN"` | `RULE_VIOLATION` |
  | `provider-error` | `ProviderFailure(PROVIDER_ERROR)` | `PROVIDER_ERROR` |
  | `rate-limited` | `ProviderFailure(RATE_LIMITED)` | `RATE_LIMITED` |
  | `timeout` | blocks until interrupted | `TIMEOUT` |

  When the setting is `false` (the application default), directives are ignored and treated as
  ordinary text. `.env.example` sets it to `true` for local development, and the `test` profile
  sets it to `true`.
- **Rationale**: ADR-0005 ("can be driven to produce each failure category … for manual
  exercise of retry flows"). Text directives work for manual use and end-to-end tests without
  any extra endpoint; `attemptNumber` (R5) keeps it deterministic.
- **Alternatives considered**: A test-only HTTP endpoint to arm failures: more surface area and
  unusable for a person testing by hand; random failures: not deterministic.

## R12. Text limits and character counting

- **Decision**: The 10,000-character limit counts **Unicode code points** on every layer:
  `[...text].length` in the browser, `codePointCount` in Java, `char_length` in the database
  `CHECK`. Text containing U+0000 is refused (`TEXT_INVALID`), because PostgreSQL `text`
  cannot store it. All other characters, line breaks and surrounding whitespace are stored
  exactly as sent (FR-003); "blank" is checked on a trimmed copy only.
- **Rationale**: Avoids an emoji-heavy text being accepted by one layer and refused by another;
  avoids a 500 on a NUL character.

## R13. API shape and polling

- **Decision**: REST resources under `/api/v1/submissions` ([contracts/submissions-api.md](contracts/submissions-api.md)):
  submit (201), list (paged, newest first, open statuses only), get one (status, text, retry
  info, failure message, draft when ready, recipe ID when saved), retry, and save
  (`POST /api/v1/submissions/{id}/recipe`, 201). The frontend polls `GET …/{id}` (and the list
  while it contains open items) starting at 1 s and multiplying by 1.5 up to 10 s, stopping when
  no shown submission is `PENDING_ANALYSIS` or `PROCESSING`, and pausing while the tab is hidden.
- **Rationale**: ADR-0007 (frontend polls status). Save lives under the submission because
  saving is a transition of the submission and the recipe cannot exist without it (BR-08).
  Offset pagination (page/size, `hasMore`) is enough at MVP scale and matches NFR-PERF-01.
- **Alternatives considered**: Server-sent events or WebSockets: more infrastructure; polling
  meets SC-002. `POST /api/v1/recipes` with a `submissionId`: splits one transition over two
  resources.

## R14. Ownership and "not found"

- **Decision**: Every query and conditional update includes `owner_id = :currentUserId`. A
  submission that does not exist and one owned by someone else produce the same 404
  `SUBMISSION_NOT_FOUND` (FR-026, SC-008). IDs are random UUIDs.
- **Rationale**: NFR-SEC-03, NFR-SEC-10; no existence oracle.

## R15. Original-text immutability in the database

- **Decision**: Besides the application never issuing an update of `original_text`, migration
  V4 adds a `BEFORE UPDATE` trigger on `submission` that raises an error if `original_text` or
  `owner_id` changes.
- **Rationale**: BR-07 and Constitution V are the product's strongest promise; a two-line
  trigger makes it hold even against a future coding mistake, and an integration test proves it
  (SC-003).
- **Alternatives considered**: Application-only guarantee: the promise would depend on every
  future SQL statement being right.

## R16. Dependencies

- **Decision**: **No new dependencies**, backend or frontend.
  - Scheduling, `ThreadPoolTaskExecutor`, `JdbcClient` and virtual threads are in Spring
    Framework 7 and Java 25.
  - Jackson 3 is already present through Spring MVC.
  - The ingredient, step and recipe editors are hand-written React with "Move up" / "Move down"
    buttons for reordering, which are keyboard and screen-reader friendly without a drag-and-drop
    library.
- **Rationale**: Constitution II.

## R17. Logging without user content

- **Decision**: A `SubmissionEventLog` (logger `cooknote.submission`) mirrors 002's
  `SecurityEventLog`: its only inputs are an event (`SUBMITTED`, `ANALYSIS_STARTED`,
  `ANALYSIS_SUCCEEDED`, `ANALYSIS_FAILED`, `ANALYSIS_INTERRUPTED`, `STALE_RESULT_DISCARDED`,
  `RETRY_REQUESTED`, `RETRY_REFUSED`, `RECIPE_SAVED`), the submission ID, the internal user ID,
  the attempt number and a failure category. It cannot receive text. Failure details stored on
  attempts are built from rule names and field paths only (R7). `SensitiveLoggingIT` is
  extended with a unique marker string in submitted text (SC-010).
- **Rationale**: FR-028, NFR-SEC-08.

## R18. Screens and routes

- **Decision**:
  - `/recipes/new` Add Recipe; `/submissions` Pending AI submissions; `/submissions/:id` the
    submission view (progress, failure and retry, or the saved confirmation); and
    `/submissions/:id/review` the draft review.
  - When a draft becomes ready the submission view announces it and shows a **Review draft**
    button; it does not navigate on its own, so focus never moves unexpectedly (WCAG 3.2.5
    spirit).
  - After saving, the app goes to `/submissions/:id`, which for `SAVED` shows the confirmation
    "Recipe saved. Only you can see it." with links to Add Recipe and Pending AI submissions
    (FR-025).
  - The landing page gains a prominent **Add Recipe** button and a **Pending AI submissions**
    link (FR-030).
  - Lists use a **Load more** button (server pages of 20), an accessible pattern that needs no
    infinite scroll.
- **Rationale**: FR-NAV-03 screens 4, 5, 6; spec FR-030, FR-031.

## R19. End-to-end timing with the 60-second cooldown

- **Decision**: The §7.7 end-to-end test uses `#fake:provider-error-once`, checks the failed
  state and the countdown, waits for the real default cooldown, retries and saves. That test's
  timeout is raised to 3 minutes. Integration tests use `MutableTestClock` instead of waiting.
- **Rationale**: The end-to-end test runs against the app as configured in `.env`; shortening
  the cooldown only for the test would require a different local configuration.
- **Alternatives considered**: Setting a short cooldown in `.env.example`: would misstate the
  owner's chosen default.
