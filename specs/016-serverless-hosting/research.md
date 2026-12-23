# Research: Pay-per-use hosting

"Proven" means confirmed by official documentation or by reading this repository. "To prove" means it
needs a test in real AWS, which only the owner runs.

## R1. Screens on Amplify, API on Lambda, one address (to prove)

- **Decision**: Amplify Hosting serves the React build and rewrites `/api/<*>` (status 200) to the `api`
  function's URL. GitHub Actions uploads the built files; Amplify isn't connected to the repository.
- **Rationale**: the owner chose Amplify. One address keeps the `SameSite=Strict` session cookie and CSRF
  working. Uploading from CI keeps one place that builds and tests.
- **Unknown**: reports conflict. Some projects use this exact rewrite; another says Amplify passes on the
  visitor's `Host`, which a function URL rejects. Cookies, request bodies and the time limit aren't
  documented. The proof must show: GET, POST, PUT and DELETE work; `Set-Cookie` and `Cookie` survive;
  custom headers such as `X-XSRF-TOKEN` survive; a 1 MB JSON body and a 2 MB image response survive; the
  real time limit; and which address entries arrive in `X-Forwarded-For`.
- **Alternatives, if it fails** (the owner chooses):
  - an API Gateway HTTP API with its own address between Amplify and Lambda, if only `Host` is the problem;
  - CloudFront with S3 instead of Amplify, serving both the screens and `/api`.

## R2. Running Spring Boot on Lambda (partly to prove)

- **Decision**: a container image based on today's Dockerfile, with the AWS Lambda Web Adapter added, at
  2 GB memory. Start **without** SnapStart.
- **Rationale**: the adapter turns Lambda events into ordinary HTTP requests, so controllers, filters and
  tests stay as they are. Non-HTTP events are posted to a chosen path, which the `tasks` function uses.
  The Ubuntu base keeps the WebP library working.
- **To prove**: the time from idle to a first answer from the database. The target is under 20 s, inside
  the reported 30 s limit. If it is slower, SnapStart is next: AWS now supports it for container images in
  Sydney and for Java 25, but custom base images need hooks, and database connections must be closed
  before the snapshot.
- **Rejected**: a GraalVM native image (large change), rewriting controllers as Lambda handlers.

## R3. Neon

- **Decision**: the owner's project in `aws-ap-southeast-2`, PostgreSQL 18, the direct (not pooled)
  address, TLS required. At most 3 connections per function copy, none kept idle, 15 s connection timeout.
- **Checked on 2026-12-23**: PostgreSQL 18; Sydney; 1 GB limit; size 0.25 to 2 CU; 6 hours of history.
- **Free hours**: 100 compute-hours at 0.25 CU is about 400 hours awake a month. At 2 CU it is only 50, so
  the owner lowers the maximum to 0.5 CU. The daily task uses about 1 compute-hour a month.
- **To check when the new site is set up**: `pg_trgm`, all 14 migrations, and `SKIP LOCKED`.
- **Rejected**: see the spec's clarifications (Aurora, Supabase, Aiven, MongoDB Atlas).

## R4. The visitor's address

- **Decision**: a small filter works out the address. The function URL reports who connected. If that is
  CloudFront (which Amplify uses), take the address that CloudFront itself added to `X-Forwarded-For`,
  counting from the right. Otherwise use the connecting address. Text a visitor puts in the header is
  never used. CloudFront's published ranges are bundled at build time.
- **Rationale**: the function URL is public, so the header alone can't be trusted (FR-004). Tomcat's
  current rule trusts only private addresses, which don't occur here.
- **Depends on** the header entries seen in R1.

## R5. Starting analyses without a poller

- **Decision**: after a commit that queues an analysis (new entry, edit of a failed entry, owner retry,
  admin retry), the app publishes `AnalysisQueued`. Locally the existing poller stays. In production a
  dispatcher asynchronously invokes `tasks`, which recovers expired leases, claims with the existing
  `SKIP LOCKED` query and runs the existing worker.
- **Recovery**: Lambda repeats a failed asynchronous run up to twice. A repeat that finds the lease still
  running fails on purpose so the later repeat picks it up. The daily task catches anything left.
- **Lost start**: if the invocation call itself fails after the SDK's repeats, the owner's status check
  starts it again once the entry has waited over 60 s.
- **Time limits**: `tasks` gets 5 minutes. The 30 s analysis time-out and 2 minute lease stay.
- **Rejected**: SQS (another service, against ADR-0007), a frequent schedule (keeps Neon awake).

## R6. Photo upload

- **Decision**: the browser asks for an upload ticket, sends the file straight to `uploads/{owner}/{id}` in
  the private bucket, then sends the ticket's ID with the recipe. The backend reads the file and runs the
  existing checks and WebP conversion.
- **Safety**: the signed address lasts 5 minutes and fixes the key, type and exact size (at most 5 MB).
  The owner's ID is part of the key, so nobody can use another person's upload. Uploads are never served.
  A bucket rule deletes them after 1 day.
- **Local**: the same contract, with an address on the backend itself, so no cloud is needed.
- **Also needed**: a bucket CORS rule for the site's address and the bucket in the page's `connect-src`.
- **Size check**: photos served back are at most 1600 px WebP; the plan caps them at 4 MB for Lambda.

## R7. Limits held in memory

- **Finding**: `LoginThrottle` and `AdminRetryThrottle` keep counts in memory. On Lambda these reset and
  each copy counts alone, which would weaken sign-in protection.
- **Decision**: a small `throttle_event` table, with keys stored as hashes ([data-model.md](data-model.md)).

## R8. Backups and the owner's emails

- **Decision**: the daily task runs `pg_dump` (version 18, in the image) and stores the dump under
  `backups/` in the bucket, kept 30 days as today. A failed daily task and an allowance over 80% email the
  owner through one SNS topic. AWS Budgets emails at the owner's monthly level.
- **Rationale**: decision 0022 dropped scheduled monitoring, so there is no hourly check. An email about a
  failed backup needs no polling. `status.sh` shows the newest backup's age.
- **Rejected**: GitHub's scheduled workflows (they stop in quiet public repositories, and the database
  password would have to be stored in GitHub); Neon's 6 hour history alone (too short).

## R9. Secrets and permissions

- **Decision**: the database address and password, the AI key and the Neon key are encrypted SSM
  parameters read at start-up. The functions use a role, so the app's long-lived AWS keys are deleted.
  GitHub signs in to AWS with short-lived tokens (OIDC).
- **Rationale**: helpers may look at a function's settings, so secrets can't be kept there (FR-021).

## R10. Migrations and deployment

- **Decision**: CI pushes the image to ECR, updates `tasks` and invokes `migrate`, publishes a new `api`
  version, checks it directly, then moves the `live` alias, and last uploads the screens to Amplify.
- **Rationale**: `api` starts faster without Flyway, and a broken version never becomes live.

## R11. Importing the old data (method to be agreed once the new site is live)

- **Decided**: the new site goes live first with an empty database. The import comes afterwards, and the
  Lightsail server stays until it has matched.
- **Recommended**: dump the database on the old server, keep a copy in the bucket, empty Neon, restore,
  compare each table's row count and a checksum of its contents, then run the newer migrations. Photos stay
  where they are, because both sites use the same bucket, but the import checks that every photo's files exist.
- **Safety**: the new site is paused during the import, and Neon is dumped first so that a mismatch can be undone
  ([contracts/scripts.md](contracts/scripts.md)).
- **Rationale**: the server already has Docker and is in the same Region, so no data passes through the
  owner's computer. Counts alone wouldn't show changed contents (SC-003). Replacing everything is simpler
  and safer than merging, and there are no users whose new data could be lost.
- **Consequence**: anything added on the new site before the import is replaced. The administrator comes
  back with the old data, so the setup doesn't create one.

## R12. Expected monthly cost

Estimates, to be compared with the real bill after a week.

| Part | Estimate |
|---|---|
| Lambda, EventBridge Scheduler, SNS, SSM, AWS Budgets | $0, within the always-free allowances |
| Amplify Hosting | under $1 |
| S3 and ECR (image storage) | under $0.50 |
| Neon free plan | $0 |
| **Total** | **about $1 or less**, against the $6 target |

## Sources

- [Lambda Web Adapter](https://github.com/aws/aws-lambda-web-adapter)
- [SnapStart](https://docs.aws.amazon.com/lambda/latest/dg/snapstart.html) and
  [SnapStart for container images](https://aws.amazon.com/about-aws/whats-new/2026/07/aws-lambda-snapstart-container/)
- [Asynchronous invocation settings](https://docs.aws.amazon.com/lambda/latest/dg/invocation-async-configuring.html)
- [Amplify rewrite examples](https://docs.aws.amazon.com/amplify/latest/userguide/redirect-rewrite-examples.html),
  [report that it works](https://github.com/divyanshdargan03/tallyfold),
  [report of the Host problem](https://github.com/appukajuwala-hue/appu_kaju/pull/3),
  [30 s cut-off report](https://github.com/aws-amplify/amplify-hosting/issues/1711)
- [Neon pricing](https://neon.com/pricing) and
  [spending notifications](https://neon.com/docs/introduction/spending-notifications)
