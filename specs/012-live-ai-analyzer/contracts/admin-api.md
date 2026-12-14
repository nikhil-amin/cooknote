# Contract change: Admin API (feature 012)

Amends `specs/009-admin-area/contracts/admin-api.md`. Only the differences are listed.

## Changed: `GET /api/v1/admin/dashboard` (FR-017, FR-ADM-03 amended)

```json
{
  "totalUsers": 128,
  "totalRecipes": 945,
  "pendingSubmissions": 3,
  "failedSubmissions": 7,
  "ai": {
    "monthSpendUsd": "1.24",
    "monthBudgetUsd": "5.00",
    "monthLiveAttempts": 37,
    "budgetReached": false
  }
}
```

| Member | Meaning |
|---|---|
| `ai.monthSpendUsd` | Sum of estimated attempt costs since 00:00 UTC on the 1st of this month, two decimals, as a string |
| `ai.monthBudgetUsd` | `COOKNOTE_AI_MONTHLY_BUDGET_USD`, two decimals, as a string |
| `ai.monthLiveAttempts` | Attempts this month sent to a live model (model other than `fake`) |
| `ai.budgetReached` | `monthSpendUsd >= monthBudgetUsd` |

No per-user figures, texts or outputs. Reading the dashboard is not audited, as before.

## Changed: `POST /api/v1/admin/submissions/{id}/retry`

| Status | Code | When |
|---|---|---|
| 503 | `ANALYSIS_PAUSED` *(new)* | The month's budget is used up; same members and header as the owner retry. Checked after the throttle, before the status. The `RETRY_REQUESTED` audit entry is still written |

The daily limit never applies to an administrator's retry (FR-011).

## Changed: submission details

`failureCategory` in the details and attempt history can also be `REFUSED`, `BUDGET_REACHED` or
`DAILY_LIMIT_REACHED`. Attempts do not show usage (the spec asks only for dashboard figures).
