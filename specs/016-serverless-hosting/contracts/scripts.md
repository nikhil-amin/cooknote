# Owner-run commands and settings

Every command supports `--dry-run`, asks before spending money, is safe to run twice, and is tested only
against pretend programs.

| Command | Does |
|---|---|
| `./setup.sh` | Creates what's missing: ECR, the roles, SSM secrets, both functions, the schedule, the SNS topic, the budget, the Amplify app and its rewrite, bucket rules and GitHub settings. Keeps function logs for 30 days and the newest 5 images in ECR. Asks for the Neon connection string, Neon key and AI key without showing them |
| `./setup.sh --switch-domain` | Points the site's address at the new site (below) |
| `./build-image.sh` | Builds the backend image with its Java start-up cache. Used by the Deploy workflow; needs only Docker |
| `./import.sh` | Imports the old data. Written after the new site is live, once the method is agreed (research.md, R11) |
| `./remove-lightsail.sh` | Removes the server, its address, its snapshots and the old app user, after typing `cooknote` |
| `./status.sh` | Shows resources, whether Neon is asleep, allowance used, newest backup and cost this month |
| `./access.sh` | Gives a helper viewer or operator access; pauses or resumes the API |
| `./teardown.sh` | Asks about each part; database, backups and photos need their name typed. It empties Neon; the owner deletes the Neon project by hand |

## `setup.sh`, first run in order

1. Create ECR, the roles, the SSM secrets, the bucket rules, the SNS topic, the budget and the Amplify app, and save
   the GitHub variables.
2. Start the Deploy workflow and wait. With no functions yet, it only pushes the image.
3. Create both functions from that image, publish the first `api` version, and add the `live` alias, its public URL,
   the Amplify rewrite and the daily schedule. The photo sweep stays off.
4. Start the Deploy workflow again and wait. This is a full release: migrate, check, move `live`, upload the screens.

A later run skips what exists and continues where an earlier one stopped. Without the GitHub CLI, the script says
which workflow to start by hand.

## `setup.sh --switch-domain`, in order

1. Check that the new site answers on its test address and its certificate is ready. Otherwise stop.
2. Ask, then stop the old app on the server. Its database keeps running and nothing is deleted.
3. Switch DNS and wait for the new site.

To go back, point DNS at the server's address again and start the old app. The script prints both commands.

## Importing the old data

The method is agreed in T077. Whatever it is, it must:

1. check that the old database and Neon can be reached, ask, then pause `api`, `tasks` and the daily schedule;
2. store two dumps in `backups/`: the old database (the final Lightsail dump) and Neon as it is now;
3. empty Neon, restore the old data, and compare every table's row count and checksum before newer migrations run;
4. check that both files of every photo in the database exist in the bucket;
5. on a full match: resume `tasks`, run `migrate`, turn on the photo sweep, then resume `api` and the schedule;
6. otherwise: put back the Neon dump from step 2, resume everything, leave the photo sweep off, and say what differed.

## `remove-lightsail.sh`

Refuses unless the import record says that every table matched, a final dump is in `backups/`, and the new
site answers. It keeps the photo bucket.

## Helper levels

| Level | May | May not |
|---|---|---|
| viewer | See functions, logs, schedule and Amplify status | Read secrets, photos, backups or the Amplify rewrite; change anything |
| operator | All of that, and pause or resume the API | Delete, change access, read secrets, photos, backups or the Amplify rewrite |

## GitHub

Variables: `AWS_DEPLOY_ROLE`, `AWS_REGION`, `AMPLIFY_APP_ID`, `APP_DOMAIN`. No secrets. The old `DEPLOY_*`
settings are removed with Lightsail.
