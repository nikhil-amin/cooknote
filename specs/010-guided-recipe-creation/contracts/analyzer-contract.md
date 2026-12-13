# Contract change: Recipe Analyzer (feature 010)

Amends `specs/003-ai-recipe-creation/contracts/analyzer-contract.md`. Only the differences are
listed. Everything else is unchanged: the interface, `AnalyzerResult`, the validation order, the
failure categories, and the rule that no paid or live AI service is called (ADR-0005, OD-01).

## Request

```java
public record AnalysisRequest(
        @Nullable String title,        // null only for entries created before feature 010
        @Nullable String ingredients,  // null only for entries created before feature 010
        String method,
        int attemptNumber) {}
```

`toString()` must not include any of the texts.

## Output schema

The `notes` member is **removed** (FR-025, FR-AI-03 item 8 and FR-AI-12 amended). The body must
have exactly these members: `name`, `classification`, `ingredients`, `steps`, `prepMinutes`,
`cookMinutes` and `servings`, with the same rules as before. A body that still contains `notes` is
an unknown member: `SCHEMA_VIOLATION`.

## How the result is used

- The recipe's **name** is the request's `title`, trimmed, when present. The analyzer's `name` is
  used only when `title` is `null`.
- After validation, the content must also pass the recipe save rules: at least 1 ingredient and at
  least 1 step. If it does not, the attempt fails with `RULE_VIOLATION`. Its detail lists field
  paths and codes only.
- A valid result creates the recipe at once, as private (Constitution V 2.0.0). There is no review
  step.

## FakeRecipeAnalyzer behaviour

| Output | Source |
|---|---|
| `name` | `title`; for legacy entries, the existing first-line rule over `method` |
| `ingredients` | One per non-blank line of `ingredients`: leading quantity and unit by the existing patterns, the rest is the name, and the whole line is the name when nothing is recognised. Legacy entries: the existing word-list detection over `method` |
| `steps` | Sentences of `method`, as today |
| `prepMinutes`, `cookMinutes`, `servings` | From `method`, as today (never invented) |
| `classification` | Over all three texts, as today |
| Failure simulation | `#fake:<mode>[-once]` lines in `method` (only when `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`); removed before parsing |
