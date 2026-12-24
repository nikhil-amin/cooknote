# Tasks: Pay-per-use hosting for CookNote

**Input**: Design documents from `/specs/016-serverless-hosting/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

> **2026-12-24:** superseded by the slim move in [slim.md](slim.md); the open tasks below were not done as written.

**Tests**: Required (constitution, principle III). Write each story's tests before or alongside the code
and see them fail without it.

**Organization**: Tasks are grouped by user story. The proof in AWS comes first and going live last.

**Approach**: one switch. There are no users now, so nothing new is released to Lightsail. The new site goes
live first, the old data is imported afterwards, and then Lightsail is removed.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an unfinished task)
- **[Story]**: The user story the task belongs to (US1 to US5)
- **OWNER**: Only the owner does this. Assistants stop and wait. Everything else runs without any cloud.

## Path Conventions

- `B/` is `backend/src/main/java/com/nikhilamin/cooknote/`
- `T/` is `backend/src/test/java/com/nikhilamin/cooknote/`
- `R/` is `backend/src/main/resources/`
- Other paths start at the repository root.

---

## Phase 1: Setup and proof (gate)

**Purpose**: Answer R1 and R2 of research.md before anything is built on them.

- [X] T001 Add the AWS Lambda Web Adapter (pinned version) to the run stage of `backend/Dockerfile`. Outside Lambda it must do nothing: `docker compose up --build` still works
- [X] T002 Create the throwaway proof in `deploy/proof/`: `proof.sh` (with `--dry-run`, a question before creating anything, and `--delete`) and `echo/index.mjs`. The echo function returns the method, headers and body size it received, sets a cookie and can return a 2 MB image or wait a given number of seconds. The script makes one function from the echo code, one from the backend image at 2 GB, and an Amplify app with the `/api/<*>` rewrite. It then prints a result for every unknown in research.md R1 and the idle-to-first-answer time of R2. The backend uses a separate, throwaway Neon database whose address is typed in without being shown. The script migrates that database once, then measures with the planned settings, passed as environment variables: Flyway off and a 15 s connection timeout instead of today's 2 s
- [X] T003 Test `deploy/proof/proof.sh` in `deploy/test/run-tests.sh`, extending `deploy/test/fake-aws`: a dry run changes nothing, `--delete` removes everything it made, and no secret is printed or put in a command line
- [X] T004 **OWNER** Run the proof as in quickstart.md section 1, including after 15 idle minutes, then run `deploy/proof/proof.sh --delete`
- [X] T005 Record the results in `specs/016-serverless-hosting/research.md` (R1, R2 and the `X-Forwarded-For` entries for R4). Also record that all 14 current migrations and `pg_trgm` work on Neon (R3). Then delete `deploy/proof/` and its tests

**Checkpoint (gate)**: If the rewrite fails or the first answer takes 20 s or more, STOP. The owner chooses
between the alternatives in R1 and R2, and the plan and these tasks are updated first.

**Result (2026-12-23)**: passed, with two changes: a Java start-up cache (10.5 s instead of 23.2 s) and a secret
path with `CloudFront-Viewer-Address` for the visitor's address. See research.md R2 and R4.

---

## Phase 2: Foundational (blocking prerequisites)

**Purpose**: The switch between "local" and "Lambda" behaviour that the stories share.

- [ ] T006 Add the AWS SDK modules `lambda`, `ssm` and `sns` to `backend/pom.xml`, with the same exclusions as `s3` (only `url-connection-client` is used)
- [ ] T007 Add `R/application-lambda.yaml`, a `lambda` profile holding the fixed production settings: S3 photo storage; at most 3 connections, none kept idle, 15 s connection timeout; Flyway off by default; Swagger UI and `/v3/api-docs` off (the function URL is public, so nginx no longer hides them). Timers are switched off by T008
- [ ] T008 Make scheduling a setting in `B/shared/config/SchedulingConfig.java`: `cooknote.scheduling.enabled`, true by default and false in `R/application-lambda.yaml`. The `analysisExecutor` bean stays in both cases
- [ ] T009 [P] Test in `T/shared/config/LambdaProfileIT.java` that with the `lambda` profile no scheduled task is registered, the API docs answer 404 and the pool settings apply, and that the default profile still schedules the poller, recovery and photo sweep

**Checkpoint**: The app runs locally exactly as before, and `.\mvnw verify` passes.

---

## Phase 3: User Story 1 - Cooks keep using CookNote exactly as before (Priority: P1) 🎯 MVP

**Goal**: Every feature and protection works without in-memory counters, multipart uploads or a poller.

**Independent Test**: Run the end-to-end suite locally (add a recipe with a 5 MB photo, analysis, privacy,
sign-in limits), plus the integration tests for two app copies sharing the sign-in limit and for an
interrupted analysis.

### Tests for User Story 1

- [ ] T010 [P] [US1] Move `T/account/LoginThrottleTest.java` to a database-backed `T/account/LoginThrottleIT.java` (keeping its present cases): today's limits and block times, a success clearing only its own key, a wrong password still counted after its error answer, an attempt blocked by the limit not counted, two `LoginThrottle` instances sharing one limit, and simultaneous attempts not slipping past it
- [ ] T011 [P] [US1] Do the same for admin retries in `T/admin/AdminRetryThrottleIT.java`, replacing `T/admin/AdminRetryThrottleTest.java`
- [ ] T012 [P] [US1] Write `T/shared/web/ClientAddressFilterTest.java`: a request with the secret path, one without it and one with a wrong one (both 403), a made-up `X-Forwarded-For` (ignored), IPv4 and IPv6 with a port, a missing or malformed `CloudFront-Viewer-Address`, and the secret absent from answers, redirects, cookie paths and logs. Add a case to `T/account/ForwardedClientAddressIT.java` showing that only the visitor's own address is held back
- [ ] T013 [P] [US1] Write `T/photo/PhotoUploadApiIT.java` for contracts/api.md: ticket answers and refusals, the local `PUT` (over 5 MB, wrong type, another user's ticket, expired ticket), CSRF and sign-in
- [ ] T014 [P] [US1] Write `T/photo/S3PhotoUploadIT.java` with S3Mock: the signed address fixes key, type and exact size and lasts 5 minutes; reading and deleting an upload; a missing upload; and `uploads/` never being served or swept as a photo
- [ ] T015 [P] [US1] Change the multipart tests to `photoUploadId`: `PhotoTestSupport`, `PhotoAccessIT`, `RecipePhotoApiIT` and `SubmissionPhotoIT` in `T/photo/`; `SensitiveLoggingIT`, `ApiDocsIT` and `ApiErrorsTest` in `T/shared/`; `DailyLimitIT`, `EditClaimRaceIT`, `LiveAnalysisFlowIT`, `NotConfiguredIT` and `SubmissionEditIT` in `T/submission/`. Cover `PHOTO_UPLOAD_NOT_FOUND` for unknown, expired and other people's uploads, and that a refusal stores nothing
- [ ] T016 [P] [US1] Write `T/submission/AnalysisDispatchIT.java`: `AnalysisQueued` is sent after commit for a new entry, an edit of a failed entry, an owner retry and an admin retry; never after a rollback; and a failed dispatch neither fails the request nor loses the entry
- [ ] T017 [P] [US1] Write `T/system/TasksEndpointIT.java` for contracts/tasks.md: 404 when tasks are off, 400 for an unknown task, `analyse` recovering then claiming, 500 while another run's lease is active, and two simultaneous `analyse` events saving one result

### Implementation for User Story 1: limits and visitor address

- [ ] T018 [US1] Create `R/db/migration/V15__throttle_event.sql` with the table and index defined in data-model.md. Constraints come from data-model.md `throttle_event.id`, `throttle_event.kind`, `throttle_event.key_hash` and `throttle_event.occurred_at`. Update `T/shared/config/FlywayMigrationIT.java`
- [ ] T019 [US1] Create `B/shared/throttle/ThrottleEventRepository.java`: count, insert, delete by key and delete older than a time, plus the transaction-level advisory lock. It writes data-model.md `throttle_event.kind`, `throttle_event.key_hash` and `throttle_event.occurred_at`; no address or username is stored or logged as text
- [ ] T020 [US1] Rewrite `B/account/LoginThrottle.java` on T019, following the rules in data-model.md. Failures are committed in their own transaction, so the refusal that follows can't undo them
- [ ] T021 [US1] Rewrite `B/admin/AdminRetryThrottle.java` on T019 with its own transaction, so a retry that is later refused or rolled back still counts, but one blocked by this limit doesn't
- [ ] T022 [US1] Create `B/shared/web/ClientAddressFilter.java`, on only in the `lambda` profile and before Spring Security. It follows research.md R4: refuse a web request without the secret path part (compared in constant time), take the secret off the path, and use the address in `CloudFront-Viewer-Address`. It never reads `X-Forwarded-For`. It doesn't apply to the events of `tasks` or to the adapter's own readiness check, and start-up fails when `api` has no secret. It also marks the request as HTTPS so the CSRF cookie stays Secure
- [ ] T023 [US1] Add the setting `cooknote.edge-secret` (`COOKNOTE_EDGE_SECRET`) for T022, read by the `lambda` profile only and never logged. In production its value comes from SSM (T063). Local runs and tests of the default profile need no secret
- [ ] T024 [US1] Update the comments on client addresses in `B/account/SessionController.java` and `R/application.yaml` to describe both the local and the Lambda case

### Implementation for User Story 1: photo uploads

- [ ] T025 [US1] Create `B/photo/PhotoUploads.java` (issue a ticket, read an owner's upload, delete it) with `LocalPhotoUploads.java` (a separate folder, cleared of files older than a day by the sweep) and `S3PhotoUploads.java` (keys `uploads/{ownerId}/{uploadId}`; a signed `PUT` without extra checksum headers a browser can't send) in `B/photo/`
- [ ] T026 [US1] Create `B/photo/PhotoUploadController.java` with DTOs in `B/photo/dto/` for `POST /api/v1/photo-uploads`, plus the `PUT /api/v1/photo-uploads/{uploadId}` that exists only with local storage and enforces the size while reading. Add `PHOTO_UPLOAD_NOT_FOUND` to `B/photo/PhotoErrors.java`
- [ ] T027 [US1] Change `B/photo/PhotoService.java` to process an upload's bytes instead of a `MultipartFile`, with the same content checks, and to delete the upload after the change commits
- [ ] T028 [US1] Limit both stored versions to 4 MB in `B/photo/PhotoProcessor.java` by lowering the quality only when needed (Lambda's answer limit), with a hard-to-compress image in `T/photo/PhotoProcessorTest.java`
- [ ] T029 [US1] Replace the multipart calls with JSON and `photoUploadId` in `B/submission/SubmissionController.java`, `B/submission/dto/SubmitRequest.java`, `B/submission/dto/UpdateEntryRequest.java` and `B/photo/RecipePhotoController.java`. Keep today's order: texts and editability are checked before any image work. Remove the multipart settings from `R/application.yaml` and the multipart handler from `B/shared/web/ApiExceptionHandler.java`; the 5 MB answer now comes from T026
- [ ] T030 [P] [US1] Create `frontend/src/api/photoUpload.ts` and its test: ask for a ticket, send the file with the ticket's headers (CSRF header and cookies only for an address on our own site), and turn failures into today's photo messages. Add the new code to `frontend/src/components/photo/photoMessages.ts`
- [ ] T031 [US1] Use it in `frontend/src/features/submissions/submissionsApi.ts` and `frontend/src/features/recipes/recipePhotoApi.ts`, update their tests and `PhotoSection.test.tsx`, `AddRecipePage.test.tsx` and `InReviewPage.test.tsx`, and remove `postMultipart` and `putMultipart` from `frontend/src/api/client.ts` and `client.test.ts`. The form keeps its text and photo when an upload fails
- [ ] T032 [US1] Add the bucket rules for uploads: a 1 day rule for current and earlier copies of `uploads/` in `deploy/aws/bucket-lifecycle.json`, and `deploy/aws/bucket-cors.json` (PUT from the site's addresses only), applied by `ensure_bucket` in `deploy/setup.sh`. Cover them in `deploy/test/fake-aws` and `deploy/test/run-tests.sh`

### Implementation for User Story 1: starting analyses

- [ ] T033 [US1] Create `B/submission/AnalysisQueued.java` (submission ID only) and publish it from submit, update, retry and admin retry in `B/submission/SubmissionService.java`
- [ ] T034 [US1] Create `B/submission/AnalysisDispatcher.java` with two versions: nothing to do locally (the poller stays) and an asynchronous `{"task":"analyse"}` invocation of `tasks` in the `lambda` profile. It runs after commit, logs a failure without recipe text, and does nothing when no AI provider is set up
- [ ] T035 [US1] When an owner reads an entry that has waited over 60 s, or whose lease has expired, dispatch again from `B/submission/SubmissionService.java`, at most once a minute per entry and app copy
- [ ] T036 [US1] Create `B/system/TasksController.java` for `POST /internal/tasks`, present only when `COOKNOTE_TASKS_ENABLED=true`. In `B/shared/security/SecurityConfig.java` let the path through without sign-in or CSRF, so it answers 404 on `api`
- [ ] T037 [US1] Create `B/system/AnalyseTask.java`: recover, claim and analyse in turn; stop claiming in time for the last analysis to end inside the 5 minute limit; then dispatch again if entries still wait. Answer 500 while another run's lease is active, so Lambda repeats it
- [ ] T038 [US1] Make the start-up recovery in `B/submission/AnalysisRecovery.java` run only where something will start the recovered entries (local runs and `tasks`), never on `api`. Extend `T/submission/AnalysisRecoveryIT.java`

### Verification for User Story 1

- [ ] T039 [US1] Update `frontend/e2e/recipe-photos.spec.ts` for direct uploads with a photo of exactly 5 MB, and add an interrupted upload that leaves the form intact
- [ ] T040 [US1] Run `.\mvnw verify`, the four frontend checks, the script tests and the end-to-end suite, and report the results as they are

**Checkpoint**: The app behaves as before on a developer's computer.

---

## Phase 4: User Story 2 - The owner pays close to nothing while the site is quiet (Priority: P1)

**Goal**: One short daily wake-up, and emails before the cost or the free allowance gets out of hand.

**Independent Test**: Run the daily task in integration tests with a pretend Neon and S3Mock: every step
runs even if an earlier one fails, and each allowance email is sent once. In the script tests, the budget
and status command work against the pretend programs. The real bill is checked in T082.

### Tests for User Story 2

- [ ] T041 [P] [US2] Write `T/system/DailyTaskIT.java`: every step runs after an earlier failure, the answer is then 500, repeating is safe, one `analyse` event is sent only when an entry is waiting and an AI provider is set up, and expired sessions, old `throttle_event` rows and orphaned photos go while current ones stay
- [ ] T042 [P] [US2] Write `T/system/AllowanceCheckTest.java` with a pretend Neon server: below 80%, at 80%, already emailed this month, a new month, Neon unreachable, and the key never logged
- [ ] T043 [P] [US2] Extend `deploy/test/run-tests.sh` with `deploy/test/fake-neon`: the budget and SNS topic are created once with the owner's email and level (default US$5), and `status.sh` shows every item in contracts/scripts.md and sends no write call

### Implementation for User Story 2

- [ ] T044 [US2] Create `B/system/DailyTask.java` for `{"task":"daily"}` with the steps in contracts/tasks.md (waiting analyses are started with one separate `analyse` event, not run here), and run it from `B/system/TasksController.java`. The backup step comes with T062. Old rows are deleted by data-model.md `throttle_event.occurred_at`
- [ ] T045 [US2] Switch off Spring Session's own clean-up in `R/application-lambda.yaml` and call it from `B/system/DailyTask.java`
- [ ] T046 [US2] Put the photo sweep in the daily task behind `COOKNOTE_PHOTO_SWEEP_ENABLED`, **false by default in the `lambda` profile**. Use the existing `cooknote.photos.sweep-enabled`, set from `COOKNOTE_PHOTO_SWEEP_ENABLED` in `R/application-lambda.yaml`. The new site shares the bucket with the old one but starts with an empty database, so a sweep before the import would remove every existing photo as an orphan. It is turned on only after the import matches (T079). Test both settings in `T/system/DailyTaskIT.java`
- [ ] T047 [US2] Create `B/system/AllowanceCheck.java` and `B/system/OwnerEmail.java` (SNS): read Neon's compute time and storage, and email once per threshold and month. Remember what was sent in a small marker object under `state/` in the bucket, and add that folder to `specs/016-serverless-hosting/data-model.md`
- [ ] T048 [US2] Add `ensure_alerts` to `deploy/setup.sh` and its settings to `deploy/lib.sh` and `deploy/settings.example.env`: the SNS topic with the owner's email, which the owner must confirm, and the monthly AWS budget
- [ ] T049 [US2] Extend `deploy/status.sh`: functions, schedule, whether Neon is asleep (read without waking it), allowance used, newest backup's age and this month's cost. Say before using it that Cost Explorer charges about US$0.01 a request, or read the cost from the budget instead. Show whether the photo sweep is on, and keep the Lightsail part until T081
- [ ] T084 [US2] Stop polling after 5 minutes without a click, key press, scroll or touch, and resume on the next one, in `frontend/src/features/status/useSystemStatus.ts` and `frontend/src/features/submissions/usePolling.ts`, with tests using a pretend clock

**Checkpoint**: Nothing in the `lambda` profile runs on a timer, and the owner is warned about cost.

---

## Phase 5: User Story 3 - The first visitor after a quiet spell gets a clear answer (Priority: P2)

**Goal**: Waking up looks deliberate, and a save is never lost or sent twice.

**Independent Test**: In Playwright, delay or fail the first API answers and check what the visitor sees and
how many saves reach the backend.

### Tests for User Story 3

- [ ] T050 [P] [US3] Write `frontend/src/api/wake.test.ts` for the table "Waking up" in contracts/api.md, with a pretend clock: 3 s, 60 s and 4 minute limits; repeats for reads only; the backend's own problem answers not repeated, except 503 `DATABASE_UNAVAILABLE`; and one status check before a late save, shared by simultaneous saves. After 60 s without an answer: "CookNote is unavailable right now. Please try again later."
- [ ] T051 [P] [US3] Write `frontend/src/components/WakingUp.test.tsx`: announced to screen readers, reduced motion respected, page state kept, and gone once ready
- [ ] T052 [P] [US3] Write `frontend/e2e/waking-up.spec.ts`: slow and failing first answers on Explore and My recipes, the page continuing without a reload, a save after a quiet spell reaching the backend once, and a save with no answer keeping its text

### Implementation for User Story 3

- [ ] T083 [US3] Answer 503 `DATABASE_UNAVAILABLE` when no database connection can be opened, both in `B/shared/web/ApiExceptionHandler.java` and for failures in the session filter, which run before any controller. `GET /api/v1/status` keeps its own body. Test it in `T/shared/web/DatabaseUnavailableIT.java` with PostgreSQL stopped, signed in and signed out
- [ ] T053 [US3] Create `frontend/src/api/wake.ts` and use it in `frontend/src/api/client.ts` for reads and saves (photo tickets included). `frontend/src/features/status/useSystemStatus.ts` keeps showing real failures at once. After 60 s, show the message for an unavailable site from contracts/api.md, which also covers a used-up database allowance
- [ ] T054 [US3] Create `frontend/src/components/WakingUp.tsx` and `WakingUp.css` with tokens from `frontend/src/styles/tokens.css` and the existing `SimmerPot`, and show it in `frontend/src/App.tsx` over the current page without unmounting it
- [ ] T055 [US3] Say "This may not have been saved" and keep the text when a save gets no answer, in `frontend/src/features/account/accountApi.ts` (`toFailure`) and the forms that use it, with component tests
- [ ] T085 [US3] Extend `frontend/e2e/waking-up.spec.ts`: a read that gets 503 `DATABASE_UNAVAILABLE` recovers without a reload, a save that gets it keeps its text and is sent once, and an idle status page stops calling the backend
- [ ] T056 [US3] Add the waking-up screen to `frontend/e2e/accessibility.spec.ts`, then run the frontend checks and the end-to-end suite and report the results

**Checkpoint**: Stories 1 to 3 work together on a developer's computer.

---

## Phase 6: User Story 4 - The owner moves to the new hosting at once and leaves Lightsail (Priority: P2)

**Goal**: Commands that build the new hosting, switch the address and, at the end, remove Lightsail. The
import is planned after the new site is live (phase 9).

**Independent Test**: In `deploy/test/run-tests.sh`: dry runs change nothing, a second run creates nothing, a
new site that doesn't answer stops the switch, and Lightsail can't be removed before the import matched.

### Tests for User Story 4

- [ ] T057 [US4] Extend `deploy/test/fake-aws` (Lambda, ECR, SSM, Scheduler, Amplify, roles) and add `deploy/test/fake-cloudflare`. Then write the `setup.sh` cases in `deploy/test/run-tests.sh`: dry run, first run, second run, no secret in output, command lines or function settings, a pooled or unreachable Neon address refused, the photo sweep off, the first-run order below, a first run that stopped half-way and is run again, a second run after the import leaving the photo sweep on, the caps on copies, an account limit too low to reserve copies, and the log and image retention
- [ ] T058 [US4] Extend `deploy/test/fake-ssh` with stopping and starting the old app, then write the cases for switching and removal in `deploy/test/run-tests.sh`: an unready certificate or a new site that doesn't answer leaves DNS and the old app alone; the switch stops the old app but not its database; and `remove-lightsail.sh` refuses without a matching import record, a stored final dump, a working new site or the typed word

### Implementation for User Story 4

- [ ] T059 [US4] Rewrite `deploy/setup.sh` for the resources in contracts/scripts.md, with policies in `deploy/aws/` (roles for `api`, `tasks`, Scheduler and GitHub, limited to this repository's `master`). It no longer creates or changes anything on Lightsail:
  - send secrets to SSM through standard input, never as arguments;
  - follow the first-run order in contracts/scripts.md, because a function can't be created without an image;
  - give the public function URL to the `live` alias only; let 5xx answers from `tasks` count as failures; two repeats, then the SNS topic; `tasks` gets 5 minutes;
  - make the secret of research.md R4 once, keep it in SSM, and pass the rewrite that holds it in a private file, never as an argument;
  - set the Amplify rewrite, the single-page fallback, the domain and its certificate record, and add the Amplify test address to the bucket's CORS rule;
  - cap `api` at 20 copies and `tasks` at 5 (75 connections at most), after confirming Neon's connection limit at the chosen size. If the account's limit is too low to reserve copies, say so and rely on that limit. Resuming a paused function restores its cap;
  - never change the photo sweep setting on a function that already exists;
  - keep function logs for 30 days and only the newest 5 images in ECR;
  - make the failure email include the event, so it names the task that failed
- [ ] T060 [US4] Add `--switch-domain` to `deploy/setup.sh` with the steps in contracts/scripts.md. Stopping the old app also stops its hourly photo sweep, which would otherwise remove photos added on the new site
- [ ] T061 [US4] Create `deploy/remove-lightsail.sh` from the Lightsail parts of `deploy/teardown.sh`: the server, static IP, snapshots, old app user and its keys, and the `DEPLOY_*` GitHub settings. It keeps the bucket and leaves the DNS record alone, because it now belongs to the new site

**Checkpoint**: The script tests pass. Nothing real has been touched.

---

## Phase 7: User Story 5 - The owner keeps deploying, backing up and checking the site as today (Priority: P3)

**Goal**: Safe automatic deployments, daily backups that email on failure, helper access and restore steps.

**Independent Test**: Against the pretend programs, a version that fails its check never goes live; a failed
backup makes the daily task fail; and both helper levels get only what contracts/scripts.md allows.

### Backups and settings

- [ ] T062 [US5] Install `pg_dump` 18 in `backend/Dockerfile` and create `B/system/DatabaseBackup.java`, run by `B/system/DailyTask.java`: dump to a temporary file, store it in `backups/`, check it isn't empty, and keep the password out of arguments and logs. Test in `T/system/DatabaseBackupIT.java` that a stored dump restores into an empty PostgreSQL 18, and that a failed or empty dump makes the task answer 500
- [ ] T063 [P] [US5] Create `B/shared/config/SsmSettings.java`, registered in `R/META-INF/spring.factories` before `RequiredSettingsCheck`: in the `lambda` profile it reads the encrypted parameters and splits the Neon address into the existing settings with TLS required (a new `COOKNOTE_DB_SSL_MODE` in `R/application.yaml`). Test it in `T/shared/config/SsmSettingsTest.java`, including a clear failure that shows no value
- [ ] T064 [US5] Run Flyway only for `{"task":"migrate"}`, in `B/system/MigrateTask.java`, answering with the schema version. Start-up must work on an empty database, so schema validation is off in the `lambda` profile. Test it in `T/system/MigrateTaskIT.java`

### Deployment

- [ ] T086 [US5] Switch `backend/Dockerfile` to ordinary jar files (`java -jar`), then create `deploy/build-image.sh` as described in research.md R2 and R10: build `backend/`, start it once against a temporary PostgreSQL 18 container, and add the start-up cache to a clean image. Test it in `deploy/test/run-tests.sh`: the container is never saved as an image, a missing or empty cache stops the build, everybody may read the cache file, and the temporary containers are always removed. Check once with real Docker that the image starts read-only as another user and that Java accepts the cache, and that `docker compose up --build` still works
- [ ] T065 [US5] Put the release steps of research.md R10 in `deploy/release.sh`, with cases in `deploy/test/run-tests.sh`: normal release, failed migration (nothing goes live), a slow first start (the check repeats for up to 3 minutes), failed version check (the alias doesn't move and the screens aren't uploaded), a first run without functions (it only pushes the image and says so), and a repeated run
- [ ] T066 [US5] Rewrite `.github/workflows/deploy.yml` to use it: OIDC sign-in (`id-token: write`), the variables in contracts/scripts.md, the image from T086, and nothing at all while `AWS_DEPLOY_ROLE` is unset
- [ ] T067 [US5] Create `frontend/customHttp.yml` with today's security and cache headers plus HSTS, with the bucket's address filled in by `deploy/setup.sh`. A case in `deploy/test/run-tests.sh` checks that its policy matches `frontend/security-headers.inc`, except for the bucket's address in `connect-src` and the added HSTS header

### Access, removal and restore

- [ ] T068 [US5] Rewrite `deploy/aws/people-viewer-policy.json` and `deploy/aws/people-operator-policy.json` for the helper levels in contracts/scripts.md, and add pausing and resuming the API to `deploy/access.sh`; resuming the API restores its cap. Test both levels in `deploy/test/run-tests.sh`, including no access to secrets, photos or backups, that neither level may invoke a function, and that neither may read the Amplify rewrite, which holds a secret (`amplify:GetApp`, `amplify:ListApps`)
- [ ] T069 [US5] Rewrite `deploy/teardown.sh` for the new parts: asks about each, and needs the name typed for the database, backups and photos. For the database it empties Neon and then tells the owner to delete the project there, because the project-scoped key can't. Test it in `deploy/test/run-tests.sh`
- [ ] T070 [US5] Rewrite `deploy/README.md`: setup, switching, releases, access, costs, what to do if the free allowance runs out, and the steps to restore a database backup and a photo's earlier copy

**Checkpoint**: Everything is built and tested against pretend programs.

---

## Phase 8: Polish and going live

**Purpose**: Docs, a full check, and the switch in one go. The order is strict.

- [ ] T071 [P] Update `docs/architecture.md` (packages, deployment, key flows), `docs/testing.md`, `README.md`, `CLAUDE.md` and `.env.example` for the new hosting, saying that Lightsail holds the old data until the import
- [ ] T072 Run every suite in quickstart.md section 2 and report the results as they are
- [ ] T073 **OWNER** Review and merge the pull request, and lower Neon's maximum to 0.5 CU. Lightsail gets no more releases from here on
- [ ] T074 **OWNER** Run `deploy/setup.sh` and check the new site on its test address as in quickstart.md section 3, steps 1 to 6, including the page times (SC-004) and the release time (15 minutes at most)
- [ ] T075 Fix what that finds, in further pull requests if needed, and record the wake-up time, V15 and `SKIP LOCKED` results in `specs/016-serverless-hosting/research.md` (R2, R3)
- [ ] T076 **OWNER** Run `deploy/setup.sh --switch-domain`

**Checkpoint**: The new site is live on Neon. Lightsail still runs only its database, and still costs money.

---

## Phase 9: Import, then remove Lightsail

**Purpose**: Bring the old data over, check it, and leave Lightsail completely.

- [ ] T077 Look at the old database's size and version with the owner, agree the import method (recommended: research.md R11), and record it in `specs/016-serverless-hosting/research.md`
- [ ] T078 Build the agreed import as `deploy/import.sh`, following "Importing the old data" in contracts/scripts.md, and write the import record of data-model.md. Extend `deploy/test/fake-ssh` with dump, restore and checksums. Cases in `deploy/test/run-tests.sh`:
  - a dry run, and a full match;
  - a different count, a same-count different checksum and a missing photo file, each undone with the site running again and the photo sweep still off;
  - a run that stops half-way, which leaves the site paused, says so, and can be run again
- [ ] T079 **OWNER** Run the import and check your data as in quickstart.md section 4, steps 1 and 2
- [ ] T080 **OWNER** Run `deploy/remove-lightsail.sh`. After this, backups are the only way back
- [ ] T081 In its own pull request, delete `deploy/server.sh`, `deploy/server/`, `deploy/import.sh`, `deploy/remove-lightsail.sh`, `deploy/test/fake-ssh` and the Lightsail parts of `deploy/lib.sh`, `deploy/status.sh`, `deploy/settings.example.env` and the script tests. Remove `COOKNOTE_PHOTO_SWEEP_ENABLED`, so the sweep is always on in the `lambda` profile. Update `docs/architecture.md`, `docs/product.md`, `README.md` and `CLAUDE.md`, mark decision 0020 as replaced, and propose the constitution wording that drops Lightsail for the owner's approval
- [ ] T082 **OWNER** A week after T080, check the cost and allowance as in quickstart.md section 5

---

## Dependencies & Execution Order

```text
Phase 1 proof (gate) ─▶ Phase 2 ─▶ US1 ─▶ US2, US3, US4, US5 ─▶ Phase 8: merge and switch ─▶ Phase 9: import ─▶ remove Lightsail
```

### Story dependencies

- **US1**: needs phase 2 only.
- **US2**: needs the tasks endpoint (T036) and the throttle table (T018) from US1.
- **US3**: needs phase 2. It edits `client.ts` like T031, so do it after T031. T053 needs T083; T085 needs T083 and T084 (US2).
- **US4**: its script tests stand alone. A real setup also needs T062 to T067 from US5.
- **US5**: T062 needs T044; T064 needs T036; T086 comes before T065 and T066; T065 to T067 need T059 for a real run.

### Phases 8 and 9

T071 can run alongside others. T072 to T082 follow one by one.

### Within a story

- Tests first, then the database, services, API, screens and end-to-end checks.
- `deploy/test/run-tests.sh` and `deploy/test/fake-aws` are shared, so tasks that edit them run one at a time.

## Parallel Opportunities

- **US1**: T010 to T017 (tests). Then three independent tracks: T018 to T024 (limits and address), T025 to
  T032 (photos) and T033 to T038 (analyses). T029 and T033 to T035 both touch the submission code, so join them carefully.
- **US2**: T041, T042 and T043.
- **US3**: T050, T051 and T052.
- **US4 and US5**: T063 alongside one script task.

```text
# Example: US1 tests together
T010 LoginThrottleIT   T012 ClientAddressFilterTest   T013 PhotoUploadApiIT
T014 S3PhotoUploadIT   T016 AnalysisDispatchIT        T017 TasksEndpointIT

# Example: US2 tests together
T041 DailyTaskIT       T042 AllowanceCheckTest        T043 fake-neon and script cases

# Example: US3 tests together
T050 wake.test.ts      T051 WakingUp.test.tsx         T052 waking-up.spec.ts

# Example: US4 and US5 together
T063 SsmSettings       T059 setup.sh
```

## Implementation Strategy

1. **Gate**: T001 to T005. Nothing else starts until the owner has seen the results.
2. **MVP**: phase 2 and US1. The app no longer depends on one always-on process.
3. **Build the rest**: US2 to US5 on the same branch, with no release in between.
4. **Switch at once**: one merge (plus any fixes the checks need), set up, test on the Amplify address, switch the address.
5. **Import**: agree the method, run it, check it.
6. **Remove Lightsail**, then its files in a second, small pull request.

No money is saved until T080, when the server is removed.

## Notes

- Commit, push and open pull requests only when the owner asks. The owner merges.
- Tests never reach AWS, Neon, Cloudflare, GitHub or a live AI provider.
- On this Windows computer the script tests need a Linux container with `jq`, `python3` and `shellcheck`.
