# Events for the `tasks` function

The web adapter posts each event to `/internal/tasks`. That path exists only when
`COOKNOTE_TASKS_ENABLED=true`, which is set on `tasks` and never on `api`; there it answers 404. `tasks` has
no public address.

| Event | Sent by | Does |
|---|---|---|
| `{"task":"migrate"}` | Deploy workflow | Runs Flyway, only for this event; answers with the schema version |
| `{"task":"analyse"}` | `api`, asynchronously | Recovers expired leases, then claims and analyses waiting entries |
| `{"task":"daily"}` | EventBridge Scheduler, 21:00 UTC | See below |

The events carry no recipe text or personal data.

**Daily task**, each step running even if an earlier one failed:

1. recover expired analyses and, if any entry is waiting and an AI provider is set up, send one `analyse` event;
2. store a `pg_dump` in `backups/` and check that it isn't empty;
3. remove orphaned photos, expired sessions and old `throttle_event` rows;
4. read Neon's compute time and storage, and email the owner at 80% (once per threshold and month).

If any step failed, the task answers 500 at the end. After Lambda's repeats, the failure email goes out.
Repeating the task is safe.

**Answers**: 200 when done; 400 for an unknown task; 500 to ask Lambda to repeat.
