# Data Model: Provider-Agnostic AI Analysis (feature 013)

One table changes. Nothing else in the schema changes; no recipe or entry data is touched.

## `analysis_usage` (feature 012), one column added

| Column | Type | Rule |
|---|---|---|
| `provider` | `varchar(50) NOT NULL` | **New.** The analyzer ID the attempt went to: `fake`, `anthropic`, `openai`, or the ID of a provider the owner added (the value of `COOKNOTE_ANALYZER`, with `claude` stored as `anthropic`). Lower-case letters, digits and `-` only (`analysis_usage_provider_ck`). Never the display name, never a URL or key. |

Every other column is unchanged:

- `model` holds the model the provider reported, falling back to the configured model (research R4).
- `usage_estimated` is now also true when a provider reports no token counts (research R7).
- The prices are copied from the settings, and are 0 for a local model.

**Migration `V14__provider_agnostic_ai.sql`**:

1. Add `provider varchar(50)`, nullable at first.
2. Backfill: `'fake'` where `model = 'fake'`, `'anthropic'` for every other row (feature 012 had
   only those two analyzers).
3. Set `NOT NULL` and add `analysis_usage_provider_ck CHECK (provider ~ '^[a-z0-9-]{1,50}$')`.

No new index: the dashboard query already scans one month through `analysis_usage_started_idx`.

## Derived figures (admin dashboard, FR-ADM-03)

- *Attempts sent to the live provider this month*: rows this month with `provider <> 'fake'`.
  Feature 012 used `model <> 'fake'`, which gives the same rows for old data.
- *Spending this month*: the sum of `estimated_cost_usd`, whatever the provider. After a switch the
  month mixes providers, as the spec's edge case allows.

## Not stored

- The provider's display name, whether it is local, and its base URL: all are settings read at
  startup.
- Keys: in the environment only, never in the database.
