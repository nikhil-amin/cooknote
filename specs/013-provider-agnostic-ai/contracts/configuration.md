# Contract: Configuration (feature 013)

Changes to `specs/001-project-foundation/contracts/configuration.md` and `.env.example`. An `.env`
written for feature 012 (`COOKNOTE_ANALYZER=claude` with `ANTHROPIC_API_KEY`) works unchanged.

## Switching model: `.env` only

| Setting | Required | Meaning |
|---|---|---|
| `COOKNOTE_ANALYZER` | — (default `fake`) | `fake`, `openai` (any OpenAI-compatible service), `anthropic` (`claude` still works), or the ID of a provider whose starter was added |
| `COOKNOTE_AI_MODEL` | yes, except Anthropic (defaults to `claude-haiku-5-5`) | The model name as the provider spells it |
| `COOKNOTE_AI_BASE_URL` | for any OpenAI-compatible service other than OpenAI itself | The service's address, for example `https://api.groq.com/openai/v1` (it includes `/v1`) |
| `COOKNOTE_AI_API_KEY` | for hosted services (Anthropic also reads `ANTHROPIC_API_KEY`) | **Secret**, only in `.env` |

### Examples

| Service | `COOKNOTE_ANALYZER` | `COOKNOTE_AI_BASE_URL` | Key | Notice says |
|---|---|---|---|---|
| Groq | `openai` | `https://api.groq.com/openai/v1` | yes | Groq |
| OpenRouter | `openai` | `https://openrouter.ai/api/v1` | yes | Openrouter (set `COOKNOTE_AI_PROVIDER_NAME=OpenRouter` to change) |
| OpenAI | `openai` | — | yes | OpenAI |
| Ollama on this PC | `openai` | `http://localhost:11434/v1` | no | local text |
| LM Studio on this PC | `openai` | `http://localhost:1234/v1` | no | local text |
| Anthropic | `anthropic` | — | yes | Anthropic |

## Optional settings

| Setting | Default | Meaning |
|---|---|---|
| `COOKNOTE_AI_PROVIDER_NAME` | the main part of the base URL's host (`api.groq.com` → Groq), else from the provider ID | The name in the entry form notice. At most 50 characters: letters, digits, spaces, `.-&()` |
| `COOKNOTE_AI_LOCAL` | `true` when the base URL is `localhost`, a loopback or a private-network address; otherwise `false` | Local: the notice says the text is not sent out, and no key is needed |
| `COOKNOTE_AI_INPUT_PRICE_PER_MTOK`, `COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK` | 0.10 / 0.50 for Anthropic, otherwise 0 | US$ per million tokens. With 0 for a hosted service, startup warns that the monthly budget does not limit spending |
| `COOKNOTE_AI_NATIVE_SCHEMA` | `true` | `false` for a model or server that rejects the output schema |
| `COOKNOTE_AI_MAX_OUTPUT_TOKENS` | 4096 | Anthropic's output limit; the fallback for the cost estimate |
| `COOKNOTE_ANALYSIS_TIMEOUT` | 30s | Unchanged; the provider timeout follows it. Raise it for slow local models |
| `COOKNOTE_AI_MONTHLY_BUDGET_USD`, `COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER` | unchanged | unchanged |

Anything more specific can still be set with Spring's own variables, for example
`SPRING_AI_OPENAI_CHAT_MAX_COMPLETION_TOKENS`. These win over CookNote's defaults.

## What CookNote does with them (research R2)

`application.yaml` sets `spring.ai.model.chat: ${COOKNOTE_ANALYZER:fake}`, switches every non-chat model off and sets the Anthropic output limit.
`AnalyzerDefaults` then adds, at the lowest precedence and for the chosen provider `<id>`:

- `COOKNOTE_AI_MODEL`, `_BASE_URL` and `_API_KEY` become `spring.ai.<id>.chat.model`, `.base-url`
  and `.api-key`;
- no retries, and the timeout;
- the provider's own address when none is set (Anthropic, OpenAI, Ollama).

## Adding a provider that is not OpenAI-compatible

1. Add its starter to `backend/pom.xml`, for example `spring-ai-starter-model-google-genai`. There is
   no version: it comes from the Spring AI BOM.
2. Set `COOKNOTE_ANALYZER=<id>`, `COOKNOTE_AI_MODEL` and, if hosted, `COOKNOTE_AI_API_KEY` in `.env`.
3. Run the accuracy evaluation (quickstart §3) before switching it on for users (ADR-0018).

No CookNote Java file changes.
