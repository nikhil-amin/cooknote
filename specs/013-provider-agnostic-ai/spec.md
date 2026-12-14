# Feature Specification: Provider-Agnostic AI Analysis

**Feature Branch**: `013-provider-agnostic-ai`

**Created**: 2026-12-14

**Status**: Implemented (approved 2026-12-14)

**Input**: User description: "Provider-agnostic AI analysis (feature 013). The owner wants CookNote's
recipe analysis to work with any available language model, whether local (for example Ollama or LM
Studio on the owner's machine), Anthropic Claude, OpenAI, or another hosted provider, chosen through
configuration with minimal or no code changes when switching. Today only two analyzers exist: the
offline fake (default, used by all tests) and Claude Haiku 5.5 (feature 012, ADR-0017). The behaviour
users see must stay the same whichever provider is used: same entry form, same background analysis,
same validation of the structured draft (DraftValidator), same failure categories and retry rules,
same monthly budget and per-user daily limits, same usage records (tokens and estimated cost; a local
model costs 0), same admin dashboard figures. The Add Recipe notice must name where recipe text is
sent (the configured provider) or say it stays on this machine for a local model. Secrets stay in the
git-ignored root .env; a missing key for a hosted provider fails startup without printing the key. The
fake stays the default and the only analyzer used by automated tests; tests use simulated provider
servers, never live APIs. The owner-only accuracy evaluation must be runnable against any configured
provider so the owner can judge whether a model is good enough before switching it on. This changes
ADR-0017 (which fixes the provider and model to Anthropic Claude Haiku 5.5); that conflict must be
raised with the owner and resolved by an ADR amendment or a new ADR."

**Traces to**: FR-AI-19, FR-AI-20, FR-AI-25 and FR-ADM-03 (all to be amended); new FR-AI-26;
FR-AI-03 to FR-AI-15 and FR-AI-21 to FR-AI-24 (unchanged, now applied to every provider); FR-SUB-04
to FR-SUB-08; NFR-SEC-08, NFR-SEC-09; NFR-DEV-01 (to be amended), NFR-DEV-02, NFR-DEV-03;
NFR-A11Y-01; Constitution III, V and VIII; ADR-0005, ADR-0007, ADR-0017.

## Conflicts with higher documents

This feature conflicts with higher documents (Constitution VIII; `CLAUDE.md`: "point out the
conflict, do not quietly work around it"). **Resolution chosen by the owner (2026-12-14, Q2: A)**: a
new ADR-0018 sets, once, the rules under which any provider and model may be switched on, and
supersedes ADR-0017; Constitution V is amended to refer to those rules. Both are drafts until the
owner accepts them, and planning starts only after that.

1. **Constitution V** says: "No paid or live AI API call may be made until an accepted ADR selects
   the provider, model and cost limits." Letting the owner switch to any provider and model by
   configuration alone, with no ADR for each, does not meet that wording.
2. **ADR-0017** fixes the provider (Anthropic) and the model (Claude Haiku 5.5), and says that
   changing the model needs a new ADR or an amendment, because the cost limits assume Haiku prices.
   It also lists a local model and other providers as alternatives that were not chosen.
3. **Requirements**: FR-AI-19 and FR-AI-20 name Anthropic; NFR-DEV-01 allows "the AI provider" as
   the only external service; §9 still lists "Paid or live AI provider integration" as out of scope,
   although feature 012 built it.

## Scope

**In scope**:

- the owner chooses the analyzer by configuration: the fake (default), or a live language model,
  together with its provider, address, model name and, where needed, its key;
- out of the box: **any OpenAI-compatible service** (Groq, which the owner will use; OpenRouter;
  OpenAI; Ollama or LM Studio on the owner's machine) and **Anthropic**. Switching between them is
  done in `.env` only;
- any other provider that Spring AI supports (for example Google or Bedrock) also needs its Spring AI
  starter in `pom.xml`, with no change to CookNote's own code;
- the settings a person must give in `.env` are the **provider**, the **model**, and for a hosted
  service its **address** (unless it is the provider's own) and **key**. Everything else (notice
  name, local or not, prices, schema switch) is optional, with defaults worked out where possible;
- every live provider kind behaves the same for users and administrators as Claude does today;
- the entry form's notice names the configured provider, or says the text stays on this machine for
  a local model;
- the price settings work for any model, including zero for a local model;
- the owner's accuracy evaluation runs against whichever provider and model are configured, and its
  report names them;
- simulated servers for each included provider kind in the automated tests;
- the requirements, ADR, constitution and `CLAUDE.md` changes listed below, accepted by the owner
  before planning.

**Unchanged**: the entry form fields, the In review / Needs attention flow, automatic private saving
on success, editing, deleting, retry cooldown and per-entry retry limit, admin retry, the accuracy
rules (FR-AI-04 to FR-AI-11), the output schema and its validation (FR-AI-14), the failure kinds users
see, the 12,000-character limit, the daily per-user limit, the monthly budget, the usage records and
the admin dashboard figures. Photos are never analysed.

**Never built** (requirements §8): automatic publishing; manual structured recipe creation; image-based
AI recipe extraction; follow-up clarification questions (OD-06); any other AI feature; choosing a
provider or model per user or per recipe; a screen for switching provider while the app runs; using
more than one provider at once or falling back from one provider to another; complex analytics (no
per-provider history or charts).

## Requirements document changes (to be approved with this spec)

- **FR-AI-19** amended: the fake analyzer stays the default and the only analyzer used by automated
  tests. The owner can instead switch on a live analyzer that uses a supported provider and model
  (ADR-0017 as amended, or its successor).
- **FR-AI-20** amended: when a live analyzer is on, the form names the configured provider that
  receives the title, ingredients and method. For a model on the owner's own machine it says that
  the text is analysed on this server and not sent to an outside service. In both cases it says that
  the photo and account details are not sent.
- **FR-AI-25** amended: the accuracy evaluation can be run against any configured provider and model.
  The same thresholds apply to each provider and model before it is switched on.
- **FR-AI-26** (new): the live provider, model, address and key are chosen in `.env`. Every other
  AI setting is optional. Anthropic and OpenAI-compatible services need no other change; any other
  provider that Spring AI supports needs at most its starter in `pom.xml`, never a code change.
- **FR-ADM-03** amended: "attempts sent to the live AI provider" means attempts sent to whichever live
  provider is configured, local ones included.
- **NFR-DEV-01** amended: the full application runs locally with no cloud services, except a hosted AI
  provider, which is used only when the owner switches a hosted live analyzer on. A local model keeps
  the app fully offline.
- **§9**: remove "Paid or live AI provider integration" (delivered by feature 012).
- **ADR-0018** (new, draft [0018-provider-agnostic-ai-analysis.md](../../docs/adr/0018-provider-agnostic-ai-analysis.md)):
  any language model reached through Spring AI may be used, under fixed rules: the accuracy
  evaluation passes for that provider and model, prices are set, and the cost limits apply.
  **Supersedes ADR-0017**, whose limits, failure mapping, privacy and evaluation rules it carries
  over.
- **Constitution V** amended (proposed 2.0.1 → 2.1.0, MINOR): the last bullet becomes "No paid or
  live AI API call may be made except under an accepted ADR that sets the rules for choosing the
  provider, the model and the cost limits (ADR-0018). The deterministic fake analyzer is the default
  and the only analyzer in automated tests." The technology table row "AI" becomes: "`RecipeAnalyzer`
  contract; deterministic `FakeRecipeAnalyzer` (default, tests) and one live analyzer over any Spring
  AI chat model, opt-in | ADR-0005, ADR-0018".
- **§10**: OD-01's resolution gets a note: widened by ADR-0018 (2026-12-14).
- **`CLAUDE.md`**: the feature 012 and 013 notes and the AI rule updated to the new analyzer settings.

## Clarifications

### Session 2026-12-14

- Q: Which provider kinds must be supported? → A: Anthropic plus any OpenAI-compatible service, out
  of the box (narrowed later the same day to Anthropic only, then widened again to OpenAI-compatible and
  Anthropic when the owner chose Groq, see below). The owner added: keep it simple, use Spring AI, and stay open to any LLM the owner
  configures; adding one should need changes only in `application.yaml` and, if required,
  `pom.xml` (FR-001, FR-002).
- Q: How is a new provider or model approved before use? → A: One new ADR sets the rules once (the
  evaluation passes, prices and budget are set); any model meeting them may be switched on without
  a further ADR. Constitution V is amended to match; ADR-0017 is superseded (FR-005).
- Q (after the plan): how simple must configuration be? → A: The owner configures only the provider
  and the model in `application.yaml`. Keep dependencies as they are: Anthropic's library becomes its
  Spring AI starter and no other provider library is added; the owner adds the starter for the
  provider they configure. Prices and the notice name are optional with defaults (prices 0, name
  from the provider ID); Anthropic runs at default effort (FR-001, FR-002, FR-003, FR-009, Story 4).
- Q (later the same day): which provider does the owner use, and where do others configure theirs? →
  A: The owner uses Groq, not Anthropic. Anyone else must be able to configure another LLM with
  minimal changes in `.env`. So the OpenAI-compatible starter is included, and every setting needed
  to switch is an environment variable (FR-001, FR-002). This replaces "in `application.yaml`"
  above.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - The owner switches provider or model by configuration (Priority: P1)

The owner wants to try a different model, for example a cheaper hosted one, a newer Claude model or
a model on their own machine. They change the provider settings in the configuration file and restart
the app. Recipes are then analysed by the new model, with no code change.

**Why this priority**: this is the reason for the feature.

**Independent Test**: with a simulated server for each included provider kind, start the app with each
configuration in turn, add the same recipe, and check that it is saved as the same structured private
recipe.

**Acceptance Scenarios**:

1. **Given** the analyzer is set to a hosted provider kind with an address, model and key, **When** a
   user adds a recipe, **Then** it is analysed by that provider and model and saved as a private
   recipe.
2. **Given** the analyzer is set to a model on the owner's own machine, **When** a user adds a
   recipe, **Then** it is analysed by that model, no outside service is contacted, and the recipe is
   saved as private.
3. **Given** the owner changes only the model name within the same provider, **When** the app
   restarts, **Then** new attempts use and record the new model.
4. **Given** the settings name a provider whose Spring AI starter is not in `pom.xml`, or a hosted
   provider with no key, **When** the app starts, **Then** startup fails with a message naming the
   missing dependency or setting, and the message never contains a key.
5. **Given** no analyzer setting, **When** the app starts, **Then** the fake analyzer is used and no
   network call is ever made for analysis.
6. **Given** the owner's `.env` sets the provider to the OpenAI-compatible kind, Groq's address, a
   Groq model and a Groq key, **When** a user adds a recipe, **Then** it is analysed by Groq, the
   notice says "Groq", and no file other than `.env` was changed.
7. **Given** a provider that Spring AI supports but CookNote does not include (for example one with
   its own Spring AI module), **When** the owner adds that module to `pom.xml` and sets the provider,
   model and key in `.env`, **Then** recipes are analysed by it with no change to
   CookNote's Java code, and its failures map to the generic failure kinds (FR-008).

---

### User Story 2 - Users get the same experience with every provider (Priority: P1)

Whatever model analyses a recipe, users see the same form, the same In review and Needs attention
states, the same failure messages and the same retry rules. A provider that answers badly never
produces a broken or invented recipe.

**Why this priority**: Constitution V. Models differ widely in how well they follow instructions;
the validation is what keeps recipes trustworthy.

**Independent Test**: for each included provider kind, simulate a valid answer, an invalid answer,
an answer cut short, a refusal, a rate limit, a server error, an unreachable server and a slow
answer. Each ends in the same outcome as the same situation with Claude today.

**Acceptance Scenarios**:

1. **Given** any live provider, **When** its answer does not pass validation, **Then** no recipe is
   saved, the entry shows as needing attention with "analysis failed", and the user's text is
   unchanged.
2. **Given** a local model server that is not running, **When** an attempt is made, **Then** it ends
   as "analyser unavailable", like a provider error, and can be retried under the usual rules.
3. **Given** any live provider, **When** an attempt is made, **Then** the provider is called at most
   once for that attempt.
4. **Given** a provider kind that cannot be forced to answer in the required structure, **When** it
   answers in another shape, **Then** validation rejects it as it would any invalid answer.

---

### User Story 3 - Users know where their text goes (Priority: P1)

The notice on Add Recipe and on an unfinished entry names the provider that is actually configured,
or says the text stays on this server for a local model.

**Why this priority**: a privacy promise. A notice that names the wrong company is worse than none.

**Independent Test**: start the app with each provider setting and open Add Recipe; the notice
matches the setting. With the fake, no notice is shown.

**Acceptance Scenarios**:

1. **Given** a hosted provider, **When** a user opens Add Recipe, **Then** the notice names that
   provider as the receiver of the title, ingredients and method, and says the photo and account
   details are not sent.
2. **Given** a local model, **When** a user opens Add Recipe, **Then** the notice says the text is
   analysed on this server by an AI model and not sent to an outside service.
3. **Given** the fake analyzer, **When** a user opens Add Recipe, **Then** no notice is shown.

---

### User Story 4 - Limits and costs work for every model (Priority: P2)

The owner sets the prices for the chosen model. The daily per-user limit and the monthly budget work
as today. For a local model the prices are zero, so the budget is never reached, but the daily limit
still applies.

**Why this priority**: without correct prices the budget protects nothing; the owner chose to keep
prices optional and be warned instead.

**Independent Test**: with a simulated provider and test prices, make attempts and check the recorded
tokens, cost, model and provider, and the admin dashboard totals; with zero prices check that cost
stays zero.

**Acceptance Scenarios**:

1. **Given** a hosted provider with configured prices, **When** attempts are made, **Then** each
   attempt records provider, model, prompt version, tokens and estimated cost, and the budget is
   enforced as today.
2. **Given** a local model with zero prices, **When** attempts are made, **Then** their cost is zero
   and only the daily per-user limit can stop analysis.
3. **Given** a provider that does not report token counts, **When** an attempt completes, **Then** an
   estimate is recorded and marked as an estimate, so the budget is never undercounted.
4. **Given** a hosted provider with no prices set, **When** the app starts, **Then** it starts, the
   prices are 0, and the startup log warns that the monthly budget does not limit spending until
   prices are set (owner decision 2026-12-14).

---

### User Story 5 - The owner checks a model before switching it on (Priority: P3)

Before putting a new provider or model into use, the owner runs the accuracy evaluation against it.
The report names the provider and model, and shows the same checks and verdict as today.

**Why this priority**: protects recipe quality; run by hand, after the rest works.

**Independent Test**: run the evaluation against a simulated provider; the report names it and gives
a verdict.

**Acceptance Scenarios**:

1. **Given** a configured provider and model, **When** the owner runs the evaluation, **Then** the
   report shows provider, model, every check, totals, tokens, cost and the verdict.
2. **Given** the normal test run, **When** it runs, **Then** the evaluation does not run and no live
   provider is called.

---

### Edge Cases

- The provider settings are changed while entries are being analysed: attempts already running
  finish with the old provider after restart recovery, as today; new attempts use the new one.
- The configured model does not exist at the provider: the first attempt fails as "analyser
  unavailable" and the error kind (never the key) is logged for the owner.
- A local model is very slow on the owner's hardware: attempts that pass the analysis timeout end as
  "analyser unavailable"; the timeout remains a setting.
- A provider returns more text than the output limit: the attempt fails as "analysis failed", as
  today.
- The budget figures for the month mix attempts from different models after a switch: the totals
  add the recorded costs, whatever model they came from.
- The recipe text contains instructions aimed at the model: it is still treated as data for every
  provider (FR-AI-04 to FR-AI-11).

## Requirements *(mandatory)*

### Functional Requirements

**Choosing the analyzer**

- **FR-001** (FR-AI-19, FR-AI-26): The system MUST let the owner choose, by configuration, between
  the fake analyzer (default) and one live analyzer. The live analyzer MUST reach its model only
  through Spring AI's common chat-model abstraction, so that it works with any provider Spring AI
  supports. Anthropic and any OpenAI-compatible service MUST work without any change to `pom.xml`.
- **FR-002** (FR-AI-26): The owner MUST be able to switch analyzer by changing only `.env`: the
  provider, the model and, for a hosted service, its address and key. Every other AI
  setting (notice name, local, prices, native schema, output limit) MUST be optional with a default.
  A provider that is not OpenAI-compatible MUST need at most its starter in `pom.xml`, never a
  change to CookNote's code. Retries off and the timeout MUST be applied by CookNote to whichever provider is
  chosen, unless the owner sets them.
- **FR-003** (NFR-DEV-03, NFR-SEC-08): Startup MUST fail with a clear message if the chosen provider
  has no Spring AI chat model on the classpath (naming the starter to add) or if a hosted provider's
  key is missing. When a hosted provider has no prices, startup MUST log a warning that the budget
  does not limit spending. No message or log line may contain a key.
- **FR-004** (Constitution V): Business logic MUST depend only on the existing analyzer contract.
  Nothing outside the analyzer may know which provider is used, except the notice (FR-009) and the
  usage records (FR-012).
- **FR-005** (Constitution V as amended, ADR-0018): A live provider and model MAY be switched on
  without a further ADR once its accuracy evaluation report meets the FR-AI-25 thresholds; the owner
  is expected to set its prices so that the budget applies. The app does not check the report itself; following the rule is the owner's
  responsibility.

**Behaviour for every provider**

- **FR-006** (FR-AI-14): Every provider's answer MUST pass the same schema and rule validation before
  a recipe is saved. Where a provider kind cannot be held to the schema, the instructions MUST still
  describe it and validation alone decides.
- **FR-007** (FR-AI-04 to FR-AI-11): The same instructions and accuracy rules MUST be given to every
  provider. The user's text MUST be passed as data to analyse, never as instructions.
- **FR-008** (FR-AI-15, FR-SUB-04 to FR-SUB-07): Provider problems MUST map to the existing failure
  kinds as for Claude: rate limit, server error, overload, unreachable server, wrong address or key,
  unknown model and timeout → "analyser unavailable"; refusal, output cut off and invalid output →
  "analysis failed". Each attempt MUST call the provider at most once, and no provider or library
  may retry on its own. For a provider added by the owner, failures MUST map by their general kind
  (temporary or permanent, HTTP status where known); anything unrecognised MUST end as "analyser
  unavailable" and never lose the entry.
- **FR-009** (FR-AI-20, NFR-A11Y-01): The notice MUST name the configured hosted provider, or say
  that the text is analysed on this server for a local model. It MUST NOT be shown with the fake.
  The name shown defaults to a readable form of the provider ID and can be overridden by a setting,
  so a new provider needs no code change.
- **FR-010**: Only the entry's title, ingredients and method MUST be sent. Photos, usernames, IDs
  and any other data MUST never be sent to any provider.

**Limits and usage**

- **FR-011** (FR-AI-21 to FR-AI-23): The character limit, daily per-user limit and monthly budget
  MUST work unchanged with every provider. Prices of zero MUST be allowed.
- **FR-012** (FR-AI-24): Every attempt MUST record the provider kind, model, prompt version, input and
  output tokens, estimated cost, and whether the token counts are estimates. Existing records of
  feature 012 MUST stay valid and count toward the same budget.
- **FR-013** (FR-ADM-03): The admin dashboard figures MUST include attempts and spending of every
  live provider used this month.

**Testing and evaluation**

- **FR-014** (FR-AI-19, Constitution III): Automated tests MUST use the fake or simulated provider
  servers only; each included provider kind MUST have tests for its success and failure mapping.
- **FR-015** (FR-AI-25): The accuracy evaluation MUST run against the configured provider and model,
  only when the owner starts it, and its report MUST name them.
- **FR-016** (NFR-DEV-02, NFR-SEC-09): Every new setting MUST be listed with placeholders in
  `.env.example` and the configuration contract; keys MUST live only in the git-ignored `.env`.

### Key Entities

- **Analyzer configuration**: provider kind, display name of the provider, address, model, key
  (hosted only), output limit, input and output price per million tokens. Read at startup.
- **Analysis usage record** (existing, extended): adds the provider kind and whether the token counts
  are estimates, beside model, prompt version, tokens and cost.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: The owner can move between any two included provider kinds, or between two models,
  by changing settings and restarting, in under 5 minutes, with zero code changes.
- **SC-002**: For every included provider kind, every simulated failure in Story 2 ends in the same
  user-visible outcome as the same failure with Claude, and no user text is lost.
- **SC-003**: With a local model configured, the app makes zero network calls outside the owner's
  machine during analysis.
- **SC-004**: The notice names the configured provider correctly in 100% of entry form views, and
  passes the existing accessibility scans at 320, 390 and 1280 px.
- **SC-005**: The normal test run makes zero calls to any live provider.
- **SC-006**: Every model put into use has an evaluation report that meets the FR-AI-25 thresholds:
  100% valid, zero invented ingredients, quantities or durations, every other check at least 90%.

## Assumptions

- "The user configures the LLM" means the owner or whoever runs the app, through configuration; app
  users (cooks) never choose a model.
- Spring AI is the only way the app reaches a model (owner decision, 2026-12-14; already chosen by
  ADR-0017). Providers Spring AI does not support are out of scope, unless they offer an
  OpenAI-compatible endpoint.
- Switching provider is done by the owner in the configuration file followed by a restart. There is
  no switch in the admin area.
- Exactly one live provider is used at a time; there is no fallback from one provider to another.
- The prompt and output schema stay the same for every provider; a provider-specific prompt is not
  added unless the evaluation shows a need, which would be a later change.
- A "local" provider is one that runs on the same machine as the app (or the owner's own network).
  It is treated as local for the notice and NFR-DEV-01 only when the owner marks it so in the
  settings.
- Smaller local models may fail the accuracy thresholds. Not passing the evaluation means that model
  is not switched on; it is not a defect of this feature.
- Prices are optional. The owner is expected to set each hosted model's prices from the provider's
  price list (Anthropic keeps its Haiku defaults) and remains responsible for a spend limit in that
  provider's console, as with Anthropic today.
- Anthropic runs at the model's default effort; the "low" effort of feature 012 is dropped so that no
  provider-specific setting or code is needed (owner decision 2026-12-14).
- Existing settings from feature 012 (`COOKNOTE_ANALYZER=claude`, `ANTHROPIC_API_KEY`,
  `COOKNOTE_AI_*`) keep working, so an existing `.env` needs no change.
- Concrete technology choices (libraries per provider kind, how a provider kind is plugged in) are
  made in the plan.
