# API changes

Everything not listed stays the same. Errors stay RFC 9457 problem details.

## New: `POST /api/v1/photo-uploads`

Signed in, with CSRF. Asks for a place to send one photo.

Request: `{ "contentType": "image/jpeg", "size": 3481200 }`

`201`: `{ "uploadId": "<uuid>", "url": "<address>", "method": "PUT", "headers": { "Content-Type": "image/jpeg" }, "expiresAt": "<time>" }`

| Refusal | Status |
|---|---|
| Size over 5 MB | 413, today's "photo too large" code |
| Type isn't JPEG, PNG or WebP | today's "photo type" code and status |
| Not signed in | 401 `NOT_AUTHENTICATED` |

In production `url` is the bucket. Locally it is `/api/v1/photo-uploads/{uploadId}`, which accepts the same
`PUT` and exists only with local photo storage.

## Changed: photos are named, not attached

Multipart bodies are replaced by JSON with an optional `photoUploadId`.

| Call | Body |
|---|---|
| `POST /api/v1/submissions` | `title`, `ingredients`, `method`, `photoUploadId?` |
| `PUT /api/v1/submissions/{id}` | today's fields plus `photoUploadId?`; not together with `removePhoto` |
| `PUT /api/v1/recipes/{id}/photo` | `photoUploadId` |

An unknown, expired or other person's upload is `400` with the new code `PHOTO_UPLOAD_NOT_FOUND`. The
content checks and their codes don't change. If anything is refused, nothing is stored.

The frontend and backend change together. A page left open across the deployment gets a clear error and
works after a reload.

## Waking up (frontend behaviour)

| Situation | Behaviour |
|---|---|
| A read takes over 3 s and the backend was quiet | Show "CookNote is waking up" |
| A read fails with 502, 503, 504 or no answer | Repeat for up to 60 s, then say "CookNote is unavailable right now. Please try again later." |
| The backend answers 503 `DATABASE_UNAVAILABLE` | Reads: repeat as for 502 to 504. Saves: say it wasn't saved, keep the text, don't repeat |
| A save, and the last answer was over 4 minutes ago | First call `GET /api/v1/status` until it answers 200, then send the save once |
| A save fails with no answer | Never repeated automatically. Say that it may not have been saved and keep the text |

The screen is announced to screen readers and respects reduced motion.
