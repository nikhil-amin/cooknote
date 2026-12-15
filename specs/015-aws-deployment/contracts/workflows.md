# Contract: GitHub Actions workflows

## `ci.yml` — "CI"

| Trigger | `pull_request`; `push` to `master`; `workflow_dispatch` |
|---|---|
| Permissions | `contents: read` |
| Secrets | None |
| Concurrency | `ci-${{ github.ref }}`, cancels older runs |

| Job | Must run | Fails when |
|---|---|---|
| `backend` | `./mvnw -B verify` in `backend/` (Java 25) | Any test or the Spotless check fails |
| `frontend` | `npm ci`, `npm run lint`, `npm run format:check`, `npm test`, `npm run build` in `frontend/` (Node from `.nvmrc`) | Any command fails |
| `deploy-scripts` | `bash deploy/test/run-tests.sh` (with `shellcheck`) | Any check fails |
| `e2e` (needs `backend`, `frontend`) | Build both images; start `compose.prod.yml` + `deploy/ci/compose.e2e.yml` with the simulated provider; `npm run test:e2e` with `COOKNOTE_E2E_BASE_URL=http://localhost:8080` | Any journey fails, or the app isn't using the simulator (global setup) |

On failure: upload the Playwright report and print the Compose logs. Always: `compose down -v`.

## `deploy.yml` — "Deploy"

| Trigger | `workflow_run` of "CI" completed on `master` from a `push`, conclusion `success`; `workflow_dispatch` |
|---|---|
| Skipped when | `vars.DEPLOY_HOST` is empty (skipped, not failed) |
| Permissions | `contents: read`, `packages: write` |
| Concurrency | `deploy-production`, never cancels a running deploy |
| Environment | `production`, URL `https://${{ vars.APP_DOMAIN }}` |

Steps:
1. **Build and push** `ghcr.io/<owner>/cooknote-backend:<sha>` and `cooknote-frontend:<sha>`
   (linux/amd64, GHA cache). No `latest` tag.
2. **SSH setup** from `DEPLOY_SSH_KEY` and `DEPLOY_KNOWN_HOSTS`.
3. **Copy** `compose.prod.yml`, `Caddyfile`, `backup-db.sh` and `release.sh` to `~/cooknote/`.
4. **Release:** GHCR login on the server with the job token (through stdin), then
   `~/cooknote/release.sh <sha>`, then logout.
5. **Result:** the job succeeds only if `release.sh` exits 0. A rollback makes it fail, with the
   release output in the log.

## `monitor.yml` — "Monitor"

| Trigger | `schedule: '17 * * * *'`; `workflow_dispatch` |
|---|---|
| Skipped when | `vars.DEPLOY_HOST` is empty or `vars.SITE_PAUSED == 'true'` |
| Permissions | `contents: read` |
| Secrets | `DEPLOY_SSH_KEY`, `DEPLOY_KNOWN_HOSTS` (existing) |

| Step | Fails when |
|---|---|
| Site | `https://${{ vars.APP_DOMAIN }}/api/v1/status` is not 200 after 3 tries 20 s apart |
| Backup | No `~/backups/cooknote-*.sql.gz` on the server newer than 26 hours |

A failed run triggers GitHub's normal failed-workflow email to the owner. The run prints no
secrets and the backup step prints only the newest backup's time.

## Repository settings the workflows expect

See [data-model.md](../data-model.md), "GitHub settings". With none set, CI still runs fully, and
Deploy and Monitor are skipped.
