# Contract: UI changes (feature 013)

Only the AI notice on the recipe entry form (`RecipeEntryForm`, on `/recipes/new` and
`/in-review/:id`) changes. Its position, its style (`InfoStrip` / `.notice`, directly above the
submit button), and the rule that it is a normal paragraph read in order are unchanged from 012
(`ui-screens.md`). It is never shown read-only.

| Settings | Text |
|---|---|
| hosted (`aiProvider` = *Name*) | "Your title, ingredients and method are sent to *Name*, an AI provider, to turn them into a recipe. Your photo and account details are not sent." |
| local (`aiLocal`) | "Your title, ingredients and method are analysed by an AI model on this server and are not sent to an outside service. Your photo and account details are not used." |
| fake | no notice |

With `aiProvider: "Anthropic"` the hosted text is exactly the text of 012.

Accessibility: the existing scans at 320, 390 and 1280 px cover both texts (SC-004). The component
tests check all three rows of the table.
