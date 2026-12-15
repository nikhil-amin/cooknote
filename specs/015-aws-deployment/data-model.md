# Data Model: Deploy CookNote to AWS

There is **no database change** and no Flyway migration in this feature. The "data" here is the
configuration, files and cloud resources that make up a deployment. Exact keys are in
[contracts/configuration.md](contracts/configuration.md).

## Settings file (`deploy/settings.env`, optional, never committed)

The names the scripts use. Lines left out keep the defaults in `lib.sh`; an environment variable
wins over the file. Nothing secret goes in it.

| Field | Default | Rule |
|---|---|---|
| `APP` | `cooknote` | Tag `app=<APP>` on every resource; start of most names |
| `REGION` | `ap-southeast-2` | The AWS project's Region |
| `BUCKET` | `cooknote-nikhil` | Globally unique; setup stops if another account owns it |
| `INSTANCE`, `STATIC_IP` | `cooknote`, `cooknote-ip` | Lightsail names |
| `BUNDLE`, `BLUEPRINT` | `small_3_0`, `ubuntu_24_04` | 2 GB server, Ubuntu 24.04 |
| `APP_USER`, `APP_POLICY` | `cooknote-app`, `cooknote-app-s3` | The app's IAM user and its only policy |
| `DOMAIN`, `DNS_ZONE` | `cooknote.nikhilamin.com`, `nikhilamin.com` | Cloudflare zone holding the record |
| `GITHUB_REPO` | `nikhil-amin/cooknote` | Where deploy settings are written |
| `ACME_EMAIL` | (asked once) | Let's Encrypt notices |
| `ADMIN_USERNAME` | `cook-admin` | First admin's username (R6) |
| `EXPECTED_ACCOUNT` | (empty) | When set, every script stops in any other account |
| `KEY_DIR` | `~` | Where helper keys and a fallback deploy key are saved; refused inside the repository |
| `BACKUP_CRON` | `0 21 * * *` | Nightly backup in server time (UTC); 2:30 AM in India |
| `IMAGE_REGISTRY` | `ghcr.io/nikhil-amin` | From `GITHUB_REPO`'s owner |

## Production settings (`~/cooknote/.env` on the server, mode 600)

Written once by `server.sh`, never shown, never leaves the server except the AI key the owner types.
The groups are listed below; the full key list is in the configuration contract.

- **Site:** domain, certificate email.
- **Database:** password, made on the server with `openssl rand -hex 32`.
- **Storage:** `COOKNOTE_PHOTO_STORAGE=s3`, bucket, region, and the app user's access key ID and
  secret (one active key).
- **AI (optional):** analyzer, model, base address, display name, key. Absent means analysis is off.
- **Bootstrap (temporary):** enabled, username, password. Removed after the first healthy release.

**State transitions**:
1. Absent.
2. Written: on first `server.sh`, with bootstrap lines.
3. Live: after the first healthy release, without bootstrap lines.
4. AI changed: on `server.sh --ai`, which replaces only the AI lines.

## Release marker (`~/cooknote/release.env` on the server)

One line, `IMAGE_TAG=<commit sha>`: the last release that passed its health check. It is written by
`release.sh` only after a healthy start, read by every Compose command on the server, and used as
the rollback target.

| State | Meaning |
|---|---|
| missing | No release has ever been healthy; a failed first release leaves the site down |
| `IMAGE_TAG=A` | Release A is running and healthy |
| A, deploying B, B healthy | Becomes `IMAGE_TAG=B` |
| A, deploying B, B unhealthy | Stays `IMAGE_TAG=A`; A restarted with future migrations tolerated |

## Bucket (`s3://cooknote-nikhil`, private, versioned, encrypted)

| Prefix | Written by | Key layout | Lifetime |
|---|---|---|---|
| `photos/` | Backend (app user) | `photos/{ownerId}/{recipeId}/{photoId}-{display\|thumbnail}.webp`, all UUIDs from the server | Current copy until deleted. Earlier (noncurrent) copies 30 days after they stop being current, then gone. Delete markers left with no copies are cleaned up |
| `backups/` | `backup-db.sh` (app user's key) | `backups/cooknote-{yyyy-MM-ddTHHmmZ}.sql.gz` | 30 days after upload |

Nobody without credentials can read any object. The app user can read, write and delete current
photos and write backups. It cannot read backups, see or delete earlier copies, or change the bucket.

## Photo storage selection (backend)

| Setting | `local` (default) | `s3` |
|---|---|---|
| Used in | Development, all tests except the S3 ones, CI end-to-end | Production |
| Needs | `COOKNOTE_PHOTO_STORAGE_DIR` | `COOKNOTE_S3_BUCKET`, `COOKNOTE_S3_REGION`, AWS key in the environment; `COOKNOTE_S3_ENDPOINT` only for tests |
| Temporary files | `.tmp` then atomic move | None (writes are atomic) |
| Empty folders | Removed by the sweep | Not applicable (returns 0) |

## Cloud resources (all tagged `app=cooknote`)

- **Lightsail instance** `cooknote`: 2 GB, Ubuntu 24.04, dual-stack, firewall 22, 80 and 443.
  Created fresh or from the newest or a named snapshot.
- **Static IP** `cooknote-ip`: attached to the instance; released on pause.
- **Instance snapshots** `cooknote-<timestamp>`: made on pause, used to restore, deleted only when
  their name is typed.
- **IAM user** `cooknote-app` with the customer-managed policy `cooknote-app-s3`; no console
  password.
- **Helpers:** IAM users under path `/cooknote-people/`, named `cooknote-<name>`, each with the
  viewer or operator policy and one key.
- **DNS:** Cloudflare `A` record `cooknote` in `nikhilamin.com`, "DNS only", pointing at the static
  IP.

## GitHub settings (repository `nikhil-amin/cooknote`)

| Name | Kind | Set by | Used by |
|---|---|---|---|
| `DEPLOY_HOST` | variable | `setup.sh` | Deploy, Monitor (empty means skip) |
| `DEPLOY_USER` | variable | `setup.sh` (`ubuntu`) | Deploy, Monitor |
| `APP_DOMAIN` | variable | `setup.sh` | Deploy, Monitor |
| `SITE_PAUSED` | variable | `teardown.sh` sets `true`; `setup.sh` deletes it | Monitor (skip while paused) |
| `DEPLOY_KNOWN_HOSTS` | secret | `setup.sh` | Deploy, Monitor |
| `DEPLOY_SSH_KEY` | secret | `server.sh` | Deploy, Monitor |

The `production` environment is created by the first deploy run.
