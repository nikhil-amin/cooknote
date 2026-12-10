# Data Model: Project Foundation

This feature persists **no domain data** (FR-028). The models below are computed or
configuration-level only; they become the shared building blocks for later features.

## Database

| Migration | Content | Purpose |
|---|---|---|
| `V1__baseline.sql` | Comment only; no objects | Establishes Flyway history so the schema version is `1` |

- Flyway history table: `flyway_schema_history` (managed by Flyway).
- Applied migrations are never edited (Constitution VI). Feature 002 onward adds `V2+`.

## SystemStatus (computed per request, not stored)

| Field | Type | Values | Notes |
|---|---|---|---|
| `status` | enum | `UP`, `DEGRADED` | `UP` only when every component is `UP` |
| `components.backend` | enum | `UP` | The backend answered, so it is always `UP` |
| `components.database` | enum | `UP`, `DOWN` | `SELECT 1` within a 2 s timeout |
| `checkedAt` | timestamp | ISO-8601 UTC | Time of the check |

Rules:
- Overall status `DEGRADED` ⇔ at least one component `DOWN`.
- No versions, hostnames, error messages or timings are included (FR-008).

## ApiError (RFC 9457 problem details)

| Field | Required | Notes |
|---|---|---|
| `type` | yes | `about:blank` for generic HTTP errors; URI for typed errors in later features |
| `title` | yes | Short, standard phrase for the status |
| `status` | yes | HTTP status code |
| `detail` | yes | Human-readable, safe to show to users; generic for 5xx |
| `instance` | yes | Request path |
| `code` | no | Machine-readable error code (extension member; used by later features) |
| `correlationId` | 5xx only | Matches the server log entry for the failure |

See [contracts/error-format.md](contracts/error-format.md).

## ConfigurationSetting (documentation model)

Each environment setting has a name, description, required flag, safe local default (if any)
and a secret flag. The authoritative list is [contracts/configuration.md](contracts/configuration.md),
mirrored in the committed `.env.example`.
