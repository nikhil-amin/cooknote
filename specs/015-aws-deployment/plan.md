# Implementation Plan: Deploy CookNote to AWS

**Branch**: `015-aws-deployment` | **Date**: 2026-12-15 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/015-aws-deployment/spec.md`

## Summary

Put CookNote on one AWS Lightsail server the way FoodExploria runs. The deployment scripts come
from FoodExploria's `deploy/` folder: copied, renamed through settings, and changed where CookNote
differs. The main difference is the photo bucket. It is fully private and keeps old copies for 30
days, and photos are served only through the app's existing permission checks.

The backend gets an S3 adapter for the existing `PhotoStorage` interface, chosen by a setting, so
development and tests keep the local disk. It also learns the real client address behind the
proxies, which the login throttle needs.

Production images and a four-container stack (Caddy, nginx, backend, PostgreSQL) run on the server.
GitHub Actions runs every check on pull requests, including end-to-end tests against the production
images. After the checks pass on master it deploys, puts the last healthy version back
automatically when a release fails, and checks the site and its backups every hour.

## Technical Context

**Language/Version**: Java 25 (backend), TypeScript and React on Node 26 (frontend), Bash 5 (deployment scripts, as in FoodExploria), YAML (GitHub Actions, Compose)

**Primary Dependencies**: Existing Spring Boot 4.2 stack. New: AWS SDK for Java v2 `s3` with the `url-connection-client` HTTP client (research R2). Unchanged from FoodExploria: Caddy 2, nginx, PostgreSQL 18, the AWS CLI v2, `jq` and the GitHub CLI on the owner's machine

**Storage**: PostgreSQL (unchanged schema, no migration). Photos on local disk (development, tests, end-to-end) or a private, versioned S3 bucket (production)

**Testing**: JUnit 5 and Testcontainers. The S3 adapter is tested against Adobe S3Mock in a container. Vitest; Playwright end-to-end against the production images in CI; FoodExploria's Bash test runner with a pretend AWS, SSH and GitHub; `shellcheck`

**Target Platform**: Ubuntu 24.04 on a Lightsail 2 GB instance (x86_64) in ap-southeast-2; GitHub-hosted `ubuntu-latest` runners; the owner runs the scripts from WSL or CloudShell

**Project Type**: Web application (existing `backend/` and `frontend/`) plus deployment tooling (`deploy/`, `.github/workflows/`)

**Performance Goals**: A merged change is live within 20 minutes (SC-004). Photo reads through S3 add well under a second at this size. The hourly check fits GitHub's free minutes (SC-008)

**Constraints**:
- The stack fits in 2 GB of memory with swap.
- No secret in the repository, logs or script output (SC-006).
- Nothing in tests or CI calls a live AI provider or a real AWS account.
- About $12 a month (SC-007).
- The previous release must start against the newer schema when rolled back (FR-020a).

**Scale/Scope**:
- A hobby site: tens of cooks, thousands of photos at most.
- About 25 new deployment files, 3 workflows, 2 Dockerfiles and 1 new backend adapter.
- Small backend configuration changes; documentation updates.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Check | Result |
|---|---|---|
| I. Stack and monorepo | No new module; the S3 adapter lives in the `photo` package. The scripts and workflows are tooling, not app code | Pass |
| II. Simplicity and scope | Traces to decisions 0020 to 0022 and product rule 9. The one new library (AWS SDK `s3`) is justified in Complexity Tracking; the scripts are reused, not invented | Pass, with justification |
| III. Tests | Unit and integration tests for the adapter, storage selection, client address and rollback rules. End-to-end tests run on the production images; the scripts are tested against a pretend AWS | Pass |
| IV. Security and privacy | Fully private bucket. Photos only through the authorised endpoint. Secrets made on or sent straight to the server. Secure cookies over HTTPS only. The client address is trusted only from private-network proxies | Pass |
| V. Trustworthy AI | Tests and CI use the simulated provider only. The live provider stays off unless the owner enters it during setup | Pass |
| VI. Data integrity | No schema change. Photo removal stays after commit with the sweep as backstop. Rollback never runs older migrations; it only tolerates newer ones for that start | Pass |
| VII. Local-first | Local runs and tests need no cloud: storage stays `local` unless set to `s3`. Hosting stays within decisions 0020 to 0022 | Pass |
| VIII. Decisions and approval | New decision 0024 (rollback-safe migrations) and the changes to 0021 and product rule 5 are listed under "Decisions for the owner" | Pending owner approval at plan review |

**Post-design re-check (after Phase 1)**: still passes. The design adds no table, module or public
endpoint. The only new runtime dependency is the AWS SDK `s3` library. The only new test image is
S3Mock.

## Decisions for the owner (approve with this plan)

1. **Decision 0021, updated:** "In production, photos are stored in a private, versioned S3 bucket
   behind the `PhotoStorage` interface and served only through the app. Deleted or replaced photos
   are kept as hidden copies for 30 days. Development and tests keep the local disk."
2. **Decision 0024, new:** "Every release must start against the database of the release after it.
   Migrations only add (new tables, nullable columns, new indexes). Renames and removals wait one
   release. A rollback start tolerates migrations it does not know; normal starts still refuse
   them." See research R8.
3. **Product rule 5, wording:** add "photo copies are kept hidden for 30 days, like database
   backups, then removed for good". This follows from clarification 3.
4. **Behind a proxy:** the backend takes the client address from `X-Forwarded-For`, trusting only
   proxies on private networks (the Docker network). The code comment "no proxy is in scope" goes.
   Without this, one person's failed logins block everyone's (research R5).
5. **CI end-to-end tests run against the production images** with the simulated provider, so every
   pull request also tests the Dockerfiles, nginx, the security headers and the stack (research R10).

## Project Structure

### Documentation (this feature)

```text
specs/015-aws-deployment/
├── plan.md              # This file
├── research.md          # Phase 0: decisions R1–R14
├── data-model.md        # Phase 1: settings, server files, bucket layout, GitHub settings
├── quickstart.md        # Phase 1: how to validate the feature end to end
├── contracts/
│   ├── deploy-commands.md     # Script commands, flags and guarantees
│   ├── configuration.md       # Settings file, server .env and new backend settings
│   └── workflows.md           # CI, Deploy and Monitor workflows, GitHub variables and secrets
└── tasks.md             # Phase 2 (/speckit-tasks)
```

### Source Code (repository root)

```text
backend/
├── Dockerfile                                   # NEW: Maven build → Temurin 25 JRE (Ubuntu)
├── .dockerignore                                # NEW
├── pom.xml                                      # + AWS SDK s3 (url-connection-client)
└── src/
    ├── main/java/com/nikhilamin/cooknote/
    │   ├── photo/
    │   │   ├── PhotoStorage.java                # javadoc: two implementations
    │   │   ├── LocalPhotoStorage.java           # active when storage=local (default)
    │   │   ├── S3PhotoStorage.java              # NEW: private bucket, photos/ prefix
    │   │   ├── S3PhotoStorageConfig.java        # NEW: S3 client from settings, only when storage=s3
    │   │   └── PhotoStorageProperties.java      # + storage type, bucket, region, endpoint
    │   └── account/SessionController.java       # comment only: address now comes via the proxy
    ├── main/resources/application.yaml          # + COOKNOTE_PHOTO_STORAGE*, forward headers setting
    └── test/java/com/nikhilamin/cooknote/
        ├── photo/S3PhotoStorageIT.java          # NEW: against S3Mock
        ├── photo/S3PhotoStorageAppIT.java       # NEW: upload, serve, privacy, delete, sweep with storage=s3
        ├── photo/PhotoStorageSelectionTest.java # NEW: local by default, s3 needs bucket and region
        ├── account/ForwardedClientAddressIT.java # NEW: throttle keyed by the real client behind a proxy
        └── system/FutureMigrationToleranceIT.java # NEW: rollback start accepts a newer schema, normal start refuses

frontend/
├── Dockerfile                                   # NEW: Node 26 build → nginx (alpine)
├── .dockerignore                                # NEW
├── nginx.conf                                   # NEW: SPA, /api → backend, forwarded headers
└── security-headers.inc                         # NEW: CSP and other headers for pages

deploy/                                          # NEW, adapted from FoodExploria deploy/
├── README.md                                    # the one guide (FR-022)
├── settings.example.env
├── lib.sh  setup.sh  server.sh  teardown.sh  status.sh  access.sh
├── aws/
│   ├── app-user-policy.json                     # photos/ read-write-delete, backups/ write
│   ├── bucket-lifecycle.json                    # backups 30 days, old photo copies 30 days
│   ├── people-viewer-policy.json                # server state only, no bucket access
│   └── people-operator-policy.json              # + start, stop, reboot, snapshot
├── server/
│   ├── compose.prod.yml  Caddyfile  backup-db.sh  install.sh  .env.example
│   └── release.sh                               # NEW: start a tag, check health, roll back (used by Deploy)
├── ci/
│   └── compose.e2e.yml                          # NEW: production images, local photos, simulator, no Caddy
└── test/
    ├── run-tests.sh  fake-aws  fake-ssh  fake-gh

.github/workflows/
├── ci.yml                                       # NEW: backend, frontend, deploy scripts, e2e
├── deploy.yml                                   # NEW: images → ghcr.io → release.sh over SSH
└── monitor.yml                                  # NEW: hourly site and backup check

docs/architecture.md, docs/testing.md, docs/product.md (rule 5), README.md, CLAUDE.md, .env.example
```

**Structure Decision**: The existing web-app layout stays. The deployment files go in a new
top-level `deploy/` folder, as in FoodExploria, so the guide, scripts and server files sit together,
and the workflows go in `.github/workflows/`. The only backend code change is a second
`PhotoStorage` implementation in the `photo` package (Principle I).

## Complexity Tracking

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| AWS SDK for Java v2 `s3` + `url-connection-client` (runtime dependency) | Decision 0021: photos in S3, with signed requests, paging and retries | Hand-written request signing over `java.net.http` is less code to download but more code to own and test. The SDK is what FoodExploria uses, and the URL-connection client avoids pulling in Netty and Apache HTTP |
| `adobe/s3mock` test container | Tests the adapter against a real S3 protocol without AWS (Principle III, no live services) | Mocking the SDK client would not catch wrong keys, paging or errors. LocalStack is far larger |
| Bash scripts and three workflows (tooling, ~2,500 lines, mostly copied) | Decisions 0020 and 0022; the owner asked to reuse FoodExploria's scripts | CloudFormation was considered and dropped so both apps run the same way, with tested scripts the owner already knows |
| `deploy/server/release.sh` (new, ~80 lines) | Automatic rollback (clarification 1, FR-020a) needs a "last healthy tag" and a second start on the server | Doing it inline in the workflow's SSH step cannot be unit-tested with the pretend SSH, and would be harder to run by hand |
