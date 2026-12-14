# Contract change: Recipe Analyzer (feature 012)

Amends `specs/003-ai-recipe-creation/contracts/analyzer-contract.md` as changed by
`specs/010-guided-recipe-creation/contracts/analyzer-contract.md`. Only the differences are
listed. The output schema, validation order and `Draft` are unchanged. The rule "no paid or live AI
service is called" is replaced by ADR-0017: the live analyzer is used only when
`COOKNOTE_ANALYZER=claude`, and never by automated tests.

## Interface

```java
public interface RecipeAnalyzer {
    AnalyzerResult analyze(AnalysisRequest request);   // unchanged semantics

    /** Which model and prompt this analyzer uses; known before any call (research R6, R7). */
    AnalyzerInfo info();
}

public record AnalyzerInfo(String model, String promptVersion) {}
```

| Implementation | `info()` |
|---|---|
| `FakeRecipeAnalyzer` (default, all tests) | `("fake", "fake")` |
| `ClaudeRecipeAnalyzer` (`COOKNOTE_ANALYZER=claude`) | `(COOKNOTE_AI_MODEL, "recipe-analysis-v1")` |

## Results

```java
public record Usage(String model, String promptVersion, int inputTokens, int outputTokens, boolean estimated) {}

public sealed interface AnalyzerResult {
    record RawOutput(String body, @Nullable Usage usage) implements AnalyzerResult {}
    record ProviderFailure(FailureCategory category, String detail, @Nullable Usage usage) implements AnalyzerResult {}
}
```

- `usage` holds the reply's tokens whenever they can be read. It is `null` when nothing was billed
  (connection refused, HTTP error); the worker then records the attempt with zero tokens.
- It is the estimate from research R6 (`estimated = true`) when the call may have been billed but
  the tokens are unknown: a timeout, a crash, an unreadable reply, or a reply with no content
  (Spring AI drops its stop reason and usage; note on ADR-0017).
- `toString()` of `Usage`, `RawOutput` and `ProviderFailure` never includes the body or any text.

## Categories an analyzer may return

Widened from `PROVIDER_ERROR` and `RATE_LIMITED`:

| Category | When (live analyzer) |
|---|---|
| `RATE_LIMITED` | HTTP 429 |
| `PROVIDER_ERROR` | HTTP 5xx or 529, other HTTP errors, connection failure, unexpected exception |
| `REFUSED` *(new)* | Stop reason `refusal` |
| `MALFORMED_OUTPUT` | Stop reason `max_tokens` (detail "output limit reached") |
| `UNEXPECTED_FORMAT` | Any other unexpected stop reason, or a reply with no content (whatever its stop reason) |

Any other category returned by an analyzer is turned into `PROVIDER_ERROR`, as before.
`BUDGET_REACHED` and `DAILY_LIMIT_REACHED` are set only by the worker (research R8), never by an
analyzer.

## `ClaudeRecipeAnalyzer` request (research R3)

| Item | Value |
|---|---|
| Model | `COOKNOTE_AI_MODEL` (default `claude-haiku-5-5`) |
| System | `submission/prompts/recipe-analysis-v1.txt` |
| User message | `<title>…</title>\n<ingredients>…</ingredients>\n<method>…</method>`. The title and ingredients tags are left out for legacy entries; `</` inside a text becomes `<\/` in the request copy only |
| Output format | Native structured output with `submission/prompts/analyzer-output.schema.json` (strict form of the output schema: `additionalProperties: false`, all members required, nullable as type unions) |
| `max_tokens` | `COOKNOTE_AI_MAX_OUTPUT_TOKENS` (default 4096) |
| Effort | `low` |
| Thinking | Not set (the model's adaptive default) |
| `temperature` / `top_p` / `top_k` | **Never sent** (rejected by Haiku 5.5) |
| Retries | None (SDK `maxRetries = 0`, no retry template) |
| Timeout | `COOKNOTE_ANALYSIS_TIMEOUT` − 2 s, minimum 5 s |

Only the three texts are sent; never photos, usernames, IDs or other data (FR-005).

## Validation

Unchanged: `RawOutput.body` goes through `DraftValidator` and the recipe save rules. Native
structured output makes a valid body more likely, but nothing relies on it.
