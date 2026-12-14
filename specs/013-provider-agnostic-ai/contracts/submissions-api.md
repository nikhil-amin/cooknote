# Contract: Submissions API changes (feature 013)

Only `GET /api/v1/submissions/settings` changes (feature 012 contract, `submissions-api.md`). Every
other submissions endpoint, and every admin endpoint, is unchanged.

## `GET /api/v1/submissions/settings`

Same access rules as before: signed in, role `USER`, no CSRF token.

```json
{ "maxEntryCharacters": 12000, "aiProvider": "OpenRouter", "aiLocal": false }
```

| Member | Meaning |
|---|---|
| `maxEntryCharacters` | Unchanged. |
| `aiProvider` | **Changed.** It was the fixed value `"ANTHROPIC"`. It is now the display name when a hosted live analyzer is on: `COOKNOTE_AI_PROVIDER_NAME`, or by default a readable form of the provider ID (research R8). It is `null` with the fake, and `null` when `aiLocal` is true. |
| `aiLocal` | **New.** `true` when a live analyzer is on and `COOKNOTE_AI_LOCAL=true`; otherwise `false`. |

What the form shows for each combination:

| `aiProvider` | `aiLocal` | Notice |
|---|---|---|
| `null` | `false` | none (fake) |
| a name | `false` | hosted notice naming it |
| `null` | `true` | local notice |

The frontend is the only client, and changes in the same feature. The name is shown as plain text,
never as HTML.
