# Contract: UI screens (feature 014)

Amends `specs/012-live-ai-analyzer/contracts/ui-screens.md` and the notice rules of feature 013.
These use only the existing `notice` and dashboard patterns and design tokens (ADR-0016).

## Entry form notice (Add Recipe `/recipes/new`, unfinished entry `/in-review/:id` while editable)

| Settings | Notice |
|---|---|
| `aiConfigured` = `false` | "AI analysis is not set up yet. Your recipe will be saved, and analysed once it is." |
| hosted provider | unchanged (013): names the provider |
| local model | unchanged (013) |

Only one notice is shown at a time. The old rule "no notice with the fake" is gone. The notice is a
normal paragraph, read in order by screen readers.

## Waiting entry (`/in-review/:id`, status `PENDING_ANALYSIS`, `aiConfigured` = `false`)

The page shows the same notice above the form. The My Recipes card keeps its "In review" label.

## Needs attention (`/in-review/:id`, status `FAILED`)

| Condition | Message | Retry control |
|---|---|---|
| `blockedBy` = `NOT_CONFIGURED` | "AI analysis is not set up yet. You can still change or delete this recipe; it will be analysed once AI is set up." | Hidden, as for `BUDGET` |

If Retry is pressed and the server answers `ANALYSIS_NOT_CONFIGURED`, the page shows this message
and reloads the entry.

## Admin dashboard (`/admin`)

When `ai.configured` is `false`, the AI section shows the line "AI analysis is not set up. Entries
wait until a provider is configured." before the figures. The figures stay. On the submission
details page, Retry answers `ANALYSIS_NOT_CONFIGURED` with the same sentence in the existing error
area.
