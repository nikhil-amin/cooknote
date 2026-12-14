# Contract: Simulated provider (test-only)

Two implementations follow these rules:

- `StubOpenAiServer` + `SimulatedRecipeAnswers` in backend test sources, for integration tests;
- `frontend/e2e/simulated-provider/` (`server.ts`, `rules.ts`), for the end-to-end run.

Neither is part of either application. Both bind to `127.0.0.1` only and never forward anything.

## Interface

OpenAI-compatible chat completions, as much as `ChatModelRecipeAnalyzer` uses:

- `POST /v1/chat/completions`. The key is not checked. The answer is
  `{ "id", "object": "chat.completion", "model": "<requested model>", "choices": [{ "index": 0,
  "finish_reason": "stop", "message": { "role": "assistant", "content": "<JSON text>" } }],
  "usage": { "prompt_tokens", "completion_tokens", "total_tokens" } }`.
- Tokens: prompt = request body length / 4, completion = content length / 4, rounded up.
- Any other path answers 404.

The recipe texts are read from the last user message, between the `<title>`, `<ingredients>` and
`<method>` tags that `ChatModelRecipeAnalyzer` writes.

## Directive lines

A line in any of the three texts that matches `^\s*#sim:([a-z-]+?)(-once)?\s*$` is a directive. It
is removed before the recipe is built. The first directive wins.

- Without `-once`, every request with it fails.
- With `-once`, only the first request whose whole body the simulator has not seen before fails,
  and later identical requests succeed. Tests make such texts unique (a random marker line), because
  one simulator outlives a single test.

| Mode | Answer |
|---|---|
| `empty` | 200, content `""` |
| `malformed` | 200, content `{"name": "Simulated recipe", "classification": "VE` |
| `wrong-format` | 200, content `["simulated", "array"]` |
| `missing-fields` | 200, a valid recipe object without `steps` |
| `partial` | 200, a valid recipe with `finish_reason: "length"` |
| `rule-violation` | 200, a valid recipe with `"prepMinutes": -5` |
| `provider-error` | HTTP 500, `{"error": {"message": "simulated"}}` |
| `rate-limited` | HTTP 429, `{"error": {"message": "simulated"}}` |
| `timeout` | a valid recipe after a delay longer than the analysis timeout (Java: 60 s, cancelled on close; Node: `COOKNOTE_E2E_PROVIDER_TIMEOUT_MS`, default 60000) |
| unknown mode | ignored; the line stays in the text |

## Valid recipe (no directive)

| Field | Value |
|---|---|
| `name` | the title, trimmed; `"Untitled recipe"` if empty |
| `classification` | `NON_VEG` if any ingredient line contains, case-insensitively as a whole word, one of: chicken, mutton, lamb, beef, pork, fish, prawn, prawns, shrimp, egg, eggs, crab; otherwise `VEG` |
| `ingredients` | one per non-blank line of the ingredients text: `{ "name": <trimmed line>, "quantity": null, "unit": null }` |
| `steps` | the method split after `.`, `!` or `?` followed by whitespace, and at line breaks; each trimmed; blanks dropped; at least one (the whole method) |
| `prepMinutes`, `cookMinutes`, `servings` | `null` |

Members are in the analyzer output schema order. Values are cut to the recipe limits (name 200
characters, at most 100 ingredients of 200 characters and 100 steps of 2,000), and a method with no
steps left gives the name as its one step. So the result always passes `DraftValidator`. The
journey tests depend only on the name, the ingredient names and the classification.

## Shared examples

Both implementations' unit tests check the same examples (copied into each test):

1. Title `Paneer tomato curry`, ingredients `two onions\nthree tomatoes\npaneer`, method
   `Chop. Fry well!` → VEG, 3 ingredients, steps `["Chop.", "Fry well!"]`.
2. Ingredients `500 g chicken\nsalt` → NON_VEG.
3. Ingredients `eggplant` → VEG (whole-word match only).
4. Method ending in `\n#sim:provider-error-once` → first request 500, the identical second one 200,
   with the directive absent from the steps.
