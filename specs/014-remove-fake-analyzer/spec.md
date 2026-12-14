# Feature Specification: Remove the Fake Analyzer

**Feature Branch**: `014-remove-fake-analyzer`

**Created**: 2026-12-14

**Status**: Implemented (approved 2026-12-14 with the defaults in Assumptions)

**Input**: User description: "Remove the deterministic fake recipe analyzer (FakeRecipeAnalyzer,
FakeFailureSimulation, WordLists, fake-analyzer word lists, COOKNOTE_ANALYZER=fake default,
COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION). AI must be configured for the app to analyse recipes.
When no AI provider is configured, the app still starts and accepts recipe entries; entries stay
PENDING_ANALYSIS (not claimed by the poller, not failed, no attempts recorded) until a provider is
configured and the backend restarts; owners can still edit/delete waiting entries. The settings
endpoint reports that AI is not configured so the recipe entry form tells the user the recipe will be
analysed once AI is set up; the admin dashboard shows the same. Backend automated tests use the
existing simulated providers (StubOpenAiServer, StubAnthropicServer), never a live API. End-to-end
tests use a small test-only simulated OpenAI-compatible server that the backend points at via .env,
which carries the failure simulation lines formerly handled by the fake. Requires amending
Constitution V, FR-AI-19 and ADR-0005, plus a new ADR."

**Traces to**: FR-AI-19 and FR-AI-20 (to be amended); FR-ADM-03 (to be amended); NFR-DEV-01 (to be
amended); FR-AI-14, FR-AI-15, FR-AI-22 to FR-AI-25 (unchanged); FR-SUB-01 to FR-SUB-09; BR-07;
NFR-SEC-08, NFR-DEV-02, NFR-DEV-03; NFR-A11Y-01; Constitution III and V; ADR-0005, ADR-0007,
ADR-0018.

## Conflicts with higher documents

This feature conflicts with higher documents (`CLAUDE.md`: "point out the conflict, do not quietly
work around it"). All of them must be amended and accepted by the owner before planning starts.

1. **Constitution V** says: "The deterministic fake analyzer is the default and the only analyzer
   used by automated tests." The technology table row "AI" names `FakeRecipeAnalyzer` as default.
2. **ADR-0005** decides that the MVP ships a deterministic `FakeRecipeAnalyzer` that tests and
   manual retry checks use.
3. **Requirements FR-AI-19** says the fake is the default and the only analyzer used by automated
   tests. **FR-AI-20** says no notice is shown with the fake. **NFR-DEV-01** promises the full
   application runs locally; without a configured model, recipes are no longer analysed.
4. **`CLAUDE.md`** names `FakeRecipeAnalyzer` as the analyzer for tests (Rules) and documents
   `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION` (feature 003 note) and `fake` as the default
   (feature 013 note).

## Scope

**In scope**:

- remove the fake analyzer, its failure simulation, its word lists and its settings from the
  application;
- a "not configured" state: no live analyzer is set, the app starts normally, accepts entries and
  keeps them waiting;
- the entry form, the unfinished-entry page and the admin dashboard tell people that analysis is not
  set up;
- backend tests run against the existing simulated provider servers only;
- a test-only simulated provider for the end-to-end run, which also simulates the failures the
  failure journeys need;
- the owner's accuracy evaluation keeps working unchanged against a configured provider;
- the requirements, ADR, constitution, configuration contract, `.env.example`, README and `CLAUDE.md`
  changes listed below.

**Unchanged**: the live analyzer and every provider it supports, the entry form fields, automatic
private saving on success, validation (FR-AI-14), the failure kinds users see, the retry cooldown and
per-entry retry limit, admin retry, the daily per-user limit, the monthly budget, the usage records,
background processing and crash recovery (ADR-0007).

**Never built** (requirements §8): a screen for setting up or switching the AI provider while the app
runs; a fallback analyzer of any kind; analysis without AI; notifying users when a waiting recipe is
analysed.

## Requirements document changes (to be approved with this spec)

- **FR-AI-19** amended: recipes are analysed only by a live analyzer that the owner configures with a
  supported provider and model (ADR-0018). Without one, entries are kept and wait for analysis.
  Automated tests use simulated provider servers only, never a live provider.
- **FR-AI-20** amended: "In both cases" stays; a third case is added: when no analyzer is configured,
  the form says the recipe is saved and will be analysed once AI analysis is set up.
- **FR-AI-27** (new): with no analyzer configured, the app starts, accepts and keeps entries waiting
  for analysis, makes no analysis attempt, and refuses retries with a message that analysis is not
  set up. Analysis of waiting entries starts after the owner configures an analyzer and restarts.
- **FR-ADM-03** amended: the dashboard shows whether AI analysis is set up.
- **NFR-DEV-01** amended: the full application runs locally with no cloud services, except a hosted
  AI provider when the owner configures one. Recipe analysis needs a configured analyzer; a model on
  the owner's machine keeps the app fully offline.
- **ADR-0019** (new): removes the fake analyzer; defines the not-configured state and how tests
  simulate providers. **Amends ADR-0005** (the contract stays; the fake goes) and adds a note to
  ADR-0018.
- **Constitution V** amended (proposed 2.1.0 → 3.0.0, MAJOR: a rule is removed): the last bullet's
  second sentence becomes "Recipes are analysed only by a configured live analyzer; without one,
  entries wait. Automated tests use simulated provider servers, never a live provider." The
  technology table row "AI" becomes "`RecipeAnalyzer` contract; one live analyzer over any Spring AI
  chat model, configured by the owner; simulated providers in tests | ADR-0005, ADR-0018, ADR-0019".
- **`CLAUDE.md`**: feature 003 and 013 notes and the AI rule ("use the `FakeRecipeAnalyzer`")
  updated; a feature 014 note added.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Entries wait while AI is not set up (Priority: P1)

The app runs without any AI provider configured. A cook adds a recipe. It is saved and shown in the
In review group of My Recipes as waiting. Nothing analyses it, it never fails because of the missing
setup, and the cook can still change or delete it.

**Why this priority**: this is the behaviour the owner asked for, and it replaces the fake as the
app's default.

**Independent Test**: start the app with no analyzer settings, add a recipe, wait well past the usual
analysis time, and check that it is still waiting, has no attempts, and can be edited and deleted.

**Acceptance Scenarios**:

1. **Given** no analyzer is configured, **When** the app starts, **Then** it starts normally and its
   startup log says that AI analysis is not set up and entries will wait.
2. **Given** no analyzer is configured, **When** a cook adds a recipe, **Then** it is saved, shown
   as waiting for analysis, and no analysis attempt or usage record is created.
3. **Given** a waiting entry, **When** its owner changes or deletes it, **Then** that works as for
   any waiting entry today.
4. **Given** no analyzer is configured, **When** an owner or administrator retries a failed entry,
   **Then** the retry is refused with a message that AI analysis is not set up, and the entry's
   retry count is unchanged.
5. **Given** entries waiting with no analyzer, **When** the owner configures an analyzer and
   restarts, **Then** the waiting entries are analysed in the usual order and saved or failed as
   usual.
6. **Given** no analyzer is configured, **When** a cook adds many recipes, **Then** none of them
   count toward the daily per-user limit or the monthly budget.

---

### User Story 2 - People are told analysis is not set up (Priority: P1)

The notice on Add Recipe and on an unfinished entry tells the cook that the recipe will be saved and
analysed once AI analysis is set up. The admin dashboard shows that AI analysis is not set up.

**Why this priority**: without it, a waiting recipe looks stuck.

**Independent Test**: with no analyzer configured, open Add Recipe, an unfinished entry and the admin
dashboard; each says analysis is not set up. With a provider configured, the notices are as today.

**Acceptance Scenarios**:

1. **Given** no analyzer, **When** a cook opens Add Recipe or an unfinished entry, **Then** a notice
   says the recipe is saved and will be analysed once AI analysis is set up.
2. **Given** a configured provider, **When** a cook opens Add Recipe, **Then** the notice names the
   provider (or says the text stays on this server for a local model), as today.
3. **Given** no analyzer, **When** an administrator opens the dashboard, **Then** it shows that AI
   analysis is not set up, beside the existing figures.
4. **Given** the new notices, **When** the accessibility scans run at 320, 390 and 1280 px, **Then**
   they pass.

---

### User Story 3 - The fake analyzer is gone (Priority: P1)

The application has no fake analyzer, no failure simulation and no setting for either. Nothing in the
running app produces a recipe without a real model.

**Why this priority**: the owner's request: remove unwanted code.

**Independent Test**: search the application code, its resources and its settings for the fake
analyzer, its word lists and its settings; none remain. Start the app with `COOKNOTE_ANALYZER=fake`
and check the outcome below.

**Acceptance Scenarios**:

1. **Given** the built application, **When** it is inspected, **Then** it contains no fake analyzer,
   failure simulation, word lists or related settings.
2. **Given** an old `.env` that sets the analyzer to `fake` or sets the failure-simulation setting,
   **When** the app starts, **Then** it starts as not configured and logs a warning that the fake
   analyzer was removed and the setting is ignored.
3. **Given** a recipe text with a `#fake:` line, **When** it is analysed by a live provider, **Then**
   the line is ordinary recipe text, like any other.

---

### User Story 4 - Tests never need the fake or a live provider (Priority: P1)

Every automated test that used the fake now uses a simulated provider server. The end-to-end run uses
a test-only simulated provider that the running app is pointed at, and which can be told to fail, so
the failure and retry journeys still run.

**Why this priority**: Constitution III; tests are mandatory, and the live API must never be called
by them.

**Independent Test**: run the backend tests and the full end-to-end run; all pass, the
not-configured behaviour has its own tests, and no live provider is contacted.

**Acceptance Scenarios**:

1. **Given** the backend test run, **When** it runs, **Then** every analysis in it goes to a
   simulated provider server or no analyzer is configured, and no live provider is called.
2. **Given** the end-to-end run, **When** the app is pointed at the test-only simulated provider,
   **Then** all nine critical journeys and the other existing end-to-end tests pass, including AI
   failure and retry, admin retry and account deletion with a stuck entry.
3. **Given** the end-to-end run, **When** the running app is not using the simulated provider,
   **Then** the run stops at once with a message saying how to point the app at it, before any
   recipe is submitted.
4. **Given** the simulated provider, **When** a recipe text carries a failure instruction line,
   **Then** it answers with that failure (once, or every time), like the fake did; otherwise it
   answers with a valid structured recipe built only from the submitted text.

---

### Edge Cases

- Entries are `PROCESSING` when the owner removes the analyzer settings and restarts: crash recovery
  returns them to waiting, without recording a failure.
- An entry fails, then the analyzer is removed: it stays failed; its owner can still edit or delete
  it. Editing it makes it wait again, as editing a failed entry does today.
- Usage records from before this feature that name the fake analyzer stay as they are, cost nothing,
  and are not counted as live attempts on the admin dashboard.
- The analyzer is set but its key or address is missing or wrong: startup fails or attempts fail as
  today (feature 013); this is not treated as "not configured".
- The owner starts the accuracy evaluation with no analyzer configured: it stops with a message that
  there is nothing to evaluate, as it does today with the fake.
- The monthly budget is reached and no analyzer is configured: entries wait; "not set up" is shown
  rather than the budget message, because no attempt is made.

## Requirements *(mandatory)*

### Functional Requirements

**Removing the fake**

- **FR-001** (FR-AI-19): The application MUST NOT contain the fake analyzer, its failure simulation,
  its word lists or their settings. The analyzer contract (ADR-0005) stays.
- **FR-002** (NFR-DEV-03): An analyzer setting of `fake`, or the old failure-simulation setting, MUST
  NOT stop startup; the app MUST start as not configured and log a warning naming the removed setting.

**Not configured**

- **FR-003** (FR-AI-27): When no analyzer is configured, the app MUST start, accept new and changed
  entries, and keep them waiting for analysis. It MUST NOT start an analysis attempt, record usage or
  mark an entry failed because no analyzer is configured.
- **FR-004** (FR-SUB-09, BR-07): A waiting entry MUST be editable and deletable by its owner as today.
- **FR-005** (FR-AI-27): With no analyzer configured, an owner's or administrator's retry MUST be
  refused with a clear message that AI analysis is not set up, and MUST NOT change the entry or its
  retry count.
- **FR-006** (ADR-0007): Crash recovery with no analyzer configured MUST return interrupted entries to
  waiting without recording a failed attempt.
- **FR-007** (FR-AI-27): After the owner configures an analyzer and restarts, waiting entries MUST be
  analysed in the usual order with no other step.
- **FR-008** (NFR-DEV-03): The startup log MUST say when AI analysis is not set up.

**Telling people**

- **FR-009** (FR-AI-20, NFR-A11Y-01): With no analyzer configured, Add Recipe and the unfinished-entry
  page MUST show a notice that the recipe is saved and will be analysed once AI analysis is set up.
  With an analyzer configured, the notice MUST be as today.
- **FR-010** (FR-ADM-03): The admin dashboard MUST show whether AI analysis is set up.

**Testing**

- **FR-011** (FR-AI-19, Constitution III): Every automated test MUST use a simulated provider server
  or run with no analyzer; none may call a live provider. The not-configured behaviour (FR-003 to
  FR-010) MUST have its own tests.
- **FR-012** (Constitution III): The end-to-end run MUST use a test-only simulated provider that the
  running app is pointed at through its normal settings. It MUST be able to answer with a valid
  recipe built only from the submitted text, and with each failure the failure journeys need, once or
  every time, as asked by a line in the recipe text. It MUST NOT be part of the application.
- **FR-013**: The end-to-end run MUST stop with a clear message before submitting any recipe when the
  running app is not using the simulated provider.
- **FR-014** (FR-AI-25): The owner's accuracy evaluation MUST work as today against a configured
  provider.
- **FR-015** (NFR-DEV-02): `.env.example`, the configuration contracts, the README and the
  quickstarts MUST describe the not-configured default, the removed settings and how to run the
  end-to-end tests against the simulated provider.

### Key Entities

- **Analyzer configuration** (existing): now either "not configured" (default) or one live provider.
  No `fake` value.
- **Entry waiting for analysis** (existing state `PENDING_ANALYSIS`): may now wait indefinitely while
  no analyzer is configured.
- **Analysis usage record** (existing): unchanged; old records naming the fake stay valid.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: With no analyzer configured, 100% of entries added stay waiting with zero attempts, zero
  usage records and zero failures, for as long as the app runs.
- **SC-002**: After an analyzer is configured and the app restarted, every waiting entry is analysed
  with no action from cooks.
- **SC-003**: The application contains zero references to the fake analyzer, its simulation or its
  settings.
- **SC-004**: The backend tests and every existing end-to-end test pass, with zero calls to a live
  provider.
- **SC-005**: The notices pass the existing accessibility scans at 320, 390 and 1280 px.
- **SC-006**: A developer who clones the project can run the end-to-end tests by following the
  quickstart, with no AI account.

## Assumptions

- "AI is configured" means `COOKNOTE_ANALYZER` names a provider (feature 013); empty or unset means
  not configured. A provider with a wrong key or address counts as configured and fails as today.
- A restart is needed after changing the analyzer settings, as today; there is no switch while the
  app runs.
- Refusing a retry while analysis is not set up (instead of letting it wait) keeps the per-entry
  retry count for real attempts and matches how a reached budget refuses retries today.
- Cooks are not notified when a waiting recipe is analysed later; they see it in My Recipes, as today.
- The test-only simulated provider builds its answer from the recipe text by simple rules, enough for
  the journeys to check a saved recipe; it does not need the old fake's accuracy.
- Local development without an AI account still works for everything except analysis; for analysis
  the developer configures a provider, for example a local model or the simulated provider.
- Where the simulated provider lives and how it is started are decided in the plan.
