# Implementation Plan: Pay-per-use hosting for CookNote

**Branch**: `016-serverless-hosting` | **Date**: 2026-12-23 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/016-serverless-hosting/spec.md`

> **2026-12-24:** the owner chose a slimmer version of this plan. [slim.md](slim.md) says what was built and what was left out, and holds where the two differ.

## Summary

Replace the always-on Lightsail server with parts that cost almost nothing when idle: the React build on
AWS Amplify Hosting, the Spring Boot backend as a container image on AWS Lambda, and PostgreSQL 18 on
Neon (Sydney, free plan). Photos stay in the existing private S3 bucket. Everything that runs on a timer
inside the backend today becomes either work started by a request or one daily task, photos are uploaded
straight to the bucket, and the sign-in limits move from memory into the database. There are no users at
the moment, so everything changes over at once. The old data is imported once the new site is live, and
Lightsail is removed after that.

Two things decided the design, so they were proved in AWS **first**, on 2026-12-23: the Amplify `/api`
rewrite in front of Lambda, and the backend's start-up time ([research.md](research.md), R1 and R2). Both
passed, after adding a Java start-up cache and changing how the visitor's address is found (R4).

## Technical Context

**Language/Version**: Java 25, TypeScript on Node 26, Bash for `deploy/`

**Primary Dependencies**: Spring Boot 4.2.0, React, Vite. New: AWS Lambda Web Adapter (in the image) and
the AWS SDK modules `lambda`, `ssm` and `sns`

**Storage**: PostgreSQL 18 on Neon in production, Docker locally; S3 for photos, uploads and backups

**Testing**: JUnit 5, Testcontainers, S3Mock, Vitest, Playwright, `deploy/test/run-tests.sh`

**Target Platform**: AWS Lambda (x86_64 container image) and Amplify Hosting in `ap-southeast-2`; Neon
in `aws-ap-southeast-2`

**Project Type**: Web application (`frontend/`, `backend/`) with owner-run deployment scripts (`deploy/`)

**Performance Goals**: first page usable within 45 s after a quiet spell; within 2 s for 95% of visits when awake; an
analysis starts within 60 s

**Constraints**: Lambda request and response bodies up to 6 MB; answers through Amplify
proved up to 45 s; Neon free plan: 100 compute-hours a month, 1 GB, sleeps after 5 idle minutes

**Scale/Scope**: about 50 visits and 20 analysed recipes a day

## Constitution Check

*GATE: checked before Phase 0 and again after Phase 1.*

| Principle | Result |
|---|---|
| I. Stack and monorepo | Pass. Same React and Java modules, no new Maven module. |
| II. Simplicity and scope | Pass with the additions justified in Complexity Tracking. |
| III. Tests | Pass. Every change has unit, Testcontainers, component, end-to-end or script tests. |
| IV. Security and privacy | Pass. Sessions, cookies and CSRF unchanged. Uploads stay private and are checked by content. Secrets are kept in SSM, outside the helpers' reach. |
| V. AI processing | Pass with 0027. The submission row stays the job, with the same states, lease and recovery. Lambda's own asynchronous invocation starts the work, which ADR-0007 ("in-process poller, no message broker") doesn't describe. |
| VI. Data integrity | Pass. One new migration (V15). Nothing applied is edited. |
| VII. Local-first | Pass with the 3.2.0 amendment. Local running and testing stay cloud-free. |
| VIII. Decisions | Pass. The decisions below are accepted. |

**Gate result**: passed. The owner accepted all of these on 2026-12-23, and they are recorded in
`docs/architecture.md`, the constitution (3.2.0, with the wording clarified in 3.2.1) and `docs/product.md`.

| Change | What it says |
|---|---|
| 0026 (new, replaces 0020) | Amplify Hosting for the screens, Lambda for the backend, Neon for the database, all in Sydney |
| 0027 (new, amends 0007) | The submission row is still the job. Locally a poller picks it up; in production an asynchronous Lambda invocation does. No separate queue service |
| 0028 (new, amends 0021) | The browser uploads a photo straight to a private `uploads/` folder with a short-lived signed address. Viewing photos still goes only through the app |
| 0022 (amended) | GitHub Actions deploys to Lambda and Amplify with short-lived AWS sign-in instead of SSH. Still no scheduled monitoring |
| Constitution VII, 3.1.0 to 3.2.0 | Hosting is limited to accepted decisions 0021, 0022 and 0026 to 0028 |
| Product rule 9 | Neon becomes an allowed outside service (already approved on 2026-12-23) |

## Design

```text
Browser ──▶ Amplify Hosting (React build, HTTPS, security headers)
   │             └── /api/* rewrite with a secret path ──▶ Lambda "api" (function URL, alias "live") ──▶ Neon
   │                                        ├── starts asynchronously ──▶ Lambda "tasks" ──▶ AI provider, Neon
   │                                        └── reads and writes ──▶ S3 photos/
   └── PUT photo with a signed address ──▶ S3 uploads/ (deleted after 1 day)

EventBridge Scheduler ── once a day ──▶ Lambda "tasks": recovery, clean-up, backup, allowance check
```

- **One image, two functions.** `api` answers web requests. `tasks` has no public address and runs
  migrations, analyses and the daily task ([contracts/tasks.md](contracts/tasks.md)).
- **No timers in production.** The poller, recovery, photo sweep and Spring Session's own clean-up (every
  minute by default) are all switched off there. Local runs keep them.
- **Waking up.** The frontend shows the waking-up screen after 3 s and repeats only reads. Before a save
  that follows a quiet spell, it first checks that the backend is awake, so the save is sent once.
- **Address of the visitor.** Amplify forwards to a secret path, so the backend can refuse direct calls and
  trust the address that Amplify adds. A visitor can't fake it (R4).
- **Starting up.** The production image holds a Java start-up cache, made when the image is built (R2).
- **Deploying.** The new version is checked before the `live` alias moves to it. If the check fails, the
  old version was never replaced and the run is marked failed.

## Project Structure

### Documentation (this feature)

```text
specs/016-serverless-hosting/
├── spec.md, plan.md, research.md, data-model.md, quickstart.md
├── contracts/api.md        # changed and new API calls
├── contracts/tasks.md      # events the tasks function accepts
├── contracts/scripts.md    # owner-run commands and GitHub settings
└── tasks.md                # made later by /speckit-tasks
```

### Source Code (repository root)

```text
backend/
├── Dockerfile                              # adds the web adapter and pg_dump 18
└── src/main/
    ├── java/com/nikhilamin/cooknote/
    │   ├── account/                        # LoginThrottle backed by the database
    │   ├── admin/                          # AdminRetryThrottle backed by the database
    │   ├── photo/                          # upload tickets, reading and clearing uploads/
    │   ├── submission/                     # AnalysisQueued event, dispatcher (local or Lambda)
    │   ├── system/                         # tasks endpoint, daily task, backup, allowance check
    │   └── shared/                         # client address, throttle store, SSM settings, scheduling switch
    └── resources/db/migration/V15__throttle_event.sql
frontend/
├── customHttp.yml                          # Amplify security and cache headers
└── src/{api,components,features}/          # waking up, direct photo upload
deploy/
├── setup.sh, build-image.sh, release.sh, status.sh, access.sh, teardown.sh, lib.sh
├── import.sh, remove-lightsail.sh          # used once, then deleted
├── aws/                                    # role and people policies, bucket rules
└── test/                                   # pretend aws, ssh, gh, neon, cloudflare
.github/workflows/deploy.yml
docs/, README.md, CLAUDE.md, .env.example
```

**Structure Decision**: the existing monorepo layout. The Lightsail-only files (`deploy/server.sh`,
`deploy/server/`) are deleted only after the import is confirmed (FR-024).

## Order of work

1. **Proof (gate).** Passed on 2026-12-23 ([research.md](research.md), R1, R2 and R4).
2. **Decisions.** Done on 2026-12-23.
3. **Build everything**: the backend and frontend changes, Lambda packaging, tasks, scripts and the deploy
   workflow, tested against pretend programs. Nothing new is released to Lightsail.
4. **Switch at once.** The owner merges, sets up AWS and Neon, tests on the Amplify address, stops the old
   app and points the site's address at the new one. The old server and its database stay.
5. **Import the old data.** The method is agreed at that point; [research.md](research.md) R11 has the
   recommended one.
6. **Remove Lightsail** completely, then its scripts and docs.

## Risks

| Risk | What we do |
|---|---|
| A new image starts slowly the first time (40 to 55 s) | The release waits for the new version before visitors get it |
| The secret path leaks, so someone can call the backend directly with a made-up address | It is kept out of logs, answers and helpers' reach, and can be replaced by changing SSM and the rewrite |
| Java can't use the start-up cache after an update, and quietly starts without it | The site still works, in about 23 s. Java logs a warning, and the cache is made anew for every image |
| Neon's free hours run out and the site stops until next month | One daily wake-up only, no timers, a low maximum size, and an email at 80% |
| Bots calling `/api` keep the database awake | Public pages don't call the API without JavaScript; the allowance email shows it early |
| A new version's migration has run but its check fails, so old code meets the new schema | The same risk exists today. Reviews watch for renames and removals |
| The clean-up on the new site removes live photos, because its database doesn't know them yet | The photo sweep stays off until the import has matched |
| The old server's hourly sweep removes photos added on the new site | The old app is stopped at the switch |
| New AWS accounts can have a low limit on simultaneous Lambda runs | `setup.sh` reads the limit and tells the owner if it needs raising |

## Complexity Tracking

| Addition | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| Second Lambda function | Analyses and backups outlive a web request | Lambda pauses a function after it answers, so background work in `api` would freeze |
| Asynchronous invocation to start analyses | Work must start without a poller (FR-006, FR-008) | A poller keeps Neon awake and uses up its free hours; SQS adds a service for the same result |
| Direct upload to S3 | A 5 MB photo doesn't fit in a Lambda request once encoded | Lowering the limit changes the product; shrinking in the browser weakens the content check |
| Lambda Web Adapter | Runs the existing web app and its filters unchanged | Rewriting controllers as handlers, or a Java wrapper unproven with Spring Boot 4 |
| `throttle_event` table | Limits held in memory reset and aren't shared on Lambda | Redis or DynamoDB would add a service |
| SDK modules `lambda`, `ssm`, `sns` | Start tasks, read secrets, send the owner's emails | Secrets in function settings would be readable by helpers |
| Project-scoped Neon API key | The free plan has no documented allowance email (FR-025) | Estimating hours from Lambda runs is inaccurate |
