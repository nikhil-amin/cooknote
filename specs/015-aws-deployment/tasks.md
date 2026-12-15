---

description: "Task list for feature 015: Deploy CookNote to AWS"
---

# Tasks: Deploy CookNote to AWS

**Input**: Design documents from `specs/015-aws-deployment/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md),
[data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: Mandatory (constitution Principle III). Every story has test tasks, written before or
alongside the implementation, and they must fail without it.

**Source to reuse**: FoodExploria at commit `3528e78` (`github.com/nikhil-amin/FoodExploria`),
paths `deploy/`, `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`,
`frontend/security-headers.inc` and `.github/workflows/`. "Copy from FoodExploria" means take that
file at that commit and change only what the task says, plus every `foodexploria` name (research R1).

**Organization**: Tasks are grouped by user story so each can be built and tested on its own.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an unfinished task)
- **[Story]**: US1 to US5, from spec.md
- Paths are from the repository root

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Bring in the reused files and the new dependency so every later task has its base.

- [X] T001 Copy FoodExploria's `deploy/` folder (scripts, `aws/`, `server/`, `test/`, `settings.example.env`, `README.md`) into `deploy/` unchanged, and record the source commit `3528e78` in a comment at the top of `deploy/lib.sh`
- [X] T002 Add `deploy/settings.env` to `.gitignore` (only `deploy/settings.example.env` is committed; data-model.md "Settings file")
- [X] T003 [P] Add the AWS SDK BOM to `dependencyManagement` and the `software.amazon.awssdk:s3` and `software.amazon.awssdk:url-connection-client` dependencies, excluding `netty-nio-client` and `apache-client`, in `backend/pom.xml` (research R2), with a comment explaining why
- [X] T004 [P] Mark the deploy scripts executable in git (`git update-index --chmod=+x deploy/*.sh deploy/server/*.sh deploy/test/run-tests.sh deploy/test/fake-*`) and add `*.sh text eol=lf` plus `deploy/test/fake-* text eol=lf` to `.gitattributes`, so Windows checkouts don't break the scripts

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The renamed shared script code, the production images and the production stack, which
every story uses.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

- [X] T005 Change the defaults in `deploy/lib.sh` to CookNote's (data-model.md Settings file: `APP`, `BUCKET`, `INSTANCE`, `STATIC_IP`, `APP_USER`, `APP_POLICY`, `DOMAIN`, `DNS_ZONE`, `GITHUB_REPO`, `ADMIN_USERNAME`, `IMAGE_REGISTRY`). Remove `SUPPORT_EMAIL` and `SUPPORT_PHONE` from `SETTING_NAMES` and add `ADMIN_USERNAME`
- [X] T006 Rewrite `deploy/settings.example.env` for CookNote with the fields and defaults of data-model.md Settings file, and no secrets
- [X] T007 [P] Create `backend/.dockerignore` (target/, IDE files, `.env`) and `backend/Dockerfile`: Maven-wrapper build stage on `eclipse-temurin:25-jdk` with a cache mount and layer extraction; non-root run stage on `eclipse-temurin:25-jre`; `JAVA_TOOL_OPTIONS` with `--enable-native-access=ALL-UNNAMED -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError`; a `HEALTHCHECK` on `/api/v1/status` via bash `/dev/tcp` (research R9)
- [X] T008 [P] Create `frontend/.dockerignore` and `frontend/Dockerfile`: `node:26-alpine` build (`npm ci`, `npm run build`), then `nginx:1.29-alpine` serving `dist/` with a `HEALTHCHECK` (research R9)
- [X] T009 [P] Create `frontend/nginx.conf` from FoodExploria's: proxy only `/api/` to `backend:8080` with the forwarded headers, a 6 MB body limit, the SPA fallback to `index.html`, immutable caching for `/assets/`, and no `/images`, `/actuator` or Swagger routes (research R9)
- [X] T010 [P] Create `frontend/security-headers.inc` with the Content-Security-Policy, `X-Content-Type-Options`, `Referrer-Policy` and `Permissions-Policy` from research R9
- [X] T011 Write `deploy/server/compose.prod.yml` (project `cooknote`) with:
  - **Services:** `db` (postgres:18-alpine, 384 MB), `backend` (900 MB), `frontend` (128 MB) and `caddy` (128 MB), with health-based `depends_on`.
  - **Images:** `${IMAGE_REGISTRY}/cooknote-{backend,frontend}:${IMAGE_TAG:?}`.
  - **Backend environment** from contracts/configuration.md "Server .env": `COOKNOTE_DB_HOST=db`, `COOKNOTE_PHOTO_STORAGE=s3`, `COOKNOTE_SESSION_COOKIE_SECURE=true`, `SERVER_FORWARD_HEADERS_STRATEGY=native`, and the `.env` values passed through.
  - **Rollback:** an optional `SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS` passed through for rollback starts.
  - **Logging:** json-file with rotation.
- [X] T012 [P] Adapt `deploy/server/Caddyfile` (unchanged behaviour: HTTPS, HSTS, proxy to `frontend:80`) and `deploy/server/install.sh` (`~/cooknote` instead of `~/foodexploria`)
- [X] T013 Add the forwarded-header test `backend/src/test/java/com/nikhilamin/cooknote/account/ForwardedClientAddressIT.java`. With `server.forward-headers-strategy=native`, it checks that:
  - login failures from two different `X-Forwarded-For` clients arriving through a private-address proxy are counted separately;
  - a forwarded header sent from a public address is ignored;
  - `request.isSecure()` follows `X-Forwarded-Proto` (research R5).

  It must fail before T014.
- [X] T014 Make T013 pass. Add `server.forward-headers-strategy: ${SERVER_FORWARD_HEADERS_STRATEGY:none}` to `backend/src/main/resources/application.yaml` and replace the "no proxy is in scope" comment in `backend/src/main/java/com/nikhilamin/cooknote/account/SessionController.java` with one explaining that the address comes from trusted proxies only
- [X] T015 Build both images locally (`docker build -t cooknote-backend:local backend`, then the same for the frontend). Check that the backend starts and converts a WebP photo inside the container, which proves the native library loads, and record the result in the task notes

**Checkpoint**: The renamed shared script code, the production images and the production stack all exist; the stories can start.

---

## Phase 3: User Story 1 - The owner brings CookNote online with one command (Priority: P1) 🎯 MVP

**Goal**: `setup.sh` creates or checks everything, prepares the server with safe settings, the
first admin and optional AI, and starts the first deployment.

**Independent Test**: Against the pretend AWS, SSH and GitHub, `bash deploy/test/run-tests.sh`
passes. It checks that a dry run changes nothing, a real run creates every resource once, and a
second run creates nothing (spec US1, SC-002).

### Tests for User Story 1

- [X] T016 [US1] Update the pretend AWS in `deploy/test/fake-aws`:
  - support `put-bucket-versioning`, `get-bucket-versioning`, `delete-bucket-policy` and the full public-access block;
  - make `put-bucket-policy` fail the test if it's ever called;
  - support `get-instance-access-details` for the `cooknote` instance.
- [X] T017 [US1] Update `deploy/test/run-tests.sh` for CookNote names. Add setup checks that:
  - the bucket gets versioning, all four public-access blocks and the lifecycle from `deploy/aws/bucket-lifecycle.json`, and never a policy;
  - the app user's policy matches `deploy/aws/app-user-policy.json`;
  - a second setup makes no change;
  - `server.sh` writes `.env` through stdin only, with the AI key and bootstrap password never in any command line that `fake-ssh` records;
  - `--ai` replaces only the AI lines (contracts/deploy-commands.md, `test/run-tests.sh`).

  These checks must fail before T018 to T023.

### Implementation for User Story 1

- [X] T018 [P] [US1] Write `deploy/aws/app-user-policy.json`: Get, Put and Delete object on `photos/*`, ListBucket with the `photos/` prefix condition, PutObject on `backups/*`, and nothing else (research R3)
- [X] T019 [P] [US1] Replace `deploy/aws/backups-lifecycle.json` and delete `deploy/aws/bucket-policy.json`. Add `deploy/aws/bucket-lifecycle.json` with these rules, matching data-model.md Bucket's lifetimes (research R3):
  - `backups/`: current copies expire after 30 days;
  - `photos/`: noncurrent copies expire after 30 days, and expired delete markers are removed;
  - abort incomplete multipart uploads after 1 day.
- [X] T020 [US1] Change `ensure_bucket` in `deploy/setup.sh`:
  - all four public-access blocks on;
  - `put-bucket-versioning Status=Enabled`;
  - `delete-bucket-policy` when one exists;
  - apply `bucket-lifecycle.json`;
  - an updated description and success message.

  Also update the header comment and the `ensure_app_user` description (research R3).
- [X] T021 [US1] Change `write_env` in `deploy/server.sh` to write `~/cooknote/.env` with the keys of contracts/configuration.md "Server .env":
  - database password made on the server;
  - `COOKNOTE_S3_*` and the app user's key;
  - ask `ADMIN_USERNAME` (default from data-model.md Settings file.ADMIN_USERNAME); the server makes the bootstrap password with `openssl rand -base64 18` and prints it once;
  - every value sent through the SSH session's stdin.

  Replace `~/foodexploria` paths in the probe, cron line and folder (research R6).
- [X] T022 [US1] Add the AI-settings step to `deploy/server.sh`:
  - ask for the analyzer (Enter skips), then model, base address and display name;
  - read the key with `read -rs`;
  - send the lines over stdin;
  - `--ai` runs only this step, replaces `COOKNOTE_ANALYZER` and `COOKNOTE_AI_*` lines in `.env`, and restarts the backend with `docker compose --env-file .env --env-file release.env up -d backend`.

  Update `usage` (research R7, contracts/deploy-commands.md `server.sh`).
- [X] T023 [US1] Adapt `deploy/server/backup-db.sh` and `deploy/server/.env.example`:
  - `APP_DIR=~/cooknote`;
  - dump with `pg_dump -U cooknote cooknote`;
  - file name `cooknote-<stamp>.sql.gz`;
  - read `COOKNOTE_S3_BUCKET`, `COOKNOTE_S3_REGION` and the AWS key from `.env`;
  - every Compose command uses `--env-file .env --env-file release.env`;
  - `.env.example` lists the keys of contracts/configuration.md with placeholders only.
- [X] T024 [US1] Update `ensure_github` in `deploy/setup.sh` to also delete the `SITE_PAUSED` variable when the server is up. Change the DNS record comment and every remaining `FoodExploria` text in `deploy/setup.sh` and `deploy/server.sh` to CookNote
- [X] T025 [US1] Run `bash deploy/test/run-tests.sh` and `shellcheck deploy/*.sh deploy/server/*.sh` until both pass. Record the output

**Checkpoint**: The setup scripts are complete and tested against the pretend services.

---

## Phase 4: User Story 2 - Every merge to master reaches the live site after the checks pass (Priority: P1)

**Goal**: CI on every pull request; deployment after CI passes on master; automatic rollback; an
hourly check.

**Independent Test**: The CI workflow runs green on the pull request for this branch. `release.sh`
rolls back under the pretend SSH. `FutureMigrationToleranceIT` proves a rollback start works
against a newer schema.

### Tests for User Story 2

- [X] T026 [P] [US2] Add `backend/src/test/java/com/nikhilamin/cooknote/system/FutureMigrationToleranceIT.java`. Against a database migrated one version ahead (an extra test-only migration applied directly through Flyway), it checks that:
  - the app refuses to start with the default `spring.flyway.ignore-migration-patterns`;
  - it starts with `*:future` (research R8, decision 0024).

  Use a separate `SpringApplication`, not `@DirtiesContext`.
- [X] T027 [P] [US2] Add release tests to `deploy/test/run-tests.sh`, with `deploy/test/fake-ssh` extended to pretend `docker compose` results and the status check (contracts/deploy-commands.md `server/release.sh`). They check that:
  - a healthy release writes `release.env` and removes the bootstrap lines;
  - an unhealthy release restarts the previous tag with `SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS=*:future` and exits 1;
  - a first release that fails exits 1 and writes nothing;
  - when both releases fail, it exits 2.

### Implementation for User Story 2

- [X] T028 [US2] Write `deploy/server/release.sh` per research R8 and contracts/deploy-commands.md (data-model.md "Release marker" states). It must:
  - take the tag argument;
  - read `release.env`;
  - run `up -d --wait`;
  - check HTTPS health with retries;
  - on success: mark the release, remove the bootstrap lines, prune images;
  - on failure: roll back and use the documented exit codes.
- [X] T029 [P] [US2] Add `deploy/ci/compose.e2e.yml`, an override of `compose.prod.yml` (research R10):
  - no `caddy`;
  - `frontend` on `8080:80`;
  - `COOKNOTE_PHOTO_STORAGE=local` with a volume;
  - simulated provider at `http://host.docker.internal:${COOKNOTE_E2E_PROVIDER_PORT:-8091}/v1` with `extra_hosts: host-gateway` and `COOKNOTE_AI_PROVIDER_NAME=CookNote simulator`;
  - bootstrap admin values from the environment;
  - `COOKNOTE_SESSION_COOKIE_SECURE=true`.
- [X] T030 [US2] Run the production images locally as in quickstart.md part C:
  - the full Playwright suite passes against `http://localhost:8080`;
  - check the CSP header on `/`;
  - check that `/swagger-ui.html` returns the app page;
  - check that `docker stats` stays under 1.6 GB.

  Fix the images, nginx or CSP until it passes, and record the result.
- [X] T031 [US2] Write `.github/workflows/ci.yml` per contracts/workflows.md "ci.yml" with four jobs:
  - `backend`;
  - `frontend`;
  - `deploy-scripts`;
  - `e2e`, which builds the images, starts the simulated provider in the background, brings the stack up with `--wait`, installs Chromium and runs `npm run test:e2e` with `COOKNOTE_E2E_BASE_URL` and the admin variables.

  On failure it uploads the report and logs; it always runs `compose down -v`.
- [X] T032 [US2] Write `.github/workflows/deploy.yml` from FoodExploria's, per contracts/workflows.md "deploy.yml":
  - `cooknote-` image names, commit tag only, no `latest`;
  - copy `release.sh` too;
  - the release step runs `~/cooknote/release.sh <sha>` between the GHCR login and logout;
  - skipped when `vars.DEPLOY_HOST` is empty;
  - the header comment lists the variables and secrets from data-model.md "GitHub settings".
- [X] T033 [P] [US2] Write `.github/workflows/monitor.yml` per contracts/workflows.md "monitor.yml" (research R12):
  - hourly at minute 17, plus manual runs;
  - skipped when `DEPLOY_HOST` is empty or `SITE_PAUSED` is `true`;
  - a site check with 3 tries;
  - a backup-age check over SSH that prints only the newest backup's time.
- [ ] T034 [US2] When the owner asks to push the branch and open the pull request, watch its CI run with `gh run watch` and fix until all four jobs pass. Record the run link. Until then, the jobs' commands are proven locally by T025, T030 and T043

**Checkpoint**: Checks on every pull request; deploy, rollback and monitor are ready for the owner's settings.

---

## Phase 5: User Story 3 - Photos stay private on the live site (Priority: P1)

**Goal**: An S3 photo store behind the existing interface, chosen by a setting, with every privacy,
caching and cleanup rule unchanged.

**Independent Test**: `.\mvnw verify` passes, including `S3PhotoStorageIT` and
`S3PhotoStorageAppIT` against S3Mock, and every existing photo test still passes with local storage.

### Tests for User Story 3

- [X] T035 [P] [US3] Add `backend/src/test/java/com/nikhilamin/cooknote/photo/S3PhotoStorageIT.java`, against a pinned `adobe/s3mock` container started through Testcontainers `GenericContainer` (research R14). It checks:
  - write then read both variants under the key layout of data-model.md Bucket (`photos/` prefix);
  - a missing key reads as empty;
  - `deletePhoto`, `deleteRecipe` and `deleteOwner` remove exactly their keys;
  - `files()` pages past 1,000 objects and ignores keys outside the layout;
  - `delete(StoredFile)` removes one key;
  - `deleteEmptyFolders` returns 0.
- [X] T036 [P] [US3] Add `backend/src/test/java/com/nikhilamin/cooknote/photo/S3PhotoStorageAppIT.java`, the full app with `cooknote.photos.storage=s3` against S3Mock and Testcontainers PostgreSQL. It checks:
  - the owner uploads a photo to a private recipe and sees it with `Cache-Control: private, no-store`;
  - another user and a signed-out visitor get 404 `PHOTO_NOT_FOUND`;
  - after making the recipe public everyone gets it with `private, max-age=300`, and after making it private again others get 404;
  - deleting the recipe, and separately the account, leaves no `photos/` object after commit;
  - a rolled-back save leaves no object;
  - the sweep removes an orphan object older than the grace period.
- [X] T037 [P] [US3] Add `backend/src/test/java/com/nikhilamin/cooknote/photo/PhotoStorageSelectionTest.java`. It checks that:
  - `local` is the default;
  - `s3` without bucket or region stops startup with a message naming `COOKNOTE_S3_BUCKET` or `COOKNOTE_S3_REGION`;
  - an unknown value stops startup naming `COOKNOTE_PHOTO_STORAGE`;
  - with `s3`, `COOKNOTE_PHOTO_STORAGE_DIR` isn't required.

  These are data-model.md "Photo storage selection" rules and contracts/configuration.md "New backend settings".

### Implementation for User Story 3

- [X] T038 [US3] Extend `backend/src/main/java/com/nikhilamin/cooknote/photo/PhotoStorageProperties.java`:
  - add `storage` (`local` or `s3`, default `local`);
  - add a nested `s3` record (`bucket`, `region`, `endpoint`);
  - make `storageDir` required only for `local`;
  - add validation messages that name the environment variables.

  Add the settings to `backend/src/main/resources/application.yaml` per contracts/configuration.md.
- [X] T039 [US3] Create `backend/src/main/java/com/nikhilamin/cooknote/photo/S3PhotoStorageConfig.java`. It builds an `S3Client` only when `cooknote.photos.storage=s3`:
  - URL-connection HTTP client;
  - region from settings;
  - default credentials chain;
  - when `endpoint` is set: endpoint override plus path-style access.

  The client is closed on shutdown.
- [X] T040 [US3] Create `backend/src/main/java/com/nikhilamin/cooknote/photo/S3PhotoStorage.java` implementing `PhotoStorage` per research R4 (keys under `photos/`, UUID-only layout pattern shared with the local store, content type `image/webp`, paged listing, batch deletes of at most 1,000). Never log keys' owners' data beyond IDs already logged by `PhotoEventLog`
- [X] T041 [US3] Make `LocalPhotoStorage` active only for `storage=local`, so the startup write-check runs only then, in `backend/src/main/java/com/nikhilamin/cooknote/photo/LocalPhotoStorage.java`. Update the `PhotoStorage` javadoc to name both implementations. Make `backend/src/main/java/com/nikhilamin/cooknote/shared/config/StartupDiagnostics.java` report the storage type and bucket name, never keys
- [X] T042 [US3] Add `COOKNOTE_PHOTO_STORAGE=local` with an explanatory comment to the root `.env.example` (contracts/configuration.md "Root .env.example")
- [X] T043 [US3] Run `.\mvnw spotless:apply` and `.\mvnw verify` in `backend/` until everything passes, existing photo tests included. Record the results

**Checkpoint**: Photos work identically on disk and in S3, and private photos stay owner-only.

---

## Phase 6: User Story 4 - The owner can see, pause, restore and remove the setup (Priority: P2)

**Goal**: `status.sh`, pause and restore, and full removal, adapted to CookNote.

**Independent Test**: Under `bash deploy/test/run-tests.sh`, status changes nothing; pausing leaves
a snapshot and no server and sets `SITE_PAUSED`; setup restores from the newest snapshot and clears
it; full removal deletes only what was typed.

### Tests for User Story 4

- [X] T044 [US4] Extend `deploy/test/run-tests.sh`. Pause must set `SITE_PAUSED=true` through `fake-gh`, and a following setup must delete it. `--everything` must empty a versioned bucket (every version and delete marker) only when its name is typed. Status must make no write call and must show the reboot-required line when `fake-ssh` reports it (contracts/deploy-commands.md `teardown.sh`, `status.sh`)

### Implementation for User Story 4

- [X] T045 [US4] Adapt `deploy/teardown.sh`. Pausing sets the GitHub variable `SITE_PAUSED=true` (or prints it without the GitHub CLI). Emptying the bucket deletes every object version and delete marker, since the bucket is versioned (`list-object-versions` and `delete-objects`). Change the texts to CookNote
- [X] T046 [US4] Adapt `deploy/status.sh`:
  - object counts and sizes for the `photos/` and `backups/` prefixes;
  - a "reboot required" line from one read-only SSH check;
  - the `SITE_PAUSED` state when the GitHub CLI is signed in;
  - CookNote texts.
- [X] T047 [US4] Run `bash deploy/test/run-tests.sh` until it passes and record the output

**Checkpoint**: The owner controls the monthly cost.

---

## Phase 7: User Story 5 - The owner gives a helper limited access (Priority: P3)

**Goal**: Viewer and operator access with no access to photos, backups, billing or access itself.

**Independent Test**: Under `bash deploy/test/run-tests.sh`, grant, change and revoke touch only
that helper's user, and their policies hold no S3 permission.

### Tests for User Story 5

- [X] T048 [US5] Extend `deploy/test/run-tests.sh` to check that the viewer and operator policies have no `s3:` action and match the table in contracts/deploy-commands.md `access.sh`, and that revoke deletes only `cooknote-<name>` under `/cooknote-people/`

### Implementation for User Story 5

- [X] T049 [P] [US5] Rewrite `deploy/aws/people-viewer-policy.json` (Lightsail read-only actions only) and `deploy/aws/people-operator-policy.json` (start, stop, reboot and snapshot on instances tagged `app=cooknote`), with no S3 statements
- [X] T050 [US5] Adapt the texts and policy descriptions in `deploy/access.sh` to CookNote and remove the photo wording. Run `bash deploy/test/run-tests.sh` until it passes

**Checkpoint**: All stories are complete.

---

## Phase 8: Polish & Cross-Cutting Concerns

- [X] T051 Rewrite `deploy/README.md` as the one guide (FR-022), from FoodExploria's, for CookNote. It must cover:
  - installing WSL, the AWS CLI, `jq` and `gh`;
  - `aws login`;
  - the dry run and setup, including the admin password shown once and the optional AI step;
  - `server.sh --ai`;
  - pause, restore and remove;
  - access;
  - everyday server commands with `--env-file .env --env-file release.env`;
  - restoring a backup;
  - restoring a photo's earlier copy within 30 days (research R3);
  - the rollback behaviour;
  - the Monitor workflow and how to switch it back on after 60 days without commits in a public repository;
  - the reboot-required note;
  - the Sources section.
- [X] T052 [P] Update `docs/architecture.md`. Add `deploy/` and the workflows to the code layout, the S3 store to the `photo` package row, and a "Production" key flow (request path Caddy → nginx → backend, deploy and rollback, backups, monitor). Check that decisions 0020 to 0024 match what was built
- [X] T053 [P] Update `docs/testing.md`: the new suites (`S3PhotoStorageIT`, `S3PhotoStorageAppIT`, `deploy/test/run-tests.sh`), the S3Mock container, end-to-end against the production images (quickstart.md part C), and what CI runs
- [X] T054 [P] Update `README.md` (a "Live site and deployment" section pointing to `deploy/README.md`) and the `CLAUDE.md` commands table (deploy script tests, building images); add a rule that the deployment scripts are run against real AWS only by the owner
- [X] T055 Run every local check and record the results verbatim:
  - `.\mvnw verify` in `backend/`;
  - `npm test`, `npm run lint`, `npm run format:check` and `npm run build` in `frontend/`;
  - `bash deploy/test/run-tests.sh`;
  - the production-image end-to-end run from quickstart.md part C.
- [X] T056 Scan the whole change for secrets and leftovers. Check that `.env`, `deploy/settings.env` and any key file are untracked, `git grep -i foodexploria` finds only the source credit, and no example file holds a real value. The GitGuardian check must have nothing new to flag

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: after Setup; blocks every story. T013 must fail before T014; T015
  needs T007 and T008.
- **US1 (Phase 3)**: after Phase 2.
- **US2 (Phase 4)**:
  - T026 needs only Phase 2;
  - T030 needs T029;
  - T031 needs T029 and T030;
  - T032 needs T028;
  - T034 needs T031 and the CI-checked parts of US1 and US3, because CI runs their tests.
- **US3 (Phase 5)**: after Phase 2; independent of US1 and US2 (backend only).
- **US4 (Phase 6)**: after US1 (pause and restore use `setup.sh` and the bucket changes).
- **US5 (Phase 7)**: after Phase 2.
- **Polish (Phase 8)**: after all stories.

### Within each story

Tests first and failing, then implementation, then the story's run-and-record task.

### Parallel Opportunities

- Phase 1: T003 and T004 alongside T001 and T002.
- Phase 2: T007, T008, T009, T010 and T012 together.
- US1: T018 and T019 together.
- US2: T026, T027 and T029 together; T033 alongside T031 and T032.
- US3: T035, T036 and T037 together. US3 can be built alongside US1, since they touch different
  folders.
- US5: T049 alongside US4.
- Polish: T052, T053 and T054 together.

## Parallel Example: User Story 3

```text
Task: "S3PhotoStorageIT against S3Mock in backend/src/test/java/com/nikhilamin/cooknote/photo/S3PhotoStorageIT.java"
Task: "S3PhotoStorageAppIT end-to-end privacy in backend/src/test/java/com/nikhilamin/cooknote/photo/S3PhotoStorageAppIT.java"
Task: "PhotoStorageSelectionTest in backend/src/test/java/com/nikhilamin/cooknote/photo/PhotoStorageSelectionTest.java"
```

## Implementation Strategy

### MVP

Phases 1 and 2, then US1, US3 and US2: the three P1 stories. They give a site the owner can bring
up, that keeps photos private, and that deploys itself safely. Stop and validate with
quickstart.md parts A to C.

### Incremental delivery

1. Setup and Foundational, then check the images build and run (T015).
2. US3: the backend is ready for S3. This changes nothing locally.
3. US1: the scripts are ready (pretend services).
4. US2: CI is green on the pull request; deploy and monitor are ready.
5. US4, then US5, then Polish.

The owner's real setup (quickstart.md part D) happens only after the pull request is merged, and
only by the owner.

## Notes

- No task calls a real AWS account, real Cloudflare or a live AI provider. All of them use the
  pretend services, S3Mock or the simulated provider (CLAUDE.md).
- No Flyway migration is added. T026's extra migration exists only inside the test.
- Commit only when the owner asks.
