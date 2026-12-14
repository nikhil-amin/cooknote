# Contract change: Screens (feature 012)

Amends `specs/010-guided-recipe-creation/contracts/ui-screens.md` and the admin dashboard from
`specs/009-admin-area`. Styling uses the existing Seed packet tokens and components (ADR-0016),
with no new colours or font sizes.

## Recipe entry form (`RecipeEntryForm`: `/recipes/new` and `/in-review/:id`)

The form loads `GET /api/v1/submissions/settings` once.

**Character count** (FR-009). Below the Method field, a live count: "1,234 of 12,000 characters".
It counts code points of title + ingredients + method together and uses `aria-live="polite"`, only
announced when the count crosses 90% and 100%. Over the limit:
- the count uses the error style;
- the submit action stays enabled, so the server answer is shown;
- the server's `entry` error appears in the form's error summary, linked to the Method field.

Nothing typed is cleared.

**AI notice** (FR-008). Only when `aiProvider` is not `null`: an `InfoStrip` directly above the
Add recipe / Save changes button:

> Your title, ingredients and method are sent to Anthropic, an AI provider, to turn them into a
> recipe. Your photo and account details are not sent.

It is a normal paragraph, read in order by screen readers, and is not hidden behind a disclosure.
It is not shown when the fake is in use.

## Needs attention messages (`/in-review/:id`; the My Recipes card keeps its generic "Needs attention" label)

The message and Retry state follow `retry.blockedBy` first; `failure.kind` decides only when
`blockedBy` is `null`, `COOLDOWN` or `RETRY_LIMIT`.

| Condition | Message | Retry control |
|---|---|---|
| `blockedBy` = `BUDGET` (any `failure.kind`) | "AI review is paused until 1 January. It may resume sooner if the budget is raised. Your recipe is saved." | Disabled |
| `blockedBy` = `DAILY_LIMIT` (any `failure.kind`) | "Daily analysis limit reached. You can retry after 14:30." (local time from `availableInSeconds`) | Disabled until then, then enabled (existing `RetryCountdown` behaviour with a clock time) |
| `failure.kind` = `DAILY_LIMIT_REACHED`, `blockedBy` = other | "Daily analysis limit reached. You can retry now." | Unchanged |
| `ANALYSER_UNAVAILABLE` / `ANALYSIS_FAILED` (including refusals), `blockedBy` = other | Unchanged | Unchanged |

If Retry is pressed and the server answers `ANALYSIS_PAUSED` or `DAILY_ANALYSIS_LIMIT_REACHED`
(the state changed meanwhile), the page shows the matching message above and reloads the entry.

## Admin dashboard (`/admin`)

A fifth figure group, "AI usage this month":
- "US$1.24 of US$5.00";
- "37 AI reviews";
- when `budgetReached`, a `StateBadge` "Budget reached" with the text "New AI reviews are paused
  until next month or until the budget is raised."

Plain figures only, no charts.

## Accessibility

New text meets the existing contrast tokens, and nothing relies on colour alone. The scans at 320,
390 and 1280 px cover the form with the notice and the dashboard (SC-007).
