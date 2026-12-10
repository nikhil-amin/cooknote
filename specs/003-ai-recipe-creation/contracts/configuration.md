# Contract: Configuration Additions

Extends the [001 configuration contract](../../001-project-foundation/contracts/configuration.md)
and [002 additions](../../002-accounts-auth/contracts/configuration.md). Every setting below is
added to `.env.example` (with a description) and to the 001 contract table in the same change.
None is secret and none is required.

| Setting | Default | `.env.example` | Used by | Description | Source |
|---|---|---|---|---|---|
| `COOKNOTE_SUBMISSION_RETRY_COOLDOWN` | `60s` | `60s` | backend | Wait after a failed analysis before the owner can retry | FR-016, OD-03 |
| `COOKNOTE_SUBMISSION_MAX_RETRIES` | `5` | `5` | backend | Owner retries allowed per submission | FR-017, OD-03 |
| `COOKNOTE_ANALYSIS_TIMEOUT` | `30s` | `30s` | backend | An analysis taking longer fails as timed out | FR-013 |
| `COOKNOTE_ANALYSIS_LEASE` | `2m` | `2m` | backend | How long a claimed analysis may run before recovery treats it as interrupted; must be longer than the timeout | FR-019 |
| `COOKNOTE_ANALYSIS_MAX_RECOVERIES` | `3` | `3` | backend | Automatic recoveries per submission before it becomes FAILED | FR-019 |
| `COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION` | `false` | **`true`** | backend | Honour `#fake:<mode>` lines in recipe text to simulate analyzer failures (local development and tests only) | FR-011 |

Durations use Spring Boot's format (`30s`, `2m`, `24h`).

Bound in `application.yaml` under `cooknote.analysis.*` and read by `SubmissionProperties`.

## Internal, not in `.env`

| Property | Default | `test` profile | Purpose |
|---|---|---|---|
| `cooknote.analysis.poller-enabled` | `true` | `false` | Lets integration tests drive the worker step by step (research R3) |
| `cooknote.analysis.fake-failure-simulation` | from env | `true` | as above |

## Rules

- Startup fails with a clear message if a duration is not positive, a count is negative, or the
  lease is not longer than the analysis timeout.
- Startup diagnostics add one line:
  `Analysis: fake analyzer, failure simulation on|off, timeout 30s, retry cooldown 60s, max retries 5`.
  When simulation is on it is therefore visible in every local run's log.
