# Contract: deployment commands (`deploy/`)

Run from `deploy/` in a bash shell with the AWS CLI v2, `jq` and `ssh`, plus the GitHub CLI if you
want the GitHub steps done for you. The commands, flags and behaviour are FoodExploria's unless
marked **CookNote**.

## Common flags (every script)

| Flag | Effect |
|---|---|
| `--dry-run` | Reads everything, changes nothing; each change it would make is printed as `[dry run] aws …` |
| `--yes` / `-y` | Answers yes/no questions; deleting data still needs the name typed (or `CONFIRM_DELETE=<name>`) |
| `--no-github` | Doesn't use the GitHub CLI even if it's signed in; prints the settings instead |
| `--help` / `-h` | Usage |

## Guarantees (every script)

- **Before anything:** checks the tools, the sign-in and `EXPECTED_ACCOUNT` (when set), and prints
  the account, Region and GitHub mode.
- **Idempotent:** a second run on a complete setup makes no change.
- **Asks before:** anything billed (with the monthly price) and before installing on or changing the
  server.
- **Never prints a secret.** Access keys for helpers go to a mode-600 file in `KEY_DIR`; everything
  else goes straight to the server or GitHub.
- **Exit codes:** 0 on success or a deliberate "stopped" answer before any change; non-zero on any
  error, with an `Error:` line.

## `setup.sh`

```text
./setup.sh [--dry-run] [--yes] [--no-github] [--fresh | --from-snapshot NAME]
```

Steps, in this order, each skipped when already done:
1. Bucket (**CookNote**: private, versioned, no policy; see research R3).
2. The app's user and policy.
3. The server (from the newest snapshot when one exists, unless `--fresh`).
4. Firewall.
5. Static IP.
6. DNS (Cloudflare when `CLOUDFLARE_API_TOKEN` is set, otherwise printed).
7. GitHub variables and known hosts (**CookNote**: also deletes `SITE_PAUSED`).
8. `server.sh --from-setup`.

## `server.sh`

```text
./server.sh [--dry-run] [--yes] [--no-github] [--new-deploy-key] [--deploy] [--ai]
```

Connects with a short-lived Lightsail SSH key, reads the server's state once, then:
1. Installs Docker, swap and updates if Docker is missing.
2. Writes `.env` if it's missing (**CookNote**):
   - a new app access key and database password;
   - asks for the admin username, and the server makes and prints the bootstrap password once;
   - asks for the AI provider settings, with the key typed hidden (Enter skips them).
3. Adds the deploy key if missing (or with `--new-deploy-key`).
4. Adds the backup to cron if missing.
5. Starts the Deploy workflow if anything changed, or with `--deploy`.

**CookNote `--ai`**: only replaces the AI lines in `.env` and restarts the backend.

## `teardown.sh`

```text
./teardown.sh [--dry-run] [--yes] [--no-github] [--everything]
```

- **Default (pause):** snapshot, delete the server, release the static IP. **CookNote**: also sets
  `SITE_PAUSED=true` in GitHub.
- **`--everything`:** pause, then for each of the snapshots, the bucket (photos, earlier copies and
  backups), the app's user and every helper, delete it only when its name is typed.

## `status.sh`

```text
./status.sh
```

Prints, and changes nothing:
- each resource's state;
- the bucket's object counts and sizes by prefix;
- an approximate monthly cost;
- **CookNote:** whether the server needs a reboot, and whether `SITE_PAUSED` is set.

## `access.sh`

```text
./access.sh grant NAME [viewer|operator]
./access.sh list
./access.sh revoke NAME
```

| Level | Can | Can't (**CookNote**) |
|---|---|---|
| viewer | See the server's state, metrics, snapshots, IP | Change anything; read any photo or backup |
| operator | viewer + start, stop, reboot, snapshot the server | Delete the server; read photos or backups; access; billing |

## `server/release.sh` (on the server; **CookNote**)

```text
~/cooknote/release.sh <commit-sha>
```

Starts `<commit-sha>`, waits for the containers and `https://$APP_DOMAIN/api/v1/status`, then:

| Outcome | Exit | `release.env` | Site |
|---|---|---|---|
| New release healthy | 0 | `IMAGE_TAG=<new>` | New release; bootstrap lines removed |
| New release unhealthy, previous one exists | 1 | Unchanged | Previous release, started with future migrations tolerated |
| New release unhealthy, no previous one | 1 | Missing | Down |
| Previous release also unhealthy | 2 | Unchanged | Down; message says so |

## `test/run-tests.sh`

```text
bash deploy/test/run-tests.sh
```

Runs every script against `fake-aws`, `fake-ssh` and `fake-gh`. It checks that:
- dry runs change nothing;
- a second setup creates nothing;
- teardown deletes only what was typed;
- access changes touch only that helper.

**CookNote** adds checks that:
- the bucket is fully private and versioned;
- no bucket policy is ever set;
- `release.sh` rolls back and exits non-zero;
- `--ai` never passes the key as an argument;
- `SITE_PAUSED` is set by pause and cleared by setup.

It runs `shellcheck` when it's installed. Exit 0 only when every check passes.
