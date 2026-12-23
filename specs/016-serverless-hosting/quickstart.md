# Quickstart: checking that it works

Contracts: [api](contracts/api.md), [tasks](contracts/tasks.md), [scripts](contracts/scripts.md).

## 1. Proof in AWS (owner, before other work)

With the throwaway stack from the first task, record the answers to R1 and R2 in
[research.md](research.md). **Pass**: cookies, headers and bodies survive the rewrite, and the first answer
after 15 idle minutes takes under 20 s. Then delete the stack.

## 2. On a developer's computer (no cloud)

| Command | Folder | Expected |
|---|---|---|
| `.\mvnw verify` | `backend/` | All pass, including two app copies sharing the sign-in limit, upload tickets, tasks and recovery |
| `npm test`, `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` | All pass, including the waking-up screen |
| `bash deploy/test/run-tests.sh` | root | All pass, including a failed release that never goes live |
| `docker compose up --build` | root | The app works at <http://localhost:8081> with a 5 MB photo |

CI also runs the end-to-end suite, with a scenario where the backend is slow to wake.

## 3. Switch at once (owner)

1. Merge, run `./setup.sh --dry-run`, then `./setup.sh`, and let the Deploy workflow finish.
   **Pass**: the full release takes under 15 minutes.
2. On the Amplify test address: register, add a recipe with a 5 MB photo, publish.
3. Leave it for 15 minutes, open it again and time it. **Pass**: under 45 s, no error.
4. With the site awake, open Explore, a recipe and My recipes 20 times in all. **Pass**: at least 19 show their
   content within 2 s.
5. Send six wrong passwords. **Pass**: only your address is held back, also with a made-up
   `X-Forwarded-For`.
6. Check that `./status.sh` shows the photo sweep as **off**, then run the daily task by hand and restore its
   backup into a local database.
7. Run `./setup.sh --switch-domain`. **Pass**: the usual address shows the new site.

Don't add recipes you want to keep before the import: it replaces everything in the new database.

## 4. Import, then remove Lightsail (owner)

1. Agree the import method, then run it. **Pass**: every table matches and every photo file is found.
2. Check your own recipes, photos and saved recipes, and sign in as the administrator.
3. Run `./remove-lightsail.sh`. After this, backups are the only way back.

## 5. After a week

Compare the AWS bill and Neon's usage with SC-001 and SC-002. Set the budget to $0.01 once to see the email
arrive, then set it back.
