# Contract: Admin API

> **Superseded in part by feature 010** — see the
> [010 contract](../../010-guided-recipe-creation/contracts/admin-api.md). There is no `ANALYSIS_READY` status, and administrators see the title, ingredients and method.

**Feature**: [../spec.md](../spec.md) | **Research**: [../research.md](../research.md)

All endpoints are under `/api/v1`, JSON, `Cache-Control: no-store`, errors as RFC 9457 problem
details with a `code` member (ADR-0014). State-changing requests need the `X-XSRF-TOKEN` header
(ADR-0006).

## Access rules (FR-004, FR-007, R2)

| Path | Anonymous | `USER` | `ADMIN` |
|---|---|---|---|
| `/api/v1/admin/**` | 401 `NOT_AUTHENTICATED` | 403 `ACCESS_DENIED` | allowed |
| `GET /api/v1/account`, `PUT /api/v1/account/password` | 401 | allowed | allowed |
| `GET`/`POST`/`DELETE /api/v1/session`, `POST /api/v1/accounts`, `GET /api/v1/status`, `GET /api/v1/public/**`, `GET /api/v1/photos/**` | allowed | allowed | allowed (as anonymous for content) |
| Every other endpoint (submissions, recipes, bookmarks, username change, account deletion, …) | 401 | allowed | 403 `ACCESS_DENIED` |

The 401 and 403 bodies are the existing ones and contain no admin data.

## `GET /api/v1/admin/dashboard` (FR-010)

```json
{
  "totalUsers": 128,
  "totalRecipes": 945,
  "pendingSubmissions": 3,
  "failedSubmissions": 7
}
```

| Member | Meaning |
|---|---|
| `totalUsers` | Accounts with role `USER` |
| `totalRecipes` | All saved recipes, private and public |
| `pendingSubmissions` | Submissions in `PENDING_ANALYSIS` or `PROCESSING` |
| `failedSubmissions` | Submissions in `FAILED` |

## `GET /api/v1/admin/submissions?status=FAILED&cursor=…&size=20` (FR-011, FR-012)

| Parameter | Rule |
|---|---|
| `status` | Required. One of `PENDING_ANALYSIS`, `PROCESSING`, `FAILED`, `ANALYSIS_READY`. `SAVED` or anything else → 400 `VALIDATION_FAILED` (field `status`, code `INVALID`; missing: `REQUIRED`) |
| `cursor` | Optional, opaque, from the previous page's `nextCursor`. Malformed → 400 `VALIDATION_FAILED` |
| `size` | 1–50, default 20. Out of range → 400 `VALIDATION_FAILED` (code `OUT_OF_RANGE`) |

Ordered by last status change, newest first.

```json
{
  "items": [
    {
      "id": "6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
      "status": "FAILED",
      "ownerUsername": "priya_cooks",
      "submittedAt": "2026-12-13T09:15:02Z",
      "statusChangedAt": "2026-12-13T09:15:40Z",
      "attemptCount": 3,
      "textPreview": "I take two onions and three tomatoes, chop them finely. Heat some oil, add mustard seeds and curry leaves. Then add…"
    }
  ],
  "nextCursor": "MjAyNi0xMi0xM1Q…"
}
```

`nextCursor` is `null` on the last page. `textPreview` is at most 120 characters plus `…`.

## `GET /api/v1/admin/submissions/{id}` (FR-013, FR-014)

Writes a `SUBMISSION_VIEWED` audit entry (FR-018).

```json
{
  "id": "6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
  "status": "FAILED",
  "ownerUsername": "priya_cooks",
  "submittedAt": "2026-12-13T09:15:02Z",
  "statusChangedAt": "2026-12-13T09:15:40Z",
  "originalText": "I take two onions …",
  "attempts": [
    {
      "number": 1,
      "trigger": "SUBMISSION",
      "triggeredByUsername": null,
      "startedAt": "2026-12-13T09:15:03Z",
      "finishedAt": "2026-12-13T09:15:04Z",
      "outcome": "FAILED",
      "failureCategory": "PROVIDER_ERROR",
      "failureDetail": "Simulated provider error"
    },
    {
      "number": 2,
      "trigger": "ADMIN_RETRY",
      "triggeredByUsername": "kitchen_ops",
      "startedAt": "2026-12-13T10:02:11Z",
      "finishedAt": null,
      "outcome": "IN_PROGRESS",
      "failureCategory": null,
      "failureDetail": null
    }
  ]
}
```

| Member | Meaning |
|---|---|
| `trigger` | `SUBMISSION`, `OWNER_RETRY`, `RECOVERY` or `ADMIN_RETRY` |
| `triggeredByUsername` | The administrator's current username for `ADMIN_RETRY`; otherwise `null` |
| `outcome` | `IN_PROGRESS`, `SUCCEEDED`, `FAILED` or `INTERRUPTED` |
| `failureCategory`, `failureDetail` | For `FAILED` and `INTERRUPTED` attempts; otherwise `null` |

There is never a `draft`, recipe or photo member.

| Status | Code | When |
|---|---|---|
| 200 | — | Submission in one of the four visible statuses |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown, malformed ID, deleted, or `SAVED` — all identical (FR-012) |

## `GET /api/v1/admin/submissions/{id}/status` (FR-017, FR-018)

For the details page to poll while a submission is waiting or being analysed. It carries no
content, so it is **not** audited; the page requests the audited details above again only when
`status` or `statusChangedAt` has changed, so an open page does not add an audit entry per poll.

```json
{ "id": "…", "status": "PROCESSING", "statusChangedAt": "2026-12-13T09:20:01Z" }
```

| Status | Code | When |
|---|---|---|
| 200 | — | Submission in one of the four visible statuses |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown, malformed ID, deleted, or `SAVED` — identical to the details 404 |

## `POST /api/v1/admin/submissions/{id}/retry` (FR-015, FR-016)

No body. Writes a `RETRY_REQUESTED` audit entry in every case.

| Status | Code | When |
|---|---|---|
| 202 | — | Accepted: the submission is now `PENDING_ANALYSIS`; body is the detail response above |
| 200 | — | Already `PENDING_ANALYSIS` or `PROCESSING` (a simultaneous retry won); body is the current detail; nothing changed |
| 409 | `SUBMISSION_STATUS_CONFLICT` | `ANALYSIS_READY`; `currentStatus` member |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown, deleted or `SAVED` |
| 429 | `ADMIN_RETRY_THROTTLED` | More than the per-minute limit for this administrator; `retryAfterSeconds` member and `Retry-After` header |

The owner retry cooldown and limit never apply, and the owner's `retriesUsed` is unchanged. If the
administrator's attempt (or an automatic recovery of it) fails again, the owner's cooldown is not
restarted: it still counts from the owner's last failure. The
submission row is locked while its status is read and changed, so the answer always describes the
status the decision was made on (a submission that is `FAILED` is never answered 200).

## Changed endpoints

| Endpoint | Change | Source |
|---|---|---|
| `GET /api/v1/session` | `account` gains `role` (`USER` or `ADMIN`) | R3 |
| `POST /api/v1/session` (login) | Success body gains `role`. Failures unchanged: the same 401 `INVALID_CREDENTIALS` for every account | R3, FR-006 |
| `POST /api/v1/accounts` (registration) | Body gains `role`, always `USER` | R3, FR-001 |
| `GET /api/v1/account` | Body gains `role`; also allowed for `ADMIN` | R2, R3 |
| `PUT /api/v1/account/password` | Also allowed for `ADMIN`; audited for administrators | R14 |
| `PUT /api/v1/account/username`, `GET /api/v1/account/username-availability`, `POST /api/v1/account/deletion` | 403 `ACCESS_DENIED` for `ADMIN` | FR-007, FR-009 |
| All submission, recipe, bookmark and profile-owner endpoints | 403 `ACCESS_DENIED` for `ADMIN` | FR-007 |

`specs/002-accounts-auth/contracts/accounts-api.md` is updated to show `role` during implementation.

## Settings (FR-023)

| Setting | Default | Meaning |
|---|---|---|
| `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED` | `false` | Run the first-admin bootstrap at startup (ADR-0012) |
| `COOKNOTE_ADMIN_BOOTSTRAP_USERNAME` | empty | Username for the first administrator |
| `COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD` | empty | Password for the first administrator (secret; remove after the first run) |
| `COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE` | `30` | Administrator retries per administrator per minute; at least 1 |
| `COOKNOTE_E2E_ADMIN_USERNAME` / `COOKNOTE_E2E_ADMIN_PASSWORD` | empty | Playwright only: an existing administrator for journey §7.8 (secret) |

Bootstrap startup errors (startup stops; the message names the setting and the rule, never the
password): missing username or password while enabled; username format, length or reserved name;
username already taken; password too short, weak or equal to the username.
