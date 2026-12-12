# Contract: Public Profiles API

Two new endpoints under `/api/v1/public/profiles` (research R2).

- **Open to everyone.** `SecurityConfig` already permits `GET /api/v1/public/**` without a session
  (005 R5); no change. The caller is never looked at: everyone, including the profile's owner, gets
  the same answer (spec FR-013, FR-015). Other methods on these paths are refused as before.
- **Read-only.** No CSRF token is needed for `GET`.
- **Responses** have `Cache-Control: no-store` and use RFC 9457 problem details with a `code`
  (ADR-0014).
- `{username}` is matched case-insensitively. A value that breaks the username rule
  (`^[A-Za-z0-9_]{3,30}$`), an unknown username, a reserved name, a deleted account and a non-`USER`
  account are all answered with the same 404 (research R3, R4).

## `GET /api/v1/public/profiles/{username}` — profile summary

| Situation | Status | Body |
|---|---|---|
| Account found | 200 | Profile summary |
| Not found (any reason above) | 404 | `PROFILE_NOT_FOUND`, "This profile could not be found." |

```json
{ "username": "Asha_Cooks", "publishedRecipeCount": 2 }
```

`username` is as stored, whatever letter case the path used. These are the only two members.

## `GET /api/v1/public/profiles/{username}/recipes` — published recipes

Query parameters:

| Name | Required | Rule |
|---|---|---|
| `cursor` | no | `nextCursor` from the previous page; opaque |
| `size` | no | 1 to 50, default 20 |

| Situation | Status | Body |
|---|---|---|
| Account found | 200 | One page, newest published first; `nextCursor` is `null` on the last page |
| Not found (checked first, any reason above) | 404 | `PROFILE_NOT_FOUND` |
| Bad `cursor` or `size` | 400 | `VALIDATION_FAILED`, `errors` naming `cursor` and/or `size` |

```json
{
  "items": [
    {
      "id": "0b9e2c1e-…",
      "name": "Masala dosa",
      "classification": "VEG",
      "totalMinutes": 45,
      "creatorUsername": "Asha_Cooks"
    }
  ],
  "nextCursor": "MTc2NTQ…"
}
```

Items are the Explore card shape (`PublicRecipeSummary`, 005 contracts/public-recipes-api.md); only
public recipes of this user. The cursor format is shared with Explore and Saved (`KeysetCursor`).

## Error codes added by this feature

| Code | Status | Meaning |
|---|---|---|
| `PROFILE_NOT_FOUND` | 404 | No public profile at this address |

## Logging

No new log events. Profile reads are not logged by the application (spec FR-017).

## OpenAPI

Both operations appear under a new tag **"Profiles"** in `/v3/api-docs`, with summaries that say
no sign-in is needed.
