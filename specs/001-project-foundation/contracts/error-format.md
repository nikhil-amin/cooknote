# Contract: API Error Format

All error responses from `/api/**` use **RFC 9457 Problem Details** with content type
`application/problem+json`.

## Members

| Member | Always | Description |
|---|---|---|
| `type` | yes | `about:blank` unless a specific problem type is defined |
| `title` | yes | Short summary for the HTTP status (e.g. "Not Found") |
| `status` | yes | HTTP status code, same as the response status |
| `detail` | yes | Human-readable explanation, safe for end users |
| `instance` | yes | Path of the request that failed |
| `code` | no | Stable machine-readable code (later features, e.g. `USERNAME_TAKEN`) |
| `correlationId` | 5xx | Opaque ID, also written to the server log with the stack trace |

## Examples

Unknown API path:

```json
{
  "type": "about:blank",
  "title": "Not Found",
  "status": 404,
  "detail": "No resource exists at this path.",
  "instance": "/api/v1/does-not-exist"
}
```

Unexpected failure:

```json
{
  "type": "about:blank",
  "title": "Internal Server Error",
  "status": 500,
  "detail": "An unexpected error occurred. Please try again later.",
  "instance": "/api/v1/status",
  "correlationId": "4f1c2a9e-7b1d-4c8e-9a51-2f0d3c6b8e17"
}
```

## Guarantees

- Never contains stack traces, exception class names, SQL or internal messages (FR-016).
- Framework errors (404, 405, 400 malformed body, 415) are mapped to this format.
- Later features add `code` values and validation details (e.g. an `errors` array) as
  extension members, without changing the core members.
