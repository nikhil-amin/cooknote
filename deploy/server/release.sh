#!/usr/bin/env bash
# Starts one release on the server and rolls back if it doesn't come up healthy. The Deploy
# workflow runs it after copying the files and logging in to GitHub's container registry:
#   ~/cooknote/release.sh <commit-sha>
#
# Exit codes: 0 the new release is healthy; 1 it wasn't, and the previous release was started again
# (or, on a first release, nothing is running); 2 the previous release wasn't healthy either.
#
# release.env holds the last release that passed its health check (IMAGE_TAG=<sha>). Every Compose
# command on this server reads it, so a restart by hand runs that release, never an unchecked one.
# A rollback start tolerates database migrations that only the newer release knows
# (SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS='*:future'). Migrations only ever add (decision 0024),
# so the older code keeps working with the newer schema.
set -euo pipefail

TAG="${1:-}"
[[ "$TAG" =~ ^[0-9a-f]{7,64}$ ]] || { echo "usage: release.sh <commit-sha>" >&2; exit 64; }

APP_DIR="${APP_DIR:-$HOME/cooknote}"
HEALTH_TRIES="${HEALTH_TRIES:-24}"   # 24 tries, 5 seconds apart: about 2 minutes
cd "$APP_DIR"

env_value() { grep -E "^$1=" .env | tail -n 1 | cut -d= -f2-; }
APP_DOMAIN="$(env_value APP_DOMAIN)"
PREVIOUS=""
if [[ -f release.env ]]; then PREVIOUS="$(grep -E '^IMAGE_TAG=' release.env | tail -n 1 | cut -d= -f2- || true)"; fi

# Starts the stack at one tag and waits until the site answers its status check.
compose() { docker compose --env-file .env -f compose.prod.yml "$@"; }
start() {
  local tag="$1"
  IMAGE_TAG="$tag" compose up -d --wait --wait-timeout 300 || return 1
  local i
  for ((i = 0; i < HEALTH_TRIES; i++)); do
    if curl -fsS -o /dev/null "https://$APP_DOMAIN/api/v1/status"; then return 0; fi
    sleep "${HEALTH_WAIT:-5}"
  done
  return 1
}

echo "==> Starting release $TAG (previous: ${PREVIOUS:-none})"
if start "$TAG"; then
  printf 'IMAGE_TAG=%s\n' "$TAG" > release.env.new && mv release.env.new release.env
  # The first administrator is created once; after that the password must not stay on the server.
  sed -i '/^COOKNOTE_ADMIN_BOOTSTRAP_/d' .env
  echo "==> Release $TAG is healthy"
  # Keep this release and the previous one for a fast rollback; drop older images.
  docker image prune -af --filter "until=72h" >/dev/null 2>&1 || true
  exit 0
fi

echo "==> Release $TAG did NOT become healthy" >&2
compose logs --tail 40 backend >&2 || true
if [[ -z "$PREVIOUS" ]]; then
  echo "==> There is no earlier release to go back to, so the site stays down until a release passes." >&2
  exit 1
fi

echo "==> Going back to $PREVIOUS (newer database changes tolerated)" >&2
if SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS='*:future' start "$PREVIOUS"; then
  echo "==> The site is running the previous release $PREVIOUS. The new release $TAG failed." >&2
  exit 1
fi
echo "==> The previous release $PREVIOUS is not healthy either. The site is down." >&2
exit 2
