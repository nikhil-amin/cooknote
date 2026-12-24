# The slim move (chosen 2026-12-24)

The owner looked at [plan.md](plan.md) and [tasks.md](tasks.md) (86 tasks, 5 done) and chose a smaller
version of the same design, aimed at about $0 a month: "Slim version", then "If possible we can get rid of
nightly backup, main focus is to get the app running with near to 0$ cost as possible". Decision 0029 in
`docs/architecture.md` records it. Where this page and plan.md differ, this page holds.

## Kept from the plan

- Amplify Hosting for the screens, the backend as a container image on Lambda with the Lambda Web Adapter
  and the Java start-up cache, Neon's free plan, the same S3 bucket for photos (R1, R2, R3).
- The secret path and `CloudFront-Viewer-Address` for the visitor's address (R4): `EdgeRequestFilter`.
- The sign-in and admin-retry limits in the database (R7): migration V15, table `throttle_event`.
- No timers on Lambda (`cooknote.scheduling.enabled=false`).
- Copy the old data, then switch the address, then remove Lightsail (R11), as one sitting.

## Changed or left out

| Plan | Slim |
| --- | --- |
| Second `tasks` function for analyses, migrations and the daily task | One function. EventBridge Scheduler invokes it every night; the adapter posts that to `/internal/daily` under the secret path. Flyway runs when the function starts |
| Analyses started by an asynchronous invocation (0027, R5) | Not built. AI analysis stays off on Lambda, so entries wait, as they do today |
| Direct photo upload to S3 with a signed address (0028, R6) | Not built. The browser redraws a photo over 3 MB as a smaller JPEG, so the request fits Lambda's 6 MB |
| Nightly `pg_dump` to S3 (R8) | None, at the owner's request. Neon's free plan restores to any moment in the last 6 hours; the bucket keeps earlier photo copies for 30 days |
| Secrets in SSM (R9) | The function's own settings, set by `deploy/serverless.sh` from a private file |
| Version check before the alias moves (R10) | The workflow updates the function, uploads the screens, then checks the site; no automatic rollback, as today |
| Waking-up screen that repeats reads | A notice after 3 s ("CookNote is waking up…"); requests aren't repeated |
| Neon allowance email, SNS, AWS Budgets | None. Neon's dashboard shows the use |
| `setup.sh` rewrite, `import.sh`, `remove-lightsail.sh` | New `deploy/serverless.sh`; the copy and the removal are commands in `deploy/README.md` |

## Tests

Constitution principle III still holds: each change has tests, fewer than tasks.md listed.

- Backend: `EdgeRequestFilterTest`, `LambdaProfileIT` (secret path, visitor's address, no timers, the daily
  task), `LoginThrottleRulesIT` and `AdminRetryThrottleRulesIT` (the earlier unit tests, now against
  PostgreSQL, plus two app copies sharing a count), `FlywayMigrationIT` for V15.
- Frontend: `fitPhotoForUpload.test.ts`, `slowRequests.test.ts`, `WakingUpNotice.test.tsx`.
- Deployment: the `serverless.sh` part of `deploy/test/run-tests.sh`, and CI's `lambda-image` job, which
  builds the image and its start-up cache.
