# Deploying CookNote to AWS

Everything to do with the live site is in this folder, and this page is the one guide for it. The
whole setup is made by one command, `./setup.sh`, and every script asks before anything that costs
money or deletes data.

```
browser ──https──▶ Lightsail server (Ubuntu, Docker)
                    ├── Caddy          ports 80 and 443, free Let's Encrypt certificate
                    ├── nginx          the React site; passes only /api/ on
                    ├── Spring Boot    the API; serves photos only after its own privacy checks
                    └── PostgreSQL     data on the server's disk, dumped to S3 every night
                                 │
                    S3 bucket ◀──┘ recipe photos and database backups (private, versioned)

GitHub Actions: CI passes on master ─▶ build images ─▶ push to ghcr.io ─▶ SSH to server ─▶ pull and restart
```

| What | AWS service | Cost |
| --- | --- | --- |
| Server, 2 GB memory, 60 GB disk, static IP, 1.5 TB transfer in Sydney | Lightsail | $12 a month |
| Recipe photos, their earlier copies and backups | S3 | a few cents a month at this size |
| Certificates | Let's Encrypt via Caddy | free |
| Images | GitHub Container Registry | free |

Photos are **private**: nothing in the bucket is public. Browsers never talk to S3. The app reads a photo
with its own key and serves it only to people who may see that recipe.

## Moving to serverless (feature 016)

The Lightsail server above is being replaced by pay-per-use hosting (decision 0026), at about $1 a month
instead of $12:

```
browser ──https──▶ Amplify Hosting (the React site, security headers)
                    └── /api/* ──▶ Lambda function "cooknote" (Spring Boot, 2 GB) ──▶ Neon PostgreSQL 18 (free)
                                    └── photos ──▶ the same S3 bucket
EventBridge Scheduler, 21:00 UTC every night ──▶ the same function: expired sessions, photo clean-up
GitHub Actions: CI passes on master ─▶ Deploy (serverless): image to ECR ─▶ function ─▶ screens to Amplify
```

| What | Service | Cost |
| --- | --- | --- |
| The backend, about 50 visits a day | Lambda | $0, inside the always-free allowance |
| The screens | Amplify Hosting, free plan | $0 |
| The database, 1 GB, 100 compute hours a month | Neon, free plan | $0 |
| Images (five kept), photos, logs | ECR, S3, CloudWatch | under $1 |

Amplify only forwards `/api/*`, under a secret path that the function checks, so nobody can call the
function's own address. The first page after a quiet spell takes about 10 seconds while Lambda and Neon
wake up. AI analysis stays off on Lambda for now: new recipes wait under **In review**, as they do today.
If Neon's free hours ever run out, the site stops until the next month; Neon's dashboard shows the use.

There is **no nightly backup** on this setup (decision 0029), to keep it at about $0. What's left: Neon's
free plan can restore the database to any moment in the last 6 hours (Neon console > Restore), the photos
keep their earlier copies for 30 days in the versioned bucket, and you can take a copy yourself at any
time (see Day to day).

### The switch, step by step

Nothing here touches the Lightsail server until step 6, and the site stays on it until step 8.

1. **Merge the pull request.** The usual Deploy workflow still updates the Lightsail server; the new one
   waits for its settings.
2. **Make a Neon project** at <https://neon.com>: region AWS Asia Pacific (Sydney), PostgreSQL 18. In
   **Connect**, switch **Connection pooling** off and copy the connection string.
3. **Copy the data into Neon**, on the server (Lightsail console > `cooknote` > **Connect using SSH**).
   It asks for the connection string without showing it:

   ```bash
   cd ~/cooknote
   docker compose -f compose.prod.yml exec -T db pg_dump -U cooknote --no-owner --no-privileges --no-comments cooknote > ~/neon-import.sql
   read -r -s -p "Neon connection string: " NEON_URL; echo; export NEON_URL
   docker compose -f compose.prod.yml exec -T -e NEON_URL db sh -c 'psql "$NEON_URL" -v ON_ERROR_STOP=1 -1 -q' < ~/neon-import.sql
   unset NEON_URL
   ```

   Do this before step 4: the function makes empty tables when it first starts, and the copy needs an
   empty database. Photos don't move; both sites use the same bucket. Anything added on the old site
   after this stays there, so do steps 3 to 8 in one sitting (there are no other users yet).
4. **Set it up** (in WSL, with Docker Desktop running, in `deploy/`):

   ```bash
   ./serverless.sh --dry-run
   ./serverless.sh
   ```

   It asks for the Neon connection string again, builds the backend image, and makes the function, the
   nightly clean-up schedule, the Amplify app, the GitHub sign-in role and the GitHub variables. Running it again
   changes nothing.
5. **Upload the screens:** in GitHub, **Actions > Deploy (serverless) > Run workflow**. From now on every
   merge to master runs it by itself.
6. **Try it** on the address `serverless.sh` printed (`https://main.<app id>.amplifyapp.com`): sign in as
   `cook_admin`, open your recipes and their photos, add one with a photo.
7. **Connect the address:** `./serverless.sh --domain`. Add the first record it prints (the certificate
   check) in Cloudflare, **DNS only**. Run it again until the status is `PENDING_DEPLOYMENT` or `AVAILABLE`.
8. **Switch:** in Cloudflare, delete the A record for `cooknote` and add the second record it printed
   (a CNAME), **DNS only**. Visitors move over within a few minutes. If anything is wrong, put the A record
   back (the server's static IP, which `./status.sh` shows) and the server answers again.
9. **After a few quiet days:** in GitHub, delete the variable `DEPLOY_HOST` (so only the new workflow
   deploys), then remove the server with `./teardown.sh --no-snapshot` (it asks you to type its name). The
   bucket and its photos stay, and so do the server's old backups in `backups/` until they expire after 30
   days. Keep a copy of `~/neon-import.sql` on your computer first if you'd like one.

### Day to day

| Task | How |
| --- | --- |
| Release | Merge to master; Deploy (serverless) runs after CI |
| Logs | CloudWatch, log group `/aws/lambda/cooknote` (kept 30 days) |
| Undo a mistake in the data | Neon console > Restore, to a moment in the last 6 hours |
| Take a copy yourself | `pg_dump --no-owner --no-privileges "<Neon connection string>" > cooknote.sql` (PostgreSQL 18's `pg_dump`, for example `docker run --rm -i postgres:18 pg_dump ...`) |
| Release the current checkout yourself | `./serverless.sh --new-image` |
| Take it all down | Delete the Amplify app `cooknote`, the function `cooknote`, the schedule `cooknote-daily`, the ECR repository and the roles `cooknote-lambda`, `cooknote-scheduler` and `cooknote-github-deploy` |

## What you install first (Windows)

The scripts are bash scripts. They don't run in Command Prompt or PowerShell, so use **WSL** (Windows
Subsystem for Linux), or AWS CloudShell (the icon at the top of the AWS console, which already has
everything and is signed in, so you can skip steps 1 and 3 there).

1. **WSL with Ubuntu.** In PowerShell as administrator: `wsl --install -d Ubuntu`, restart, and finish
   Ubuntu's first-run setup. Open the **Ubuntu** terminal for everything below.
2. **`jq`, `unzip`, `curl` and `git`:** `sudo apt update && sudo apt install -y jq unzip curl git`
3. **The AWS CLI v2:** follow [Install the AWS CLI](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html)
   (Linux, x86-64).
4. **The GitHub CLI (`gh`)**, so the scripts can set the deploy settings for you: follow
   [Installing gh on Linux](https://github.com/cli/cli/blob/trunk/docs/install_linux.md), then
   `gh auth login`. It's optional; without it the scripts print what to set by hand.

## Set it up

1. Sign in to the `cooknote` project. No access keys needed.

   ```bash
   aws login
   ```

2. Get the scripts (in WSL, in your Linux home folder, not under `/mnt/c`).

   ```bash
   git clone https://github.com/nikhil-amin/cooknote.git
   cd cooknote/deploy
   ```

3. See what it would do, then do it.

   ```bash
   ./setup.sh --dry-run
   ./setup.sh
   ```

That's the whole setup. `setup.sh` makes whatever is missing, in this order, and leaves what's already
there alone, so it's safe to run again at any time:

1. **S3 bucket** for recipe photos and database backups. It is private (all four public-access blocks
   on, no bucket policy), encrypted, and versioned.
2. **The app's IAM user**, allowed to read, write and delete photos, and write backups. Nothing else:
   it can't read backups, see or delete earlier copies, or change the bucket.
3. **Lightsail server**, Ubuntu 24.04, 2 GB. It shows the price and asks before creating it.
4. **Firewall** (ports 22, 80, 443) and a **static IP**.
5. **DNS**: points the site's name at the server on Cloudflare if `CLOUDFLARE_API_TOKEN` is set (a
   token that can edit DNS for the zone). Otherwise it prints the record to add ("DNS only", not proxied).
6. **GitHub deploy settings** (`DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_KNOWN_HOSTS`, `APP_DOMAIN`).
7. **The server itself**, over SSH with a short-lived key from Lightsail: Docker, swap and security
   updates; the app's `.env` (see below); a deploy key; and the nightly backup (2:30 AM India time).
8. **The first deploy**, which builds the app and starts it.

### The first administrator and the optional AI provider

When `server.sh` writes `.env` for the first time (setup runs it for you), it asks for:

- **Your email**, which Let's Encrypt uses for certificate notices (if it isn't in `settings.env`).
- **The first administrator's username** (3 to 30 letters, digits or underscores; default `cook_admin`).
  The server makes the password, **shows it once** in your terminal and keeps it only until the first
  deploy, after which the three `COOKNOTE_ADMIN_BOOTSTRAP_*` lines are removed. Save the
  password in a password manager, sign in, then change it in the app's account settings.
- **An AI provider** (optional): `openai` (any OpenAI-compatible service), `anthropic`, or Enter to
  skip. For a provider it asks for the model, the service address, a display name and the API key,
  which is typed hidden and goes straight to the server over SSH, never as a command argument. With
  no provider, analysis stays off and recipes wait until you set one. A hosted provider receives
  recipe text and may cost money; the app's monthly budget ($5) and daily limits apply.

To add, change or remove the provider later:

```bash
./server.sh --ai
```

This replaces only the `COOKNOTE_ANALYZER` and `COOKNOTE_AI_*` lines in `.env` and restarts the
backend. Pressing Enter at the first question switches analysis off.

Steps 6 to 8 happen by themselves when the GitHub CLI is signed in (`gh auth login`). Without it,
`setup.sh` prints the GitHub settings to add by hand, saves the deploy key to a private file in your
home folder for you to paste into GitHub, and you start the Deploy workflow from the Actions tab.

The AWS CLI and GitHub CLI have to be signed in to the right account and repository: the scripts print
both before they change anything.

## How a release reaches the site

1. A pull request runs **CI**: the backend and frontend checks, and the end-to-end tests with Docker
   Compose and the simulated AI provider.
2. After CI passes on `master`, **Deploy** builds both images, tags them with the commit id and
   `latest`, and pushes them to ghcr.io.
3. It copies `compose.prod.yml`, the `Caddyfile` and `backup-db.sh` to the server, pulls the new images
   and restarts the app, waiting until every container is healthy. Then it removes the admin bootstrap
   lines from `.env` and checks that `https://<domain>/api/v1/status` answers.

If a release fails, the Deploy run fails and GitHub emails you. Fix it and merge again, or start the
Deploy workflow for an earlier commit from the Actions tab.

## Pause it to save money, and bring it back

Lightsail bills a stopped server the same as a running one, so stopping alone saves nothing. Pausing
takes a snapshot, deletes the server, releases the static IP and clears `DEPLOY_HOST` in GitHub, so
deploys skip until the site is back.

```bash
./teardown.sh --dry-run
./teardown.sh
```

While paused, the site is offline, the snapshot costs about $0.05 per GB a month (a few dollars at
most) and the bucket a few cents. To bring it back with all its data, run `./setup.sh` again: it uses
the newest snapshot. The server gets a new IP address, which `setup.sh`
updates in Cloudflare and GitHub, or prints for you.

To remove everything instead, run `./teardown.sh --everything`. It pauses first, then asks about the
snapshots, the bucket (every photo, earlier copy and backup) and the app's user one at a time. For each,
you type its name to delete it; anything else keeps it. It also removes everyone's access made by
`access.sh`. The AWS project itself is closed in AWS Settings > Projects.

## Give someone access

**Full access, with their own console sign-in**, for someone you'd trust with everything in the
project: in AWS Settings, choose **Team > Invite new team member**, enter their email and pick the
`cooknote` project. They need an AWS Builder ID and have 14 days to accept. A team member can do
anything in the project except invite people or touch billing. To take it back, remove them on the same
page. AWS only offers this in AWS Settings, so there's no script for it.

**Limited access, from the command line**, for someone who should only look, or only restart the server:

```bash
./access.sh grant ravi                 # viewer
./access.sh grant ravi operator        # change ravi to operator (same key)
./access.sh list                       # who has access, at which level
./access.sh revoke ravi                # their key stops working right away
```

| Level | Can | Can't |
| --- | --- | --- |
| viewer | See the server's state, metrics, snapshots and IP | Change anything; read any photo or backup |
| operator | All of that, plus start, stop, restart and snapshot the server | Delete the server; read any photo or backup; change access; see billing |

`grant` saves their access key to a private file in your home folder. Send that file to them privately,
then delete your copy. They set it up with `aws configure --profile cooknote`. Neither level can SSH
into the server: to allow that, add their public key to `~/.ssh/authorized_keys` on the server.

## Other commands

| Command | What it does |
| --- | --- |
| `./status.sh` | Shows what exists right now and roughly what it costs a month. Changes nothing. |
| `./server.sh --ai` | Changes the AI provider (see above). |
| `./server.sh --new-deploy-key` | Replaces the deploy key. `server.sh` is the last part of `setup.sh`; run it on its own only to redo one of its steps. |

Every script takes `--dry-run` (change nothing), `--yes` (don't ask the yes/no questions; deleting data
still needs typing) and `--no-github` (don't use the GitHub CLI even if it's signed in). `--help` lists
the rest.

## In your own AWS account

The names the scripts use (bucket, server, Region, domain and so on) default to the live site's, so the
live setup needs no settings file. To set CookNote up somewhere else:

1. **Make an AWS project.** With no AWS account yet, run `aws signup` (AWS CLI 2.41 or later): it makes
   an AWS Builder ID and a first project and signs the CLI in. With a Builder ID already, add a project
   in AWS Settings > Projects > Create project, then `aws login`. Either way, turn on MFA for the
   Builder ID in AWS Settings.
2. **Fork this repository** on GitHub, so the Deploy workflow runs for your server, and run
   `gh auth login`.
3. **Copy `settings.example.env` to `settings.env`** in this folder (it is git-ignored) and set at
   least `BUCKET` (bucket names are shared by everyone on AWS, so it must be your own), `DOMAIN`,
   `DNS_ZONE` and `GITHUB_REPO`.
4. **Run `./setup.sh --dry-run`, then `./setup.sh`**, as above.

If you have more than one project, put `EXPECTED_ACCOUNT=<the project's account ID>` in `settings.env`
and the scripts stop if they're signed in to any other one.

## On the server

```bash
cd ~/cooknote
docker compose -f compose.prod.yml ps                 # what is running and healthy
docker compose -f compose.prod.yml logs -f backend    # follow the API's logs
docker compose -f compose.prod.yml restart backend    # restart one part
./backup-db.sh                                        # take a backup now
```

### Restore a backup

Into an empty database (the newest backup is in `~/backups`, older ones are in S3 under `backups/` for
30 days; download one with the AWS CLI on your own computer):

```bash
gunzip -c ~/backups/cooknote-<date>.sql.gz | docker compose -f compose.prod.yml exec -T db psql -U cooknote cooknote
```

### Restore a photo's earlier copy

The bucket is versioned: when a photo is deleted or replaced, its earlier copy stays for 30 days. The
app's key can't see those copies, so use your own AWS sign-in, on your own computer. Find the photo's
folder first: the recipe's photo files are under `photos/<owner id>/<recipe id>/`.

```bash
aws s3api list-object-versions --bucket cooknote-nikhil --prefix photos/<owner id>/<recipe id>/
# note the VersionId of the copy you want (not the delete marker), then copy it back over the current key:
aws s3api copy-object --bucket cooknote-nikhil --key <the key> \
  --copy-source "cooknote-nikhil/<the key>?versionId=<VersionId>"
```

If the photo was deleted, first remove the **delete marker** that hides it:
`aws s3api delete-object --bucket cooknote-nikhil --key <the key> --version-id <the marker's VersionId>`.
The app only shows a photo that its database row still names, so a restored file for a deleted recipe
stays hidden; restore the database from a backup as well if you need the recipe itself.

## What's in this folder

| Path | What it is |
| --- | --- |
| `setup.sh`, `teardown.sh`, `access.sh`, `status.sh` | The commands above |
| `server.sh` | Gets the server ready over SSH; `setup.sh` runs it. `--ai` changes the AI provider |
| `serverless.sh`, `serverless/build-image.sh` | The serverless setup (see Moving to serverless), and the Lambda image build that it and the Deploy (serverless) workflow use |
| `lib.sh`, `settings.example.env` | Shared code and the names the scripts use |
| `aws/` | The bucket lifecycle, IAM policies, image lifecycle and Amplify headers the scripts apply |
| `server/` | Files that end up on the server: `compose.prod.yml`, `Caddyfile` and `backup-db.sh` (copied by every deploy), `install.sh` (run once by `server.sh`) and `.env.example` (what `.env` holds) |
| `ci/` | `compose.e2e.yml`: adds the simulated AI provider to `docker-compose.yml` for the end-to-end tests |
| `test/` | Tests for the scripts |

The GitHub workflows are in `.github/workflows/`: `ci.yml`, `deploy.yml` (Lightsail) and
`deploy-serverless.yml` (Lambda and Amplify).

## Testing the scripts

```bash
bash deploy/test/run-tests.sh
```

This runs every script against a pretend AWS account, a pretend server and a pretend GitHub CLI, so
nothing real is touched. It checks that dry runs change nothing, that a second setup creates nothing
new, that the bucket is private and versioned with no policy, that the AI key and administrator password
never appear in a command line, that teardown keeps
what it should and only deletes what you typed, and that access changes touch only the person's own
user. With `shellcheck` installed it lints the scripts, and with the AWS CLI installed it checks every
command the scripts sent against the CLI's own rules, offline. Only you run the scripts against real
AWS.

## Sources

- [Invite team members to collaborate in AWS Settings](https://docs.aws.amazon.com/accounts/latest/reference/invite-team-members.html)
- [A practical guide to AWS permissions for AI coding agents](https://builder.aws.com/content/3Ly2ztSthDlROc0vMUoWcP1JlxW/a-practical-guide-to-aws-permissions-for-ai-coding-agents) (IAM users in a project are for programmatic access only)
- [Sign up for AWS (new)](https://docs.aws.amazon.com/accounts/latest/reference/sign-in-new.html) (`aws signup`, `aws login`)
- [Create a project in AWS Settings](https://docs.aws.amazon.com/accounts/latest/reference/create-project.html) (console only)
- [Lightsail actions, resources and condition keys](https://docs.aws.amazon.com/service-authorization/latest/reference/list_amazonlightsail.html)
- [Amazon S3 versioning](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Versioning.html) and [lifecycle rules](https://docs.aws.amazon.com/AmazonS3/latest/userguide/lifecycle-configuration-examples.html) (restoring earlier copies, expiring them)
- [GitHub: scheduled workflows are disabled after 60 days without activity](https://docs.github.com/en/actions/managing-workflow-runs-and-deployments/managing-workflow-runs/disabling-and-enabling-a-workflow)
