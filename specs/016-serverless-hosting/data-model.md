# Data model: Pay-per-use hosting

Existing tables don't change. The import copies them all, including `spring_session`.

## New table: `throttle_event` (migration V15)

One row per counted event. Replaces the counts held in memory.

| Column | Type | Notes |
|---|---|---|
| `id` | bigint, identity | Primary key |
| `kind` | varchar(30) | `LOGIN_USER_CLIENT`, `LOGIN_CLIENT` or `ADMIN_RETRY` |
| `key_hash` | bytea | SHA-256 of the key (username and address, address, or admin ID), so no address is stored as text |
| `occurred_at` | timestamptz | When it was counted |

All columns are `NOT NULL`.

Index: (`kind`, `key_hash`, `occurred_at`).

Rules:

- The limits and settings stay as today: 5 failures per username and address, 20 per address, within 15
  minutes, then a 15 minute block; 30 admin retries a minute.
- A key is blocked while its newest full set of failures ended less than the block duration ago.
- A successful sign-in deletes the rows of its username-and-address key.
- Counting and checking take a transaction-level advisory lock on the key, so simultaneous attempts can't
  slip past the limit.
- The daily task deletes rows older than one day.

## Submission states

Unchanged: `PENDING_ANALYSIS` → `PROCESSING` → `SAVED` or `FAILED`. Only what starts the claim differs.

| Event | Local | Production |
|---|---|---|
| Entry queued | Poller, every second | Asynchronous `analyse` task after commit |
| Lease expired | Recovery, every 30 s | A repeat of the task, or the daily task |
| No AI provider set up | Waits | Waits; the first daily task after one is set up starts it |

## Bucket folders

| Folder | Contents | Kept |
|---|---|---|
| `photos/` | Converted photos, as today | Until deleted, then 30 days hidden |
| `uploads/{ownerId}/{uploadId}` | Originals waiting to be converted, never served | Deleted after use, 1 day at most |
| `backups/` | Daily dumps and the final Lightsail dump | 30 days |

## Import record

A text file written by the import to `backups/` and to the owner's screen: start and end time, and for each
table the row count and checksum on both sides, and how many photo files were expected and found. It holds no names, recipe text or secrets.
