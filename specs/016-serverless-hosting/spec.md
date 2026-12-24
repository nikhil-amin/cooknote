# Feature Specification: Pay-per-use hosting for CookNote

**Feature Branch**: `016-serverless-hosting`

**Created**: 2026-12-19

**Status**: Draft

**Input**: User description: "Move CookNote's production hosting from the single always-on AWS
Lightsail server (decision 0020, feature 015) to pay-per-use hosting, to cut the monthly running cost
(today about $12/month, almost all the server). Owner decisions so far: the frontend is hosted on AWS
Amplify Hosting; the backend runs serverless on AWS Lambda. Goals: same features, same data and same
security for users; all existing data moved without loss; idle cost close to zero and normal
hobby-scale cost clearly below today's; nothing starts running up cost unnoticed. Open questions: which
database, what a visitor sees when the site wakes after a quiet spell, and whether the Lightsail setup
stays available as a fallback until the move is confirmed."

The decisions this feature needed were accepted on 2026-12-23: 0026 (hosting, replaces 0020), 0027 (starting
analyses, amends 0007), 0028 (photo uploads, amends 0021), an amended 0022, product rule 9 and constitution
principle VII.

## Clarifications

### Session 2026-12-23

- Q: Which database? → A: Neon, a PostgreSQL service outside AWS that sleeps when idle, on its free
  plan. Product rule 9 changes to allow it.
- Q: What does a visitor see while the site wakes up? → A: A "CookNote is waking up" screen that
  carries on by itself.
- Q: What stays available for going back to Lightsail? → A: Nothing. The owner is leaving Lightsail
  permanently; its setup is removed at the end (see the next session).
- Corrected at planning: decision 0022 no longer includes automatic rollback or scheduled monitoring, so
  this feature doesn't bring them back. A version that fails its check never goes live, and a failed
  backup emails the owner.

### Session 2026-12-23, after the tasks were written

- Q: Must the live site keep running until its data has moved? → A: No. There are no users at the moment,
  so everything changes over at once.
- Q: When is the old data imported? → A: After the new site is live on Neon. How it is imported is settled
  then. Lightsail is removed completely only after the import is checked.
- Q: How fast must pages open when the site is awake? → A: Within 2 seconds for 95% of visits.
- Q: When is "the live move" done? → A: When the site's address is switched. After that, Lightsail only holds the
  old data until the import has matched.

## User Scenarios & Testing *(mandatory)*

The people involved are the **owner** (runs the setup, pays the bill), **cooks** (the app's users on
the live site) and **helpers** (people the owner gives limited access to the cloud account).

### User Story 1 - Cooks keep using CookNote exactly as before (Priority: P1)

After the move, a cook opens the usual address and does everything they could before: sign in, add a
recipe with a photo, wait for the analysis, edit, publish, browse Explore, save other cooks' recipes,
change their password and delete their account. Their recipes, photos and saved recipes are all there,
and the rules that protect them (private by default, photo privacy, sign-in limits, AI limits) still
hold.

**Why this priority**: Saving money is worthless if the site breaks or loses anyone's data.

**Independent Test**: Run the full end-to-end suite locally and in CI with the simulated AI provider. Then the
owner checks the new hosting by hand on its test address and, after the import, checks the live site against
the accounts, recipe counts and photos of the old one.

**Acceptance Scenarios**:

1. **Given** a cook with recipes, photos and saved recipes before the move, **When** they visit after
   the move, **Then** all of them are there unchanged, links to recipes and profiles still work, and a
   cook whose session has not expired stays signed in.
2. **Given** a signed-in cook, **When** they add a recipe with a 5 MB photo, **Then** it is accepted,
   analysed and saved as private exactly as before.
3. **Given** a private recipe, **When** anyone other than its owner asks for it or its photo,
   **Then** they are refused, as before.
4. **Given** someone repeatedly fails to sign in, **When** the limit is reached, **Then** they are
   held back by their own address only; other visitors are not affected.
5. **Given** the analysis of a recipe is interrupted part-way (a crash or a time-out), **When** the
   recovery time passes, **Then** the analysis is retried or marked failed under the same rules as
   today, and the cook's text is never lost.

---

### User Story 2 - The owner pays close to nothing while the site is quiet (Priority: P1)

The owner leaves the site up all the time. On days nobody uses it, almost nothing is billed; on
ordinary hobby-scale days the month still costs clearly less than today. If something starts costing
more than expected, the owner hears about it before the month is over.

**Why this priority**: It is the reason for the feature.

**Independent Test**: For a week after the move, compare the cloud bill for quiet days and busy days
against the targets in Success Criteria; trigger the cost alert once with a deliberately low threshold
to see it arrive.

**Acceptance Scenarios**:

1. **Given** nobody has used the site for a day, **When** the owner looks at that day's cost, **Then**
   only storage-type charges appear: nothing that runs or is paid by the hour.
2. **Given** the site's own scheduled work (clean-ups, backups, health checks), **When** nobody uses
   the site, **Then** that work does not keep billed-by-time parts awake for more than a few minutes a
   day in total.
3. **Given** the month's cost passes the owner's alert level, **When** that happens, **Then** the owner
   is told (an email to the account owner), without anything being switched off automatically.
4. **Given** the owner runs the status command, **When** it finishes, **Then** it shows what exists,
   whether the database is paused or awake, and roughly what this month has cost so far.

---

### User Story 3 - The first visitor after a quiet spell gets a clear answer (Priority: P2)

After hours without visitors, parts of the site may need time to wake up. The first visitor is not
shown an error or a blank page: they see what is happening, and the page carries on by itself once
the site is ready.

**Why this priority**: A pay-per-use site is only acceptable if waking up looks deliberate, not
broken. It is P2 because it affects only the first visitor after a quiet spell.

**Independent Test**: In the end-to-end suite, make the backend answer slowly for its first requests
and check what the visitor sees; once on the live site, visit after a long idle spell and time it.

**Acceptance Scenarios**:

1. **Given** the site has been idle long enough to pause, **When** a visitor opens any page, **Then**
   if the page takes
   more than a few seconds they see a "CookNote is waking up" screen, not an error or a blank page.
2. **Given** the site is waking, **When** it becomes ready, **Then** the visitor's page loads without
   them reloading, and anything they were submitting is not lost or sent twice.

---

### User Story 4 - The owner moves to the new hosting at once and leaves Lightsail (Priority: P2)

The owner first creates the new, empty database themselves. They then set up the new hosting from their own
computer and point the site's address at it in one go. The old site stops, but its server and data stay
as they are. Once the new site works, the owner imports the old data and checks it. Only then are the
Lightsail server, its address and its snapshots removed for good.

**Why this priority**: The move happens once. There are no users now, so a gap is fine, but the old data
must not be lost.

**Independent Test**: In the script test suite, against pretend cloud, DNS and GitHub programs: a dry
run changes nothing; a real run creates everything once; a second run creates nothing new; an import that
doesn't match is reported and undone. Then, once, the owner runs it for real.

**Acceptance Scenarios**:

1. **Given** the current site on Lightsail, **When** the owner runs the setup as a dry run, **Then** it
   lists every resource it would create, with expected monthly costs, and changes nothing.
2. **Given** the new site works on its test address, **When** the owner switches the address, **Then** the
   usual address shows the new site, and the old server and its data are left untouched.
3. **Given** the new site is live, **When** the owner imports the old data and it doesn't match the original,
   **Then** the import is undone and the old server stays, so it can be tried again.
4. **Given** the import matched and the owner confirms, **When** they remove Lightsail, **Then** the
   server, its address and its snapshots are gone, and a final backup of the old database is kept for 30 days.
5. **Given** the new database is missing or can't be reached, **When** the owner runs the setup, **Then**
   it stops with a clear message.

---

### User Story 5 - The owner keeps deploying, backing up and checking the site as today (Priority: P3)

Changes merged to `master` still reach the live site automatically after the checks pass, and a
version that fails its check never replaces the working one. Database backups still happen
every day and are kept for 30 days, deleted or replaced photos are still kept hidden for 30 days, the
owner still has a written way to restore either, and the owner is
emailed when a backup fails. Helpers keep the same two levels of access (look only;
look and restart).

**Why this priority**: These already exist; the move must not lose them, but they matter only after
the site runs on the new hosting.

**Independent Test**: In the script and CI test suites: a deployment whose new version fails its
health check never goes live; a failed backup emails the owner; the access script creates both helper levels against the pretend cloud.

**Acceptance Scenarios**:

1. **Given** a merge to `master` whose checks pass, **When** the deployment runs, **Then** the new
   version is live within 15 minutes, or the previous version stays live and the run is marked failed.
2. **Given** the daily backup fails, **When** its repeats fail too, **Then** the owner gets an email.
3. **Given** a database backup from any of the last 30 days, **When** the owner follows the written
   restore steps, **Then** the site comes back with that day's data.

### Edge Cases

- A cook submits a recipe and the site goes quiet before the analysis starts: the analysis still runs,
  and is not left waiting until the next visitor arrives, except in the rare case described in FR-006.
- Two analyses of the same recipe are started at once (for example a retry arrives while a slow first
  attempt is still running): only one result is saved, as today.
- A photo upload is interrupted half-way: no half-written photo is left in storage for good; the
  clean-up removes it as today.
- The AI provider is slow: an analysis that runs past the configured time-out is recorded as a
  time-out, exactly as today, even though the hosting has its own time limits.
- Many visitors arrive at once (for example a shared link): the site keeps answering, and the AI limits
  and monthly budget still cap what is spent on AI.
- The address switch-over is slow to reach some visitors: the old site is stopped, so nothing can be saved
  to the copy being left behind.
- Something is added on the new site before the import: the import replaces it. The owner is told this first.
- The database's free monthly allowance runs out: the site can't work until the next month or until
  the owner upgrades. The owner is warned well before this, and visitors see a clear message.
- The cost alert fires while the owner is away: nothing is switched off automatically; the owner
  decides.

## Requirements *(mandatory)*

### Functional Requirements

**Same app, same rules**

- **FR-001**: Every feature in `docs/product.md` MUST work on the new hosting as it does today, and
  every rule under "Rules that must always hold" MUST still hold.
- **FR-002**: Sign-in MUST keep using server-side sessions with secure, HttpOnly, SameSite cookies and
  CSRF protection; the screens and the API MUST stay on the same site address so these cookies keep
  working.
- **FR-003**: Photos up to 5 MB MUST still be accepted, checked by content, stored as today and served
  only through the app's own permission checks.
- **FR-004**: Limits that depend on the visitor's address (the sign-in limits) MUST use
  the visitor's real address, which MUST NOT be forgeable by the visitor.
- **FR-005**: Recipe analysis MUST keep its current rules: the cook's text saved before analysis, job
  state kept in the database with the same states, one result per attempt, crash recovery, retry rules,
  time-outs, the monthly budget and the daily per-user limits.
- **FR-006**: An analysis MUST start within 60 seconds of the recipe being submitted, including when
  the site was idle, and MUST NOT depend on another visitor arriving. If the request to start it fails, the
  entry MUST stay waiting and start when its owner next looks at it or in the next daily task, whichever is
  first.
- **FR-007**: The app MUST still run and be tested entirely on the developer's own computer without any
  cloud service, with the same commands as today.

**Cost**

- **FR-008**: While nobody uses the site, nothing billed by running time MUST stay awake for more than
  a few minutes a day in total, including the site's own scheduled work and health checks. A page left open
  without activity MUST stop calling the backend within 5 minutes.
- **FR-009**: The setup MUST create a monthly cost alert that emails the cloud account's owner when
  the month's cost passes a level the owner chooses (default US$5), and MUST NOT switch anything off by
  itself.
- **FR-010**: The status command MUST show what exists, whether the database is paused or awake, and
  roughly what this month has cost so far, and MUST change nothing.

**Waking up**

- **FR-011**: When the site has to wake up, a visitor MUST see a "CookNote is waking up"
  screen if it takes more than a few seconds, and their page MUST continue on its own when the site is ready.
- **FR-012**: A request that changes something while the site is waking (for example a save) MUST be sent
  only once. If no answer arrives, the visitor MUST be told that it may not have been saved, and their text
  MUST be kept.

**Moving the live site**

- **FR-013**: After the new site is live, all accounts, recipes, photos, saved recipes, analysis history,
  usage records and sessions MUST be imported from the old database, and the import MUST be checked against
  the original by counting and comparing each. The old site MUST stop accepting changes before the address
  is switched.
- **FR-014**: The new site MUST be paused during the import. If the import doesn't match, the new database MUST be
  put back as it was before the import, and the old server and its data MUST be kept.
- **FR-015**: The Lightsail server, its address and its snapshots MUST be removed as the last step, only
  after the import has matched, the new site answers, a final backup is stored outside both the server and
  the new database, and the owner confirms. The photo bucket MUST be kept.
- **FR-016**: Until the import has matched, nothing on the new hosting may remove photos that it doesn't
  recognise, because the photo bucket is shared with the old site.

**Operating the site**

- **FR-017**: All setup, switch, import, removal, status, access and teardown commands MUST show what they would do
  without changing anything first, MUST ask before anything that costs money, MUST be safe to run
  twice, and MUST be tested only against the pretend programs in `deploy/test/`; only the owner runs
  them against the real cloud account.
- **FR-018**: Automatic deployment after the checks pass on `master` MUST continue. A new
  version MUST be checked before it goes live; if the check fails, the previous version stays live.
- **FR-019**: Database backups MUST be taken every day and kept for 30 days; deleted or replaced photos
  MUST be kept hidden for 30 days; both MUST have written restore steps.
- **FR-020**: The owner MUST be emailed when a daily backup fails, and the status command MUST show the
  newest backup's age. There is no scheduled check that the site answers (decision 0022).
- **FR-021**: The helper access levels ("viewer" and "operator") MUST keep their meaning on the new
  hosting; neither may read photos or backups, delete the site or change access.
- **FR-022**: Removing everything MUST remain possible with one command that asks about each thing
  holding data (database, backups, photos) before deleting it.
- **FR-023**: No secret (AI key, database password, session key) MUST be stored in the repository, in
  logs or on the owner's computer after setup; secrets, including the new database's connection
  details, are typed in without being shown and kept only in the cloud account.
- **FR-024**: The deployment guide, `docs/architecture.md` and the other docs MUST describe the new
  hosting. The Lightsail scripts and guide MUST be removed once the import is confirmed.
- **FR-025**: The owner MUST be warned by email before the database's free monthly allowance (running
  time and storage) is used up, at 80% or earlier, and the status command MUST show how much is used.

### Key Entities

- **Hosting resources**: everything the setup creates in the cloud account (the screens' hosting, the
  backend, the database, the photo bucket, the app's limited permissions, schedules, the cost alert),
  each tagged as CookNote's.
- **Import record**: what the import copied and the counts it checked (accounts, recipes, photos, saved
  recipes, analysis attempts, usage records, sessions), kept so the owner can see that it succeeded.
- **Backup**: a daily copy of the database, kept 30 days, restorable by the owner.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A day with no visitors costs no more than US$0.15.
- **SC-002**: A month of hobby-scale use (up to about 50 visits and 20 analysed recipes a day) costs no
  more than US$6, compared with about US$12 today.
- **SC-003**: After the import, 100% of accounts, recipes, photos, saved recipes and analysis history
  from the old site are present and unchanged.
- **SC-004**: When the site is awake, pages show their content within 2 seconds for 95% of visits.
- **SC-005**: The first visitor after a quiet spell has a usable page within 45 seconds and sees no
  error.
- **SC-006**: The old data is safe on the old server until the import has matched, and the new site has no
  unplanned downtime in its first month.
- **SC-007**: The full automated test suites (backend, frontend, end-to-end with the simulated AI
  provider, and the deployment script tests) pass, and none of them reaches a live cloud service or
  AI provider.

## Assumptions

- The site's address stays `https://cooknote.nikhilamin.com`, and its DNS stays in Cloudflare.
- The owner creates the database account and the empty database; the scripts don't create either.
- The database's free plan is enough for hobby-scale use; planning confirms this against the real
  size of the data and the provider's current limits.
- Daily backups don't rely on the database provider: they are stored in CookNote's own bucket.
- After Lightsail is removed there is no old site to return to; recovery is by restoring a backup.
- Hobby-scale use as in SC-002 is the expected traffic; nothing here is built for heavy traffic.
- There are no users at the moment, so downtime and an empty site between the switch and the import are
  acceptable, and no notice is needed.
- Signed-in sessions come with the import; a session made on the new site before it ends. Sessions idle for
  over 24 hours will have expired by then, so those cooks sign in again.
- The cost alert is an email to the cloud account's owner from the cloud provider's own billing alerts;
  it is not a notification to cooks (notifications to cooks stay out of the MVP).
- Developer machines and CI keep the current local setup (Docker for the database); only production
  hosting changes.
- The owner creates or changes anything in the real cloud account, DNS and GitHub settings; assistants
  only run the scripts against the pretend programs.
