# Contract: Recipe Analyzer

> **Superseded in part by feature 010** — see the
> [010 contract](../../010-guided-recipe-creation/contracts/analyzer-contract.md). The analyzer receives the three texts, and a draft no longer has `notes`.

The internal contract every analyzer implements (ADR-0005). Business logic depends only on
this. The MVP has one implementation, `FakeRecipeAnalyzer`; no paid or live AI service is ever
called (FR-009, Constitution V).

## Interface

```java
package com.nikhilamin.cooknote.submission.analysis;

public interface RecipeAnalyzer {
    /**
     * Analyses one submission. May block; must stop promptly when the calling thread is
     * interrupted (the worker enforces the analysis timeout by interrupting it).
     * Must not throw for expected provider problems: return a ProviderFailure instead.
     */
    AnalyzerResult analyze(AnalysisRequest request);
}

public record AnalysisRequest(String originalText, int attemptNumber) {}

public sealed interface AnalyzerResult {
    /** The provider's raw answer: untrusted text that must pass DraftValidator. */
    record RawOutput(String body) implements AnalyzerResult {}

    /** The provider could not answer: PROVIDER_ERROR or RATE_LIMITED. */
    record ProviderFailure(FailureCategory category, String detail) implements AnalyzerResult {}
}
```

`detail` must not contain the submission text.

## Output schema

`RawOutput.body` must be one JSON object with **exactly** these members (all required, no
others; `null` allowed where stated):

| Member | JSON type | Null | Rules (FR-012, spec FR-022) |
|---|---|---|---|
| `name` | string | no | Not blank; ≤ 200 |
| `classification` | string | no | `VEG` or `NON_VEG` |
| `ingredients` | array of objects | no | 0–100 items (zero allowed in analyzer output) |
| `ingredients[].name` | string | no | Not blank; ≤ 200 |
| `ingredients[].quantity` | string | yes | ≤ 100; exactly as written by the user |
| `ingredients[].unit` | string | yes | ≤ 100; exactly as written |
| `steps` | array of strings | no | 1–100 items; each not blank, ≤ 2,000 |
| `prepMinutes` | integer | yes | 0–10,080; `null` = not specified |
| `cookMinutes` | integer | yes | 0–10,080; `null` = not specified |
| `servings` | string | yes | ≤ 100 |
| `notes` | array of strings | no | 0–20 items; each not blank, ≤ 500 |

Each ingredient object has exactly `name`, `quantity`, `unit`. Lengths count Unicode code
points. Integers must not have a fractional part (`10.0` is rejected).

## Validation outcome

`DraftValidator` turns a `RawOutput` into either a `Draft` or a failure, checking in this order
(research R7):

| Stage | Failure category |
|---|---|
| Body empty or whitespace | `EMPTY_RESPONSE` |
| Not parseable as JSON (incl. truncated) | `MALFORMED_OUTPUT` |
| Top level not an object | `UNEXPECTED_FORMAT` |
| Missing / unknown member, wrong type, fractional integer | `SCHEMA_VIOLATION` |
| Business rule broken (classification, blank, counts, lengths, range) | `RULE_VIOLATION` |

A `ProviderFailure` is recorded with its own category. The worker adds `TIMEOUT` (call exceeded
the analysis timeout), `UNEXPECTED_ERROR` (our own code failed) and recovery adds
`INTERRUPTED`.

## Accuracy obligations (every implementation)

From FR-AI-04 to FR-AI-12 and ADR-0009; the fake's rules are in [research R10](../research.md#r10-the-fake-analyzers-parsing-rules):

- Only ingredients named in the text; never invented.
- Quantities and units copied as written, including vague ones; never invented or converted.
- Durations only when stated explicitly; marination, soaking and resting never count as
  preparation.
- Steps in the original order and with the original techniques; wording may be simplified.
- Every ambiguity produces a note.

## Fake analyzer failure simulation

Active only when `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION=true`. A line `#fake:<mode>` (every
attempt) or `#fake:<mode>-once` (attempt 1 only) anywhere in the text; the line itself is never
part of the parsed recipe. Modes: `empty`, `malformed`, `wrong-format`, `missing-fields`,
`partial`, `rule-violation`, `provider-error`, `rate-limited`, `timeout` (table in
[research R11](../research.md#r11-deliberate-failure-simulation-fr-011)). When the setting is
off, the line is ordinary text.
