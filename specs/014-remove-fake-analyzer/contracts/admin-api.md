# Contract change: Admin API (feature 014)

Amends `specs/012-live-ai-analyzer/contracts/admin-api.md`. Only the differences are listed.

## Changed: `GET /api/v1/admin/dashboard` (FR-ADM-03 amended)

```json
"ai": {
  "configured": false,
  "monthSpendUsd": "0.00",
  "monthBudgetUsd": "5.00",
  "monthLiveAttempts": 0,
  "budgetReached": false
}
```

| Member | Meaning |
|---|---|
| `ai.configured` *(new)* | Whether an analyzer is configured |
| `ai.monthLiveAttempts` | Unchanged; rows from before feature 014 with provider `fake` are still excluded |

## Changed: `POST /api/v1/admin/submissions/{id}/retry`

| Status | Problem `code` | When |
|---|---|---|
| 503 | `ANALYSIS_NOT_CONFIGURED` *(new)* | No analyzer is configured. Checked after the throttle and before `ANALYSIS_PAUSED`; the `RETRY_REQUESTED` audit entry is still written, as for `ANALYSIS_PAUSED` |
