# Contract: Analyzer (feature 013)

Replaces the live-analyzer parts of `specs/012-live-ai-analyzer/contracts/analyzer-contract.md`. The
`RecipeAnalyzer` interface, `AnalysisRequest`, `AnalyzerResult`, `Usage` (unchanged fields),
`FailureCategory`, the output schema, the prompt `recipe-analysis-v1` and `DraftValidator` are
**unchanged**.

## Implementations

| Analyzer | When | Provider types used |
|---|---|---|
| `FakeRecipeAnalyzer` | `COOKNOTE_ANALYZER=fake` (default; every test profile) | none |
| `ChatModelRecipeAnalyzer` (replaces `ClaudeRecipeAnalyzer`) | any other value | none: only Spring AI `chat.*` and `model.tool.StructuredOutputChatOptions` |

Exactly one `RecipeAnalyzer` bean exists.

## Request

- Messages: system = the prompt; user = the three texts between tags (unchanged from 012).
- Options: `chatModel.getDefaultOptions()`. When it implements `StructuredOutputChatOptions` and
  `COOKNOTE_AI_NATIVE_SCHEMA=true`, the call uses `mutate().outputSchema(<schema>)`. Nothing else is
  set per call: no model, output limit, effort or sampling parameters (research R5).
- At most one `ChatModel.call` per `analyze`. Retries are off through CookNote's provider defaults
  (research R2).

## Result mapping

As in research R6 (exceptions and finish reasons) and R7 (token counts).

`Usage(model, promptVersion, inputTokens, outputTokens, estimated)`:

- `model` is the response's model, falling back to the configured one.
- When token counts are missing, the estimate is used and `estimated = true`.

`AnalyzerInfo` gains `provider` (the analyzer ID), and the worker stores it in
`analysis_usage.provider`. `AnalyzerInfo.free()` is unchanged: only the fake is free by rule.
Local models are free because their prices are 0.

## Guarantees (unchanged from 012, now for every provider)

- Only the title, ingredients and method are sent.
- Detail strings and logs carry status codes, categories and class names, never text or keys.
- `analyze` never throws for a provider problem, and returns promptly when interrupted.
