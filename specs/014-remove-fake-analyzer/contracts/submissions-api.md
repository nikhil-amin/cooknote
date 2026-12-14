# Contract change: Submissions API (feature 014)

Amends `specs/012-live-ai-analyzer/contracts/submissions-api.md` and
`specs/013-provider-agnostic-ai/contracts/submissions-api.md`. Only the differences are listed.

## Changed: `GET /api/v1/submissions/settings`

```json
{ "maxEntryCharacters": 12000, "aiConfigured": false, "aiProvider": null, "aiLocal": false }
```

| Member | Meaning |
|---|---|
| `aiConfigured` *(new)* | `true` when an analyzer is configured; `false` when AI analysis is not set up |
| `aiProvider` | Unchanged; always `null` when `aiConfigured` is `false` |
| `aiLocal` | Unchanged; always `false` when `aiConfigured` is `false` |

## Changed: submission responses, `retry` (FAILED only)

`retry.blockedBy` gains **`NOT_CONFIGURED`**, which takes precedence over `BUDGET`, `DAILY_LIMIT`,
`COOLDOWN` and `RETRY_LIMIT`. With it: `allowed: false` and `availableInSeconds: null`.

## Changed: `POST /api/v1/submissions/{id}/retry`

Checked first, before the budget check of feature 012. The refusal records `RETRY_REFUSED`, creates
no attempt and uses no retry:

| Status | Problem `code` | When |
|---|---|---|
| 503 | `ANALYSIS_NOT_CONFIGURED` *(new)* | No analyzer is configured. No `Retry-After` header |

Detail: "AI analysis is not set up yet. Your recipe will be analysed once it is."

## Unchanged

`POST /submissions` and `PUT /submissions/{id}` (an edit of a failed entry makes it wait again) and
`DELETE` work as before while not configured. Entries stay `PENDING_ANALYSIS`.
