# Research: Deploy CookNote to AWS

Every unknown from the Technical Context is settled here. Each entry gives the decision, why, and
what else was considered. "FoodExploria" means `github.com/nikhil-amin/FoodExploria` at commit
`3528e78` (merge of PR #7, `infra/aws-scripts`).

## R1. Reusing FoodExploria's deployment scripts

**Decision**: Copy `deploy/` (scripts, `aws/`, `server/`, `test/`) and `.github/workflows/deploy.yml`
into CookNote and adapt them:

- **Defaults** in `lib.sh` become CookNote's: `APP=cooknote`, `BUCKET=cooknote-nikhil`,
  `INSTANCE=cooknote`, `STATIC_IP=cooknote-ip`, `APP_USER=cooknote-app`, `APP_POLICY=cooknote-app-s3`,
  `DOMAIN=cooknote.nikhilamin.com`, `DNS_ZONE=nikhilamin.com`, `GITHUB_REPO=nikhil-amin/cooknote`.
  Region, Bundle and Blueprint are unchanged.
- **Every hard-coded `foodexploria`** (server folder `~/foodexploria`, the Compose project, database
  name and user, backup file names, workflow paths, image names) becomes `$APP` or `cooknote`.
- **Settings CookNote doesn't use** (`SUPPORT_EMAIL`, `SUPPORT_PHONE`) are removed.
- **Bucket handling** changes as described in R3.
- **`server.sh write_env`** changes as described in R6 and R7.
- **`teardown.sh` and `setup.sh`** set and clear a GitHub variable `SITE_PAUSED` (R12).
- **The pretend AWS in `test/fake-aws`** gets the S3 calls the new bucket setup uses (versioning,
  full public-access block) and loses the bucket-policy call.

The scripts stay in Bash, as FoodExploria's README says. They run from WSL or CloudShell, not
PowerShell.

**Rationale**: The owner asked for the same approach. The scripts are already settings-driven,
idempotent, tested and in use on a live site, so copying means a few small changes instead of new
code.

**Alternatives considered**:
- CloudFormation plus a PowerShell script (proposed earlier, dropped so both apps work the same).
- A shared scripts repository used by both apps: that couples two independent projects for about
  2,500 lines.
- Rewriting in PowerShell for Windows: doubles the work and loses the tests.

## R2. The S3 library

**Decision**: AWS SDK for Java v2, artifacts `software.amazon.awssdk:s3` and
`software.amazon.awssdk:url-connection-client`, versions managed by the SDK BOM in
`dependencyManagement`. The default `netty-nio-client` and `apache-client` are excluded.
- **Client:** built once, region from `COOKNOTE_S3_REGION`. Credentials come from the default chain,
  which reads `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY` from the environment.
- **Endpoint override:** `COOKNOTE_S3_ENDPOINT`, used only by tests (S3Mock), forces path-style
  addressing.

**Rationale**: It's the library FoodExploria uses, and it handles request signing, retries and
paging. The URL-connection client keeps the image small and starts without extra threads.

**Alternatives considered**:
- Spring Cloud AWS: another abstraction layer over the same SDK.
- Hand-written request signing: more code to own than it saves.
- MinIO's Java client: a different vendor's API for AWS.

## R3. A private, versioned bucket

**Decision**: `setup.sh ensure_bucket` makes the bucket:
- **Access:** `BucketOwnerEnforced`; all four public-access blocks on (FoodExploria turns two off).
  No bucket policy; an existing one is deleted.
- **Encryption:** AES256 at rest.
- **Versioning:** enabled.
- **Lifecycle (`aws/bucket-lifecycle.json`, replacing `backups-lifecycle.json`):**
  - `backups/`: current copies expire after 30 days.
  - `photos/`: earlier (noncurrent) copies expire 30 days after they stop being current; leftover
    delete markers are removed.
  - Both prefixes: unfinished multipart uploads are aborted after 1 day.
- **The app's policy** (`aws/app-user-policy.json`):
  - `s3:GetObject`, `s3:PutObject`, `s3:DeleteObject` on `photos/*`;
  - `s3:ListBucket` limited to prefix `photos/`;
  - `s3:PutObject` on `backups/*`.

  It has no `DeleteObjectVersion` or `GetObjectVersion`, so a leaked app key can hide photos but
  never destroy their earlier copies.
- **Helpers' policies** have no S3 permissions at all (spec: helpers never read photos or backups).
- **The guide** shows the owner how to restore a photo: list the object's versions, then copy the
  earlier version over the current key.

**Rationale**: Product rule 8 and FR-014: a private recipe's photo must not be readable by URL.
Versioning with a 30-day noncurrent expiry is clarification 3. The app user's missing version
permissions are what make recovery real.

**Alternatives considered**:
- Public `photos/` like FoodExploria: breaks rule 8.
- Presigned URLs: a private photo could still be fetched by anyone holding the link, and the
  5-minute or no-store cache rules would be harder to keep.
- A separate photos bucket: more resources for no gain.

## R4. The S3 adapter and choosing it

**Decision**: `S3PhotoStorage implements PhotoStorage` in the `photo` package.

- **Keys:** `photos/{ownerId}/{recipeId}/{photoId}-{display|thumbnail}.webp`. The same layout and
  UUID-only names as on disk, under one prefix.
- **`write`:** two `PutObject` calls (S3 writes are atomic, so there are no temporary objects);
  content type `image/webp`.
- **`read`:** `GetObject` as bytes; `NoSuchKey` → empty.
- **`deletePhoto`, `deleteRecipe`, `deleteOwner`:** `DeleteObject` for the known keys, or list the
  prefix and delete each object (at most 1,000 per call) for the whole-recipe and whole-owner cases.
- **`files()`:** pages through `ListObjectsV2` over `photos/` and keeps only keys that match the
  layout pattern, with `temporary=false` and `modified=LastModified`.
- **`delete(StoredFile)`:** deletes that key.
- **`deleteEmptyFolders`:** returns 0, because S3 has no folders.
- **Selection:** `cooknote.photos.storage` (`COOKNOTE_PHOTO_STORAGE`), `local` (default) or `s3`.
  `LocalPhotoStorage` is created only for `local`; `S3PhotoStorage` and its client only for `s3`.
  Startup stops with a clear message if `s3` lacks `COOKNOTE_S3_BUCKET` or `COOKNOTE_S3_REGION`.
  With `s3`, `COOKNOTE_PHOTO_STORAGE_DIR` is not needed.
- **Failures:** an SDK error on write throws, so the upload fails with the existing problem
  response, nothing is committed, and `PhotoFilesWritten`'s after-rollback cleanup removes any half.
  On delete, the error is logged by `PhotoFileCleanup` and the hourly sweep retries.

**Rationale**: The existing interface was written for this. Keeping the layout and the
after-commit and sweep design means `PhotoService`, `PhotoFileCleanup` and `PhotoSweeper` don't
change (Principle VI).

**Alternatives considered**:
- Content-addressed keys: a change of layout for no gain.
- Writing the S3 object only after commit: breaks the existing "all or nothing with the recipe"
  rule.

## R5. The real client address behind two proxies

**Decision**: Production sets `server.forward-headers-strategy=native` (environment
`SERVER_FORWARD_HEADERS_STRATEGY=native`, in `compose.prod.yml` only). Tomcat's `RemoteIpValve` then
takes the client address from `X-Forwarded-For`, but only through proxies whose address matches its
default internal-proxy pattern: 10/8, 172.16/12, 192.168/16 and 127/8, which covers the Docker
network.
- **Caddy** sets `X-Forwarded-For` to the real client address and drops what the client sent.
- **nginx** appends Caddy's address.
- **The scheme** comes from `X-Forwarded-Proto`, so `request.isSecure()` is true.
- **The default stays as it is**, so local runs and tests keep `getRemoteAddr()` as today.

An integration test checks that two different forwarded clients have separate failure counts, and
that a forwarded header from a non-private address is ignored.

**Rationale**: Without this every request comes from nginx's address, so the per-client login limit
(20 failures) would block every user at once, and the security log would record the proxy instead
of the client.

**Alternatives considered**:
- Spring's `ForwardedHeaderFilter`: trusts any sender unless filtered.
- Reading `X-Forwarded-For` in code: duplicates what Tomcat already does safely.

## R6. The first admin on the server

**Decision**: When `server.sh` writes `.env` for the first time:
- **It asks** for the admin username (default `cook-admin`, checked against the same simple rules
  before sending).
- **The server makes the password** (`openssl rand -base64 18`, 24 characters), adds
  `COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true`, `_USERNAME` and `_PASSWORD`, and prints the password once
  through the SSH session to the owner's terminal, with a line saying it won't be shown again.
- **After each healthy release**, `release.sh` deletes the three `COOKNOTE_ADMIN_BOOTSTRAP_*` lines
  from `.env`.

The bootstrap already does nothing once an admin exists, and logs that. With the lines gone, later
starts never see a password.

**Rationale**: FR-010 with the existing bootstrap code unchanged (decision 0012). The password is
never on the owner's disk, in GitHub, or in a log; the bootstrap never logs passwords.

**Alternatives considered**:
- The owner types a password: they would have to invent a strong one, and it would sit in shell
  history if mistyped as an argument.
- Removing the lines from the app itself: the app should not edit its own settings.

## R7. AI provider settings

**Decision**: `server.sh` asks for the provider (`COOKNOTE_ANALYZER`: empty, `openai` or
`anthropic`), model, base address and display name. It asks for the key with `read -rs`, so the key
is not echoed. The values go into `.env` through the SSH session's standard input, never as command
arguments. Pressing Enter at the provider question writes no AI lines, so analysis stays off.

`server.sh --ai` runs only this step on an existing server: it replaces the `COOKNOTE_AI_*` and
`COOKNOTE_ANALYZER` lines and restarts the backend. Budget and daily limits keep the app's defaults
($5 a month, 20 a day) unless the owner adds lines by hand.

**Rationale**: FR-009 and decision 0018. Switching on a live provider stays the owner's act.

**Alternatives considered**:
- Storing the key in GitHub secrets and writing it at deploy: it would then pass through every
  workflow run.

## R8. Rollback and migrations

**Decision**: `deploy/server/release.sh <tag>` runs on the server for each deployment:
1. Read the last healthy tag from `~/cooknote/release.env` (`IMAGE_TAG=<sha>`, missing on the
   first release).
2. Set `IMAGE_TAG=<tag>` and run `docker compose up -d --wait --wait-timeout 300`, then check
   `https://$APP_DOMAIN/api/v1/status` returns 200, retrying for about 2 minutes.
3. If it's healthy: write `IMAGE_TAG=<tag>` to `release.env`, remove the bootstrap lines (R6), prune old images
   (keeping the previous tag's), exit 0.
4. If not, and there is a previous tag: start the previous tag with
   `SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS='*:future'` set for that start only, check its health,
   print both outcomes and exit 1. Without a previous tag, exit 1 with the site down (spec edge
   case).

Images are pushed with the commit tag only, never `latest`, so a manual `compose up` on the server
can't pick up a broken release. `.env` carries no tag. Every Compose command on the server (in
`release.sh`, `backup-db.sh` and the guide) uses `--env-file .env --env-file release.env`, so a
restart by hand runs the last healthy release.

**Migration rule (decision 0024)**: today `spring.flyway.ignore-migration-patterns` is `""`, so a
release refuses to start against a newer schema. That stays for normal starts. Only the rollback
start tolerates "future" migrations, and only additive migrations are allowed, so the older code
keeps working. The rule goes in `docs/architecture.md` and `CLAUDE.md`. An integration test starts
the app against a schema with one extra future migration: it fails without the override and starts
with it.

**Rationale**: Clarification 1 and FR-020a. Rolling back the schema is unsafe and slow; making
schemas additive is the usual practice.

**Alternatives considered**:
- Blue-green on one server: not enough memory.
- Database snapshot before each deploy: restoring loses writes made after it.

## R9. Images

**Decision**:

**Backend** (`backend/Dockerfile`):
- **Build stage:** `eclipse-temurin:25-jdk` runs `./mvnw -B -q -DskipTests package` with a Maven
  cache mount, then extracts the layers with `-Djarmode=tools`.
- **Run stage:** `eclipse-temurin:25-jre`, which is Ubuntu-based, so glibc is there for the bundled
  `native/Linux/x86_64/libwebp-imageio.so`.
- **Runtime:** a non-root user; `JAVA_TOOL_OPTIONS="--enable-native-access=ALL-UNNAMED
  -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"`.
- **Health check:** `/api/v1/status` through bash `/dev/tcp`, since there's no curl in the image.

Alpine is ruled out because the WebP library is built against glibc.

**Frontend** (`frontend/Dockerfile`):
- **Build stage:** `node:26-alpine` runs `npm ci` and `npm run build`.
- **Run stage:** `nginx:1.29-alpine` with `nginx.conf` (from FoodExploria, with `/images` and
  `/actuator` removed, proxying only `/api/`) and `security-headers.inc`.
- **Content-Security-Policy:** `default-src 'self'; img-src 'self' blob: data:; style-src 'self';
  style-src-attr 'unsafe-inline'; script-src 'self'; connect-src 'self'; font-src 'self';
  frame-ancestors 'none'; base-uri 'self'; form-action 'self'`. Two components use inline `style=`,
  hence `style-src-attr`.
- **Other headers:** `X-Content-Type-Options`, `Referrer-Policy`, `Permissions-Policy`. HSTS comes
  from Caddy.

**Rationale**: The FoodExploria structure, plus CookNote's native-library and Maven needs.
Swagger UI and `/v3/api-docs` aren't proxied, so they're unreachable in production.

**Alternatives considered**:
- A distroless JRE: no shell for the health check.
- Building on the server: slow, and needs memory the 2 GB server doesn't have.

## R10. CI end-to-end tests against the production images

**Decision**: The `e2e` job:
- **Builds** both images.
- **Starts** `deploy/server/compose.prod.yml` with the override `deploy/ci/compose.e2e.yml`:
  - no Caddy; the frontend is published on `localhost:8080`;
  - `COOKNOTE_PHOTO_STORAGE=local` on a volume;
  - `SERVER_FORWARD_HEADERS_STRATEGY=native`;
  - the bootstrap admin from random values;
  - the backend pointed at the simulated provider (`npm run e2e:provider` on the runner, reached
    through `host.docker.internal` via `extra_hosts: host-gateway`), with
    `COOKNOTE_AI_PROVIDER_NAME="CookNote simulator"` so the global setup accepts it.
- **Runs** Playwright with `COOKNOTE_E2E_BASE_URL=http://localhost:8080` and the admin variables.

Session cookies are `Secure`; Chromium treats `http://localhost` as a secure context, so they work.

**Rationale**: One job proves the journeys, the images, nginx routing, the security headers and the
proxy settings together. `start-local.ps1` is Windows-only.

**Alternatives considered**:
- Running the backend from Maven and Vite in CI: doesn't test the images or headers.
- S3Mock in end-to-end: already covered by `S3PhotoStorageAppIT`, and adds startup time.

## R11. CI workflow shape

**Decision**: `ci.yml` runs on `pull_request` and on `push` to `master`.

| Job | Contents |
|---|---|
| `backend` | `actions/setup-java` (Temurin 25, Maven cache), `./mvnw -B verify` (Spotless check, unit tests, `*IT` with Testcontainers) |
| `frontend` | Node from `.nvmrc`, `npm ci`, `npm run lint`, `npm run format:check`, `npm test`, `npm run build` |
| `deploy-scripts` | `shellcheck` and `bash deploy/test/run-tests.sh` (pretend AWS, SSH and GitHub) |
| `e2e` | Needs `backend` and `frontend`; as in R10 |

- **Permissions:** `contents: read`.
- **Concurrency:** per ref, cancelling older runs.
- **No secrets:** none used, so pull requests from forks run the same checks.

**Rationale**: FR-018; the commands match `CLAUDE.md`, so local and CI runs agree (Principle VII).

## R12. Deploy and Monitor workflows

**Decision**:

**`deploy.yml`** (from FoodExploria):
- Runs on `workflow_run` of CI completed on `master` (push events only) and `workflow_dispatch`.
- Skipped when `vars.DEPLOY_HOST` is empty; concurrency group `deploy-production` with no
  cancelling.
- Builds both images with Buildx and the GHA cache, pushes `ghcr.io/nikhil-amin/cooknote-{backend,frontend}:<sha>`.
- Copies `compose.prod.yml`, `Caddyfile`, `backup-db.sh` and `release.sh`.
- Logs the server in to GHCR with the job token, runs `release.sh <sha>`, logs out. The job fails
  when `release.sh` exits non-zero, which happens after a rollback.

**`monitor.yml`**:
- Runs on `schedule: '17 * * * *'` (hourly, off the hour) and `workflow_dispatch`.
- Skipped when `vars.DEPLOY_HOST` is empty or `vars.SITE_PAUSED == 'true'`.
- Step 1: `curl --fail` on `https://$APP_DOMAIN/api/v1/status` with 3 retries.
- Step 2: SSH with `DEPLOY_SSH_KEY` and `DEPLOY_KNOWN_HOSTS`, check that
  `~/backups/cooknote-*.sql.gz` has a file newer than 26 hours (`find -mmin -1560`).
- Either failing fails the run, and GitHub emails the owner. No new secret.

`teardown.sh` sets `SITE_PAUSED=true`, and `setup.sh` deletes it when the server is back.

**Rationale**: FR-019 to FR-021a and clarification 2. Running hourly costs about 720 minutes a month
while the repository is private, within the free 2,000.

## R13. Server housekeeping

**Decision**: Keep FoodExploria's `install.sh`: Docker from Docker's repository, 2 GB swap,
`unattended-upgrades` for security updates without automatic reboots.
- `status.sh` adds a line when the server reports `/var/run/reboot-required`, read over SSH only
  when the owner runs status.
- Memory limits: database 384 MB, backend 900 MB, frontend and Caddy 128 MB each.
- Backups keep the last 7 on the server (FR-012).

**Rationale**: Covers the clarification left outstanding (reboots) without surprise downtime; the
owner reboots when status says so.

## R14. Test doubles and versions

**Decision**:
- S3Mock image `adobe/s3mock` pinned to a fixed version tag, chosen at implementation, not `latest`.
- `shellcheck` from the runner image.
- Workflow actions at the major versions FoodExploria uses: `actions/checkout@v5`,
  `setup-java@v5`, `setup-node@v5`, `docker/*@v3` and `@v6`.
- Node 26 in the frontend image, matching `.nvmrc`.
- `postgres:18-alpine` and `caddy:2-alpine` as on the local stack and in FoodExploria.

**Rationale**: Pinned test images keep CI repeatable, and matching versions keep local and
production alike.
