# Research: Provider-Agnostic AI Analysis (feature 013)

Facts were checked on 2026-12-14 against the Spring AI 2.1.0 jars (`spring-ai-model`,
`spring-ai-anthropic`, `spring-ai-openai`, `spring-ai-autoconfigure-model-anthropic`,
`spring-ai-autoconfigure-model-openai`, `spring-ai-retry`; class signatures and
`spring-configuration-metadata.json`) and the Spring AI 2.1.0 reference pages for the OpenAI,
Anthropic and Ollama chat models.

**Owner decisions after the first plan (2026-12-14)**, in order:

1. Configure only the provider and the model. Keep dependencies as they are where possible; the owner
   adds the starter for the provider they configure. Prices and the notice name are optional with
   defaults. Anthropic runs at default effort.
2. The owner will use **Groq**, not Anthropic. Anyone else must be able to configure another LLM with
   minimal changes, **in `.env`**. So the OpenAI-compatible starter is included (Groq needs it), and
   every setting the owner writes is an environment variable.

## R1. How the provider is chosen: starters and `spring.ai.model.chat`

**Decision**: every provider comes in as its Spring AI **starter**. CookNote includes two:

- `spring-ai-starter-model-openai`, **new**. It is the OpenAI-compatible client, used for Groq (the
  owner's provider), OpenAI, OpenRouter, Ollama's and LM Studio's OpenAI endpoints, vLLM and others.
- `spring-ai-starter-model-anthropic`, which replaces `spring-ai-anthropic`: the same library plus
  its auto-configuration.

Spring AI's own selector `spring.ai.model.chat` chooses one, and `application.yaml` takes it from
`COOKNOTE_ANALYZER` (default `fake`). The live analyzer uses the one `ChatModel` bean Spring builds.

**Rationale**:
- Each 2.1.0 chat auto-configuration is guarded by `spring.ai.model.chat`. Checked:
  `AnthropicChatAutoConfiguration` has `havingValue = "anthropic"`, `matchIfMissing`; OpenAI's has
  `openai`. Any other value, `fake` included, turns them all off. That is the "fake, or one provider"
  choice with no selection code of CookNote's own.
- With these two starters, switching between Anthropic and any OpenAI-compatible service, hosted or
  local, needs `.env` changes only. A provider with its own protocol and no OpenAI-compatible
  endpoint (for example Google's native API or Bedrock) still needs its starter in `pom.xml`, which
  is the only case where `.env` is not enough.

**Alternatives considered**:
- *The plain Anthropic module.* CookNote code would build the client. Rejected.
- *Only Anthropic included.* The owner's own provider, Groq, would need a `pom.xml` change. Rejected
  after the owner chose Groq.
- *Drop Anthropic.* The owner won't use it, but others may. It is already in the project and covered
  by tests, so it is kept.

## R2. CookNote fills in the provider's settings from `.env` (`AnalyzerDefaults`)

**Decision**: a small `EnvironmentPostProcessor`, `AnalyzerDefaults`, runs before
auto-configuration. When the provider `<id>` is not `fake`, it adds a **lowest-precedence** property
source. Any value the owner sets directly (in yaml or as a `SPRING_AI_*` variable) wins.

| From `.env` | Becomes | Note |
|---|---|---|
| `COOKNOTE_ANALYZER=claude` | `spring.ai.model.chat=anthropic` | Keeps 012 `.env` files working |
| `COOKNOTE_AI_MODEL` | `spring.ai.<id>.chat.model` | Anthropic defaults to `claude-haiku-5-5` |
| `COOKNOTE_AI_BASE_URL` | `spring.ai.<id>.base-url` | Anthropic defaults to `https://api.anthropic.com` |
| `COOKNOTE_AI_API_KEY` (falling back to `ANTHROPIC_API_KEY` for Anthropic) | `spring.ai.<id>.api-key` | When no key is set for a local provider, the OpenAI client gets the non-secret placeholder `unused` |
| (fixed) | `spring.ai.<id>.max-retries=0`, `spring.ai.<id>.chat.max-retries=0`, `spring.ai.retry.max-attempts=1` | One provider call per attempt (FR-008); properties a provider doesn't have are ignored |
| `COOKNOTE_ANALYSIS_TIMEOUT` | `spring.ai.<id>.timeout` = that minus 2 s | The provider gives up just before the worker's interrupt |
| (fixed) | `spring.ai.model.embedding`, `.image`, `.audio.speech`, `.audio.transcription`, `.moderation` = `none` | The OpenAI starter builds only the chat model |

**Rationale**:
- Everything a person changes to switch model lives in `.env`, whatever the provider.
- It uses provider IDs as strings, following Spring AI's documented `spring.ai.<id>.*` naming, never
  provider types.

**Limits**:
- Some multi-word IDs use a different prefix, for example `google-genai` uses
  `spring.ai.google.genai.*`. T001 lists the IDs and prefixes of the chat starters in the 2.1.0 BOM,
  and `AnalyzerDefaults` carries that list as data.
- A provider whose properties are named differently still works, but the owner sets its properties
  directly (`SPRING_AI_…` variables or yaml).

## R3. One provider-neutral analyzer

**Decision**: `ChatModelRecipeAnalyzer implements RecipeAnalyzer` replaces `ClaudeRecipeAnalyzer`.
It uses only `org.springframework.ai.chat.*` and `org.springframework.ai.model.tool.*` types.

It is created when the provider is not `fake`. If no `ChatModel` bean exists, startup fails with:
"spring.ai.model.chat is '<id>' but no Spring AI chat model '<id>' is on the classpath: add
spring-ai-starter-model-<id> to backend/pom.xml".

The prompt, the delimited texts and `DraftValidator` are unchanged from 012.

**Alternatives considered**: `ChatClient.entity(...)` maps straight to a Java type and bypasses the
raw-text validation. Rejected (ADR-0017/0018).

## R4. Output schema

**Decision**:
- When the chat model's default options implement `StructuredOutputChatOptions` (checked: both
  `AnthropicChatOptions` and `OpenAiChatOptions` do; the docs say Ollama supports `outputSchema`),
  the analyzer sends the schema with `mutate().outputSchema(...)`.
- Otherwise the schema is only in the prompt.
- The optional `cooknote.ai.native-schema` (default `true`) turns the native schema off for a server
  that rejects it.
- `DraftValidator` alone decides (FR-006).

## R5. Model, output limit, effort

**Decision**:
- **Model**: `COOKNOTE_AI_MODEL` in `.env`, passed on by `AnalyzerDefaults` (R2). It is required
  except for Anthropic, which defaults to `claude-haiku-5-5` (R8). The model in the usage record comes from the response metadata, or else from
  `getDefaultOptions().getModel()`.
- **Output limit**: the analyzer sets nothing per call. It is set for Anthropic only
  (`spring.ai.anthropic.chat.max-tokens: ${COOKNOTE_AI_MAX_OUTPUT_TOKENS:4096}` in yaml). Other
  providers use their own default, or a value the owner sets directly
  (`SPRING_AI_OPENAI_CHAT_MAX_TOKENS`, for example). Setting it per call would break OpenAI
  reasoning models, which take `max-completion-tokens`. The cost estimate uses
  `getDefaultOptions().getMaxTokens()`, falling back to `COOKNOTE_AI_MAX_OUTPUT_TOKENS`.
- **Effort**: not set. Anthropic Haiku runs at its default effort. ADR-0018 records the higher worst
  case, about $0.004 per attempt.

## R6. Failure mapping without provider types

**Decision**: map by what is generic.

| Signal | Category | Usage recorded |
|---|---|---|
| An HTTP status on any exception in the cause chain: Spring `RestClientResponseException` or `WebClientResponseException`, or any exception with a public `int statusCode()` (the Anthropic and OpenAI SDK service exceptions have one), read by reflection | 429 → `RATE_LIMITED`; other → `PROVIDER_ERROR`; 400/401/403/404/413 also logged at ERROR with status and class only | none |
| `TransientAiException` / `NonTransientAiException` with no status | `PROVIDER_ERROR` | estimate |
| `InterruptedIOException` in the chain (timeout) | `PROVIDER_ERROR` | estimate |
| other `IOException` (connection refused, local server down) | `PROVIDER_ERROR` | none |
| anything else | `PROVIDER_ERROR` ("analyzer error <Class>") | estimate |

The finish reason comes from `getFinishReasonCategory()`, with the raw `getFinishReason()` as a
cross-check:

| Category / raw | Result |
|---|---|
| `COMPLETED` (`end_turn`, `stop`) | `RawOutput`; the validator decides |
| `TRUNCATED` (`max_tokens`, `length`) | `MALFORMED_OUTPUT` |
| `FILTERED`, or raw `refusal` / `content_filter` | `REFUSED` |
| `OTHER` / `UNSPECIFIED` with text | `RawOutput`; the validator decides |
| no generation or blank text | `UNEXPECTED_FORMAT` with an estimate (012 note) |

**Rationale**:
- Users see the same result as in 012: `RATE_LIMITED` and `PROVIDER_ERROR` are both "analyser
  unavailable".
- Detail strings carry codes and class names only (NFR-SEC-08).
- Per-provider mappers would name provider types (ADR-0018). Rejected.

## R7. Token counts

**Decision**: use `getPromptTokens()` and `getCompletionTokens()`. When either is null, or both are
zero for an answer that has text, record the 012 estimate (characters ÷ 3 input, the whole output
limit) with `usage_estimated = true`.

## R8. Optional settings, defaults and the notice

`AiProperties` (`cooknote.ai.*`) changes:

- **Provider**: read from `spring.ai.model.chat` after `AnalyzerDefaults`: `fake` or any ID.
- **Model** (`COOKNOTE_AI_MODEL`): required for a live provider other than Anthropic. The provider's
  own default model is meaningless behind another company's URL (OpenAI's default model at Groq).
  Error: "Set COOKNOTE_AI_MODEL to the model name your provider uses".
- **Key**: required when the provider is live and not local, checked on `spring.ai.<id>.api-key`.
  Blank, `change-me` or `unused` fails startup with "<id> needs an API key: set COOKNOTE_AI_API_KEY in
  .env". The value is never printed.
- **Local** (`COOKNOTE_AI_LOCAL`): when unset, it defaults to `true` if the base URL's host is
  `localhost`, a loopback address or a private-network address (10/8, 172.16/12, 192.168/16, `*.local`),
  and to `false` otherwise. The address is only parsed, never looked up.
- **Notice name** (`COOKNOTE_AI_PROVIDER_NAME`): optional. When unset:
  - with a base URL, it is the main part of its host, capitalised: `api.groq.com` → `Groq`,
    `openrouter.ai` → `Openrouter`;
  - without one, it comes from a small table of provider IDs: `anthropic` → Anthropic, `openai` →
    OpenAI, `mistral-ai` → Mistral AI, `google-genai` → Google, `deepseek` → DeepSeek;
  - otherwise it is the ID capitalised.

  At most 50 characters: letters, digits, spaces, `.-&()`.
- **Prices** (`COOKNOTE_AI_INPUT/OUTPUT_PRICE_PER_MTOK`): optional. Blank means 0.10/0.50 for
  Anthropic and 0 otherwise. A live, non-local provider with both prices 0 logs at startup: "AI
  prices are 0: the monthly budget does not limit spending for <name>…".
- **Native schema** (`COOKNOTE_AI_NATIVE_SCHEMA`): default `true`.

`GET /api/v1/submissions/settings`: `aiProvider` becomes the display name (or `null`), and `aiLocal`
is new (contracts/submissions-api.md).

## R9. Usage records name the provider

**Decision**: V14 adds `analysis_usage.provider` (data-model.md). Existing rows are backfilled:
`fake` or `anthropic`. The admin "live attempts" count uses `provider <> 'fake'`.

## R10. Tests

**Decision**:

- **OpenAI-compatible** (the owner's Groq path): a new `StubOpenAiServer` (JDK `HttpServer`, like 012)
  answers `/v1/chat/completions` with:
  - success, `finish_reason: length`, `content_filter`;
  - 429, 500 and 400;
  - malformed JSON, empty `choices`, no `usage`, and a slow answer.

  It is reached through the auto-configured client with `COOKNOTE_ANALYZER=openai`,
  `COOKNOTE_AI_BASE_URL=http://localhost:<port>`, a model and a key, so only `.env`-style settings
  are used.
- **Anthropic**: the existing `StubAnthropicServer`, through its starter.
- **A provider the owner adds**: a Mockito `ChatModel` registered under a made-up ID
  (`test-provider`). It covers each exception kind in R6, each finish category, missing usage, and
  options with and without `StructuredOutputChatOptions`.
- **`AnalyzerDefaults`**: lowest precedence (the owner's value wins); the `claude` alias; the prefix
  table; `fake` adds nothing; local detection; the notice-name defaults.
- **`AnalyzerSelectionIT`**:
  - `fake` → no `ChatModel`;
  - `anthropic`, `claude` and `openai` → one;
  - an ID with no starter → the "add spring-ai-starter-model-<id>" message;
  - a missing key or model → fails, never printing a key.
- The test profile stays `fake`. No test reaches a real provider.

## R11. Accuracy evaluation for any provider

**Decision**: `LiveAccuracyEvaluation` boots a small Spring context with
`WebApplicationType.NONE`. Data source, JPA, Flyway, Session, Security and web auto-configuration are
excluded, and only the analyzer configuration is imported. The owner's real `application.yaml` and
environment pick the provider exactly as the app does. The report names the provider, model, base
URL host (never the key), prices and whether the native schema was used. It refuses to start when
the provider is `fake`.

## R12. Dependencies

| Change | Why |
|---|---|
| `spring-ai-anthropic` → `spring-ai-starter-model-anthropic` | Auto-configuration and the selector (R1). The same library. |
| **new** `spring-ai-starter-model-openai` (brings `openai-java-core` 4.101.0) | The owner's provider, Groq, and every other OpenAI-compatible service, hosted or local, configured in `.env` only |

The starters also bring `spring-ai-client-chat` and the chat-client and chat-memory
auto-configuration. These are unused and accepted. No frontend changes.

## T001 results (2026-12-14, before implementation)

Checked against the 2.1.0 jars (javap, metadata) and a throwaway probe against a loopback stub. No
live service was called. **The gate passes**; the corrections below replace the text above.

| # | Check | Result |
|---|---|---|
| 1 | `fake` creates no chat model | Holds, **only with every non-chat selector `none`**, `spring.ai.model.decision` included. The OpenAI starter's other models are on by default and fail startup without a key, whatever `spring.ai.model.chat` is. So the selectors are fixed in `application.yaml`, not added by `AnalyzerDefaults` (corrects R2). |
| 2 | Lowest-precedence defaults reach the auto-configuration; the owner's values win | Holds. |
| 3 | Chat starter IDs and property prefixes | `anthropic`, `openai`, `ollama`, `deepseek` → `spring.ai.<id>`; `mistral` (starter `…-mistral-ai`) → `spring.ai.mistralai`; `google-genai` → `spring.ai.google.genai`; `bedrock-converse` → `spring.ai.bedrock.converse` (AWS credentials, no API key). |
| 4 | Finish categories | `end_turn`, `stop` → `COMPLETED`; `max_tokens`, `length` → `TRUNCATED`; `refusal`, `content_filter` → `FILTERED`; unknown → `OTHER`. The OpenAI client reports the raw reason in upper case (`STOP`). |
| 5 | `statusCode()` | Public `int statusCode()` on the Anthropic **and** OpenAI service exceptions. |
| 6 | Missing key | Anthropic starts and would fail at the first call; OpenAI fails at startup with its own message. So the placeholder `unused` is always set when there is no OpenAI key, and CookNote's check rejects it for a hosted service. |
| 7 | `spring.ai.openai.base-url` | Used as written; the client appends `/chat/completions`. It **includes `/v1`**: `https://api.groq.com/openai/v1`, `http://localhost:11434/v1`. |

Also found:

- `spring.ai.retry.max-attempts` is the number of **retries**: it must be `0`, not `1` (corrects R2).
- With no base URL the OpenAI client reads `OPENAI_BASE_URL` from the environment. `AnalyzerDefaults`
  therefore sets `https://api.openai.com/v1`, so text goes where the notice says.
- `ChatModel.getDefaultOptions()` is deprecated for removal; `getOptions()` is used.
- The OpenAI client sends the schema with `strict: true`. The CookNote schema already meets strict
  rules (every property required, no additional properties).
- With no `usage` in the reply the response carries `EmptyUsage` (0/0), which R7 treats as missing.

## Found during implementation

- `openai-java-core` asks for `swagger-annotations` 2.2.31, which Maven picked over the 3.0.0 that
  springdoc needs, so `/v3/api-docs` failed with `NoSuchMethodError`. `backend/pom.xml` now manages
  `swagger-annotations` at 3.0.0.
- Jackson 2 parse errors are `IOException`s, so an unreadable answer looked like a failed
  connection. `ProviderFailures` excludes them, and the answer is charged at the estimate.
