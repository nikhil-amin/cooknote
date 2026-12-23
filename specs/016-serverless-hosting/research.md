# Research: Pay-per-use hosting

"Proven" means confirmed by official documentation or by reading this repository. "To prove" means it
needs a test in real AWS, which only the owner runs.

## R1. Screens on Amplify, API on Lambda, one address (proved)

- **Decision**: Amplify Hosting serves the React build and rewrites `/api/<*>` (status 200) to the `api`
  function's URL. GitHub Actions uploads the built files; Amplify isn't connected to the repository. The
  target holds a secret path part (R4).
- **Rationale**: the owner chose Amplify. One address keeps the `SameSite=Strict` session cookie and CSRF
  working. Uploading from CI keeps one place that builds and tests.
- **Proved in AWS on 2026-12-23**, through the real rewrite:
  - GET, POST, PUT and DELETE arrive as sent, and so do `X-XSRF-TOKEN` and both cookies;
  - both `Set-Cookie` headers come back, and the session cookie keeps `Secure`, `HttpOnly` and `SameSite=Strict`;
  - a 1 MB JSON body and a 2 MB image arrive whole;
  - 403, 404 and 503 keep their status and body, and answers aren't cached;
  - `Host` is the function's own, so Lambda accepts it. The site's address is in `X-Forwarded-Host`;
  - an answer that takes 45 s still arrives. The reported 30 s cut-off didn't happen. The limit wasn't
    found: 45 s was the longest tried.
- **Not needed**: an API Gateway HTTP API in between, or CloudFront with S3 instead of Amplify.

## R2. Running Spring Boot on Lambda (proved)

- **Decision**: a container image based on today's Dockerfile, with the AWS Lambda Web Adapter and a
  **Java start-up cache** (Java 25's AOT cache), at 2 GB memory. Start **without** SnapStart.
- **Rationale**: the adapter turns Lambda events into ordinary HTTP requests, so controllers, filters and
  tests stay as they are. Non-HTTP events are posted to a chosen path, which the `tasks` function uses.
  The Ubuntu base keeps the WebP library working. The cache is part of Java, needs no code change and no
  AWS service.
- **Proved in AWS on 2026-12-23**: the first answer from the database, through Amplify, after 15 idle
  minutes (target: under 20 s). One measurement each:

  | Image | First answer | Spring Boot start | Later answers |
  |---|---|---|---|
  | Without the cache | 23.2 s | 20.8 s | about 0.3 s |
  | With the cache | **10.5 s** | 8.1 s | about 0.3 s |

- **The first start of a newly uploaded image is much slower**: a 504 after 55 s and then an answer after
  40 s in one run, 48 s in the other. A release must wait for this before visitors get the new version (R10).
- **How the cache is made**: the finished image is started once against a real, migrated PostgreSQL, asked
  for one page and stopped; Java then writes the file (167 MB), which is added to a clean image. The proof
  also showed what it needs:
  - ordinary jar files, not Spring Boot's unpacked layers with its launcher;
  - the same Java, jar files and garbage collector (`-XX:+UseSerialGC`) in both runs;
  - a file everybody can read, because Lambda runs the image as a user of its own;
  - never saving the container that made it as an image, because its settings hold the database password.
- **If it is ever too slow**: more memory first, then SnapStart. AWS supports SnapStart for container images
  in Sydney and for Java 25, but custom base images need hooks, and database connections must be closed
  before the snapshot.
- **Rejected**: a GraalVM native image (large change), rewriting controllers as Lambda handlers, and
  `-XX:TieredStopAtLevel=1` (faster start, slower running app).

## R3. Neon

- **Decision**: the owner's project in `aws-ap-southeast-2`, PostgreSQL 18, the direct (not pooled)
  address, TLS required. At most 3 connections per function copy, none kept idle, 15 s connection timeout.
- **Checked on 2026-12-23**: PostgreSQL 18; Sydney; 1 GB limit; size 0.25 to 2 CU; 6 hours of history.
- **Free hours**: 100 compute-hours at 0.25 CU is about 400 hours awake a month. At 2 CU it is only 50, so
  the owner lowers the maximum to 0.5 CU. The daily task uses about 1 compute-hour a month.
- **Proved on 2026-12-23**: all 14 current migrations work, including the `pg_trgm` extension.
- **To check when the new site is set up**: V15 and `SKIP LOCKED`.
- **Rejected**: see the spec's clarifications (Aurora, Supabase, Aiven, MongoDB Atlas).

## R4. The visitor's address (changed by the proof)

- **What the proof showed on 2026-12-23**:
  - Amplify passes on a made-up `X-Forwarded-For` unchanged, so that header can't be trusted at all;
  - Amplify connects from ordinary AWS addresses in Sydney (EC2 ranges), not from CloudFront's, so the
    connecting address doesn't show that a request came through Amplify;
  - Amplify sends the visitor's real address and port in `CloudFront-Viewer-Address`, and replaces a made-up one;
  - a secret path part in the rewrite's target reaches the function, and isn't in the answer.
- **Decision**: the rewrite's target is `<function URL>/<secret>/api/<*>`. In the `lambda` profile a filter
  on `api` refuses every web request without the secret (403), takes the secret off the path, and uses the address in
  `CloudFront-Viewer-Address` without its port. `X-Forwarded-For` is never used.
- **Rationale**: the function URL is public, so a header can only be trusted when the request is known to
  come through Amplify (FR-004). Refusing direct calls also stops bots from using that address.
- **The secret**: random, made by `setup.sh`, kept in SSM and in the Amplify rewrite. It must not appear in
  logs, answers, redirects or command lines. `amplify:GetApp` and `amplify:ListApps` return the rewrite, so
  helpers don't get them.
- **Not proved**: the filter in the real backend. The proof used a small test function.
- **Replaces**: trusting CloudFront's published address ranges, bundled at build time.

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
  version, checks it directly (with the secret path of R4), then moves the `live` alias, and last uploads the
  screens to Amplify. The check repeats for up to 3 minutes, because a new image's first start is slow (R2).
- **Building the image**: `deploy/build-image.sh` builds `backend/`, makes the start-up cache against a
  temporary PostgreSQL 18 container and adds it (R2). Local runs use the plain image, without the cache.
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
