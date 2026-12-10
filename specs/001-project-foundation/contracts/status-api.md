# Contract: System Status API

`GET /api/v1/status` — public, no authentication, no request body.

## Responses

| Condition | HTTP | Body `status` | `components.database` |
|---|---|---|---|
| Database reachable | `200 OK` | `UP` | `UP` |
| Database unreachable or check exceeds 2 s | `503 Service Unavailable` | `DEGRADED` | `DOWN` |

Content type: `application/json`. Response time: at most about 3 s in either case.

```json
{
  "status": "UP",
  "components": {
    "backend": "UP",
    "database": "UP"
  },
  "checkedAt": "2026-12-09T10:15:30Z"
}
```

Degraded example:

```json
{
  "status": "DEGRADED",
  "components": {
    "backend": "UP",
    "database": "DOWN"
  },
  "checkedAt": "2026-12-09T10:16:02Z"
}
```

## Guarantees

- The body shape is identical for 200 and 503, so clients parse one schema.
- No component versions, hostnames, ports, exception messages or timings (FR-008).
- Not cached: `Cache-Control: no-store`.
- Documented in the locally served OpenAPI description (FR-017).

## Client behaviour (frontend)

- Poll every 10 s while the page is visible.
- A 200 or 503 with a valid body → render the reported states.
- A network error, a non-JSON body or any other status → "Backend unreachable" state.
