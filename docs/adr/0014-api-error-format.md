# ADR-0014: API error format

- **Status:** Accepted
- **Date:** 2026-12-10
- **Deciders:** Project owner

## Context

Every later feature (accounts, recipes, analysis jobs, administration) returns errors to the
React client. Without one agreed format, each endpoint would invent its own error body, the
client would need per-endpoint parsing, and internal details such as stack traces, SQL or
exception messages could leak to users (NFR-SEC-07). Feature 001 (FR-015, FR-016) needs the
format fixed before any business endpoint exists.

## Decision

- All API endpoints live under the versioned prefix `/api/v1`.
- Every error response from `/api/**` uses **RFC 9457 Problem Details** with content type
  `application/problem+json`, built with Spring's `ProblemDetail`.
- Core members are always present: `type` (`about:blank` unless a specific problem type is
  defined), `title`, `status`, `detail` (safe for end users) and `instance` (request path).
- Two extension members are reserved:
  - `code`: a stable, machine-readable error code (for example `USERNAME_TAKEN`) that the
    client may switch on. Added by later features; never required.
  - `correlationId`: present on 5xx responses. A random UUID that is also written to the
    server log with the stack trace, so a user-reported failure can be traced.
- One `@RestControllerAdvice` (`ApiExceptionHandler`) extends `ResponseEntityExceptionHandler`,
  so framework errors (404, 405, 400, 415) use the same format. A catch-all handler turns any
  other exception into a generic 500. `server.error.include-stacktrace` and
  `include-message` are `never`.
- Later features add validation details (for example an `errors` array) as further extension
  members, without changing the core members.

The full contract is in
[specs/001-project-foundation/contracts/error-format.md](../../specs/001-project-foundation/contracts/error-format.md).

## Consequences

- The client parses one error shape everywhere and shows `detail` directly.
- Internal failures never reveal implementation details; support relies on `correlationId`
  and the server log.
- New error types must add a `code` (and optionally a `type` URI) rather than a new body
  shape. Changing a core member is a breaking API change and needs a new ADR.
- Spring Framework omits `type` when it is `about:blank`; the handler sets it explicitly so
  the member is always present, as the contract requires.

## Alternatives considered

- **Custom error envelope** (`{ "error": { … } }`): non-standard, more code, no framework
  support for framework-generated errors.
- **Spring Boot's default `/error` JSON**: inconsistent with RFC 9457 and harder to keep free
  of internal details.
- **Unversioned paths**: simpler now, but no room to evolve the API without breaking the
  client.
