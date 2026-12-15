# Feature Specification: Deploy CookNote to AWS

**Feature Branch**: `015-aws-deployment`

**Created**: 2026-12-15

**Status**: Draft

**Input**: User description: "Deploy CookNote to AWS, reusing the approach and scripts of the owner's
FoodExploria repository: scripted infrastructure (one server, a storage bucket, the app's own
limited user, DNS, GitHub deploy settings, nightly backups, pause and teardown, limited access for
others), photos in a private bucket served through the app's own permission checks, production
settings with the AI key and first admin set up safely, production images and stack with HTTPS,
CI on every pull request and automatic deployment after the checks pass on master, and the guide
and docs to go with it. Running the real setup, creating the AWS project and switching on a live AI
provider stay with the owner."

Decisions this feature implements: 0020 (own server), 0021 (photos in a bucket), 0022 (CI and
automatic deployment), 0023 (license, already done on this branch).

## Clarifications

### Session 2026-12-15

- Q: When a deployment's new version doesn't become healthy, what should happen to the live site? → A: The previous working version is restarted automatically, then the run is marked failed.
- Q: If the live site goes down or a nightly backup fails, how should the owner find out? → A: A scheduled GitHub check every hour (not every 30 minutes, so a private repository stays within the free Actions minutes) that the site answers and the newest backup is under 26 hours old; a failure reaches the owner through GitHub's usual failed-workflow email. No extra cost and no new service.
- Q: Should photos that are deleted or overwritten in storage be recoverable for a while? → A: Yes. Deleted or replaced photos stay hidden in the private bucket for 30 days, then are removed for good.

## User Scenarios & Testing *(mandatory)*

The people involved are the **owner** (runs the setup, pays the bill), **cooks** (the app's users,
on the live site), **helpers** (people the owner gives limited access to the cloud account) and
**contributors** (anyone opening a pull request, including the owner).

### User Story 1 - The owner brings CookNote online with one command (Priority: P1)

From their own computer, signed in to CookNote's cloud project, the owner runs one setup command.
It first shows what it would do without changing anything; run for real, it creates whatever is
missing (storage, the app's limited user, the server with its address and firewall, the DNS record
and the GitHub deploy settings), prepares the server, writes the production settings, asks for the
AI provider key without showing it, and starts the first deployment. The owner then opens
`https://cooknote.nikhilamin.com` and uses CookNote as they do locally.

**Why this priority**: It is the feature. Without it nothing is online.

**Independent Test**: In the script test suite, against a pretend cloud account, pretend server and
pretend GitHub: a dry run changes nothing; a real run creates every resource once; a second run
creates nothing new. Then, once, the owner runs it for real and the site answers over HTTPS.

**Acceptance Scenarios**:

1. **Given** an empty cloud project, **When** the owner runs the setup as a dry run, **Then** it lists
   every resource it would create and the monthly price of the server, and changes nothing.
2. **Given** an empty cloud project, **When** the owner runs the setup and agrees to the billed
   server, **Then** every resource exists, the server is ready, and the first deployment starts.
3. **Given** a complete setup, **When** the owner runs the setup again, **Then** nothing is created
   or replaced, and existing settings, data and keys are left as they are.
4. **Given** the setup is writing the production settings, **When** it asks for the AI provider key,
   **Then** the typed key is not shown, is sent only to the server, and is not saved on the owner's
   computer, in the repository or in any log. Leaving it empty keeps AI analysis switched off.
5. **Given** the first deployment has finished, **When** anyone opens the site over plain HTTP,
   **Then** they are redirected to HTTPS with a valid certificate.
6. **Given** a fresh production database, **When** the app starts for the first time, **Then** the
   first admin account exists, its password was made on the server and shown once to the owner in
   their terminal, and later starts do not create or change admin accounts.

---

### User Story 2 - Every merge to master reaches the live site after the checks pass (Priority: P1)

A contributor opens a pull request; the full set of checks runs on it. When the change is merged
and the same checks pass on master, the new version is built and deployed to the server, and the
deployment is only reported as successful once the live site answers over HTTPS.

**Why this priority**: Without it every change needs a manual deployment, and broken changes could
reach the site.

**Independent Test**: Open a pull request and see the checks run; merge it and see the deployment
run after the checks pass, ending with the site's health check.

**Acceptance Scenarios**:

1. **Given** a pull request, **When** it is opened or updated, **Then** the backend tests and format
   check, the frontend tests, lint, format check and build, the end-to-end tests with the simulated
   AI provider, and the deployment script tests all run, and a failure in any of them fails the
   check.
2. **Given** a merge to master, **When** the checks pass, **Then** a deployment starts; **When** they
   fail, **Then** no deployment starts.
3. **Given** a deployment, **When** the new version does not become healthy, **Then** the previous
   working version is started again automatically, the site answers again, and the deployment is
   reported as failed.
4. **Given** the deploy settings are not yet in GitHub, **When** master changes, **Then** the checks
   run and the deployment is skipped without failing.
5. **Given** any check or deployment, **When** it runs, **Then** no live AI service is called.
6. **Given** the site is running, **When** it stops answering or the newest backup is more than 26
   hours old, **Then** within an hour a scheduled check fails and GitHub emails the owner.

---

### User Story 3 - Photos stay private on the live site (Priority: P1)

A cook adds a photo to a private recipe on the live site. Only they can see it. When they make the
recipe public, everyone can see the photo; when they make it private again, others lose access at
once. Deleting the recipe or the account removes the photo from storage.

**Why this priority**: Product rule 8 (nobody but the owner sees a private recipe) must hold on the
live site exactly as it does locally. A public bucket, as FoodExploria uses, would break it.

**Independent Test**: With the app's automated tests running against a pretend storage service:
upload, view as owner, view as another user and signed out, change visibility, delete, and check
what the storage holds after each step.

**Acceptance Scenarios**:

1. **Given** a private recipe with a photo, **When** anyone other than its owner asks for the photo,
   directly from storage or through the app, **Then** they get nothing.
2. **Given** a public recipe with a photo, **When** anyone asks for it through the app, **Then** they
   get it, cached by browsers for at most 5 minutes; a private photo is never cached.
3. **Given** a recipe with a photo, **When** the recipe or its owner's account is deleted, **Then**
   the photo is removed from storage after the deletion is committed: the app can no longer serve
   it, and its hidden earlier copy is removed for good after 30 days, the same time database
   backups are kept.
4. **Given** local development and the automated tests, **When** photos are stored, **Then** they go
   to the local disk as today, with no cloud account needed.

---

### User Story 4 - The owner can see, pause, restore and remove the setup (Priority: P2)

The owner checks what exists and roughly what it costs each month. To save money they pause the
site: the server is saved as a snapshot and removed, so it stops being billed. Running the setup
again brings it back with all its data at a new address that the DNS record and GitHub settings
follow. To end it for good, the owner removes everything, confirming each piece of data by typing
its name.

**Why this priority**: Keeps the monthly bill under the owner's control, but the site works without
it.

**Independent Test**: In the script test suite: status changes nothing; pause leaves a snapshot and
no server; setup restores from the newest snapshot; full removal deletes only what was typed.

**Acceptance Scenarios**:

1. **Given** a running site, **When** the owner asks for the status, **Then** they see each
   resource, its state and an approximate monthly cost, and nothing changes.
2. **Given** a running site, **When** the owner pauses it, **Then** a snapshot exists, the server
   and its address are gone, and the bucket is untouched.
3. **Given** a paused site, **When** the owner runs the setup, **Then** the server comes back from
   the newest snapshot with its data, and the DNS record and deploy settings point at its new
   address.
4. **Given** a full removal, **When** the owner does not type a resource's exact name, **Then** that
   resource is kept.

---

### User Story 5 - The owner gives a helper limited access (Priority: P3)

The owner gives a helper read-only access, or access to restart and snapshot the server, and can
change or remove it later. A helper never gets access to database backups, billing, or private
recipe photos.

**Why this priority**: Useful when someone else helps run the site, but not needed to launch.

**Independent Test**: In the script test suite: granting, changing and revoking access touches only
that helper's own user, and the permissions match the table in the guide.

**Acceptance Scenarios**:

1. **Given** a helper with viewer access, **When** they use their key, **Then** they can see the
   server's state but change nothing and read no stored photos or backups.
2. **Given** a helper with operator access, **When** they use their key, **Then** they can start,
   stop, restart and snapshot the server, and nothing more.
3. **Given** a helper's access is revoked, **When** they use their key, **Then** it no longer works.

---

### Edge Cases

- The bucket name is already taken by another cloud account: setup stops and says to pick another
  name in the settings file.
- The owner is signed in to a different cloud account than the expected one: every script stops
  before changing anything.
- The app's limited user already has the maximum number of access keys: setup stops and explains
  how to remove the unused one; it never deletes a key on its own.
- Writing the production settings fails half-way: the new access key is deleted again and no
  partial settings file is left on the server.
- The server was just created and is not yet answering: setup waits and retries before giving up
  with a clear message.
- The DNS token is not set: setup prints the record to add by hand and carries on.
- The GitHub CLI is not signed in: setup prints the settings to add by hand and saves the deploy key
  to a private file outside the repository.
- A first deployment finishes before the HTTPS certificate is issued: the health check retries for
  about two minutes before failing.
- The storage service is briefly unavailable when a cook uploads a photo: the upload fails with the
  existing "try again" message and no half-saved recipe or orphan file is left.
- A photo upload is committed but its storage write is lost: the existing orphan sweep handles
  storage objects the same way it handles files on disk.
- A release whose database change the previous version can't work with: not allowed; database
  changes are made so the previous version keeps working (FR-020a).
- The very first deployment fails: there is no previous version to go back to, so the run fails and
  the site stays down until a fixed version is deployed.
- The repository is public (the owner plans this) and has no commits for 60 days: GitHub switches
  off the hourly check. The guide says how to notice this and switch it back on. Pull requests from
  forks run the checks without any secrets, and deployment only ever runs from master.
- The server's disk or memory runs low: containers have memory limits and the server has swap, so
  the app slows down rather than stopping.

## Requirements *(mandatory)*

### Functional Requirements

**Setup and running costs**

- **FR-001**: The deployment scripts MUST be adapted from FoodExploria's `deploy/` folder, keeping
  its commands, flags and behaviour, with every name (bucket, server, address, user, policy, domain,
  repository, Region) taken from settings whose defaults are CookNote's: `cooknote` server and tag,
  bucket `cooknote-nikhil`, Region Sydney, address `cooknote.nikhilamin.com`, repository
  `nikhil-amin/cooknote`.
- **FR-002**: One setup command MUST create or check, in order: the bucket, the app's limited user,
  the server (showing its monthly price and asking first), its firewall (ports 22, 80 and 443 only),
  its fixed address, the DNS record, the GitHub deploy settings, and the server preparation.
- **FR-003**: Every script MUST support a dry run that changes nothing, MUST be safe to run again,
  and MUST ask before anything that is billed or deletes data; deleting data MUST need the resource's
  name typed, which a "yes to everything" flag does not skip.
- **FR-004**: Every script MUST stop before changing anything if it is signed in to a cloud account
  other than the expected one, when an expected account is set.
- **FR-005**: The owner MUST be able to see the current setup and its approximate monthly cost,
  pause it (snapshot, then remove the server and its address), bring it back from the newest or a
  chosen snapshot, or remove everything.
- **FR-006**: The owner MUST be able to grant, change, list and revoke viewer and operator access
  for helpers. Neither level may read stored photos, read backups, change access or see billing.

**Server and production settings**

- **FR-007**: Server preparation MUST install the container runtime, add swap, turn on automatic
  security updates, write the production settings file, install the deploy key and schedule the
  nightly backup, skipping each step that is already done.
- **FR-008**: The production settings file MUST be readable only by the server's user and MUST hold
  a new random database password made on the server and a new access key for the app's user, sent
  straight to the server. Neither may be shown, saved on the owner's computer, or committed.
- **FR-009**: Setup MUST ask the owner for the AI provider settings (provider, model and key), with
  the key typed hidden and sent only to the server. Leaving them empty MUST leave AI analysis off, as
  it is locally; the owner can add them later by running the setup step again.
- **FR-010**: On a fresh database the first admin MUST be created once, with a password made on the
  server and shown only in the owner's terminal, and the one-time bootstrap MUST then be switched
  off so later starts do not create or change admin accounts.
- **FR-011**: Production MUST use secure session cookies and HTTPS only, with plain HTTP redirected
  and certificates obtained and renewed automatically.
- **FR-012**: The database MUST be backed up every night to the private bucket; backups MUST be
  deleted after 30 days, and the last 7 MUST also be kept on the server.

**Photos**

- **FR-013**: In production, photos MUST be stored in the bucket; in development and the automated
  tests they MUST stay on the local disk. The choice MUST be a setting.
- **FR-014**: The bucket MUST be fully private: no object is readable without credentials, and the
  app's user may only read, write and delete photos and write backups.
- **FR-015**: Photos MUST be served only through the app's existing photo address, with the same
  permission checks and cache headers as today (public: browser-cached at most 5 minutes; private:
  never cached).
- **FR-016**: Deleting a recipe or account, or replacing or removing a photo, MUST remove the stored
  photo after the change is committed, and the orphan sweep MUST work for the bucket as it does for
  the disk.
- **FR-016a**: The bucket MUST keep deleted or replaced photos as hidden earlier copies for 30 days
  and then remove them for good. Earlier copies are never served by the app and are readable only
  by the owner's own account, not by the app's user or helpers. The guide MUST explain how the owner
  restores a photo within those 30 days.

**Build, checks and deployment**

- **FR-017**: The app MUST be packaged as a backend image and a frontend image that run with the
  production stack on a 2 GB server; the backend image MUST include the native image library that
  photo conversion needs.
- **FR-018**: Every pull request and every change to master MUST run the backend tests with the
  format check, the frontend tests, lint, format check and build, the end-to-end tests with the
  simulated AI provider, and the deployment script tests.
- **FR-019**: After the checks pass on master, and only then, the images MUST be built, published to
  the repository's container registry, and deployed to the server; the deployment MUST also be
  startable by hand. Two deployments MUST never run at once.
- **FR-020**: A deployment MUST succeed only when the live site answers its existing status address
  over HTTPS, and it MUST be skipped, not failed, while the deploy settings are missing.
- **FR-020a**: When a deployment's new version does not become healthy, the deployment MUST restart
  the last version that was healthy on the server, check that it answers, and then report the run
  as failed. Database changes MUST stay readable by the previous version, so a rollback never needs
  a database restore.
- **FR-021**: No check, test or deployment may call a live AI service or a real cloud account; the
  deployment script tests MUST use a pretend cloud, server and GitHub.

- **FR-021a**: A scheduled check MUST run every hour, and on demand, and fail when the site does not
  answer its status address over HTTPS or the newest database backup on the server is more than 26
  hours old. It MUST use only the existing deploy settings (no new secret, service or cost) and be
  skipped, not failed, while those settings are missing or the site is paused.

**Documentation**

- **FR-022**: A deployment guide in the `deploy/` folder MUST explain, for a beginner on Windows:
  what to install, how to sign in, the dry run and the setup, pausing and removing, giving access,
  everyday server commands and restoring a backup.
- **FR-023**: `docs/architecture.md` (layout and decisions, with 0021 updated to a private bucket
  served through the app), `README.md`, `CLAUDE.md` commands, `docs/testing.md` and the example
  settings MUST be updated in the same change.

### Key Entities

- **Settings file**: the names the scripts use (bucket, server, address, Region, repository,
  expected account). Holds nothing secret; an optional local copy is never committed.
- **Production settings**: on the server only; database password, the app's access key, AI provider
  settings, bootstrap settings, domain and email for certificate notices.
- **Bucket**: private; one area for photos (written by the app; deleted or replaced photos kept as
  hidden earlier copies for 30 days) and one for database backups (expire after 30 days).
- **App's user**: the limited identity the app and backups use; one active access key.
- **Helper**: a person with viewer or operator access and their own key.
- **Snapshot**: a saved copy of the server made when pausing, used to bring it back.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Starting from an empty cloud project, the owner has the site live over HTTPS in under
  30 minutes, typing no more than three commands after signing in.
- **SC-002**: A second setup run on a complete setup creates, replaces or deletes nothing (checked by
  the script tests).
- **SC-003**: 100% of attempts by anyone but the owner to read a private recipe's photo, through the
  app or directly from storage, fail.
- **SC-004**: A change merged to master is live within 20 minutes when the checks pass, and never
  when they fail.
- **SC-005**: Pausing brings the monthly cost to under $3; bringing it back restores every recipe,
  account and photo that existed when it was paused.
- **SC-006**: No secret (database password, access key, AI key, admin password, deploy key) appears
  in the repository, in check or deployment logs, or in the output of any script except the one-time
  admin password in the owner's own terminal.
- **SC-007**: The running site costs about $12 a month plus a few cents of storage, with the AI spend
  still capped by the existing monthly budget.
- **SC-008**: The owner learns of a site outage or a missed backup within 1 hour of the check
  failing, and all checks together stay within the free monthly allowance for a private repository.

## Assumptions

- The owner creates the `cooknote` project in AWS Settings (console only), turns on MFA, and runs the
  scripts from WSL with the AWS CLI, `jq` and a signed-in GitHub CLI. CloudShell also works, with the
  GitHub steps printed instead of done.
- The domain `nikhilamin.com` is in Cloudflare, as for FoodExploria; with a DNS token set, the record
  is created by the script.
- The production database starts empty; local development data is not copied to the live site.
- Running the real setup, creating the AWS project, switching on a live AI provider and running the
  accuracy evaluation stay with the owner (CLAUDE.md rules).
- FoodExploria's public-photo design is deliberately not copied: CookNote's bucket is fully private.
- The existing `/api/v1/status` address is the health check, so no monitoring library is added.
- The repository on GitHub is `nikhil-amin/cooknote`, with `master` its only long-lived branch. It
  is private today and the owner plans to make it public; everything here works either way, and
  nothing secret is ever committed.
- One 2 GB server is enough for the expected number of cooks; scaling beyond it is out of scope.
