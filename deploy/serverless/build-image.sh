#!/usr/bin/env bash
# Builds the backend's Lambda image with a Java start-up cache and pushes it (decision 0026).
#
#   deploy/serverless/build-image.sh IMAGE_URI
#
# Used by serverless.sh and by the Deploy (serverless) workflow; Docker must already be signed in to the
# registry (PUSH_DOCKER_CONFIG: a Docker config folder that holds that sign-in, used for the push only). Builds the "lambda" stage of backend/Dockerfile, starts it once against a throwaway local
# PostgreSQL 18 so Java can record what it loads, then adds that cache (app.aot) to a clean copy of the
# image. Measured on 2026-12-23: the first answer after a quiet spell took 10.5 s with the cache, 23.2 s
# without. Nothing here reaches AWS except the push.
set -euo pipefail

IMAGE="${1:?usage: build-image.sh IMAGE_URI}"
DOCKER_BIN="${DOCKER_BIN:-docker}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND="${BACKEND_DIR:-$(cd "$HERE/../../backend" && pwd)}"   # BACKEND_DIR: another copy, for tests
NAME="cooknote-aot-$$"
TMP="$(mktemp -d)"
cleanup() {
  "$DOCKER_BIN" rm -f "$NAME-app" "$NAME-db" >/dev/null 2>&1 || true
  "$DOCKER_BIN" network rm "$NAME" >/dev/null 2>&1 || true
  rm -rf "$TMP"
}
trap cleanup EXIT

say() { printf '    %s\n' "$*"; }
die() { printf 'Error: %s\n' "$*" >&2; exit 1; }

# Lambda takes an x86_64 image manifest, not the image index Docker makes when it adds provenance.
say "Building the Lambda image"
"$DOCKER_BIN" build --platform linux/amd64 --provenance=false --target lambda -t "$NAME-plain" "$BACKEND"

# A throwaway database only for this run; its password is random and never leaves this machine.
password="$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')"
"$DOCKER_BIN" network create "$NAME" >/dev/null
POSTGRES_PASSWORD="$password" "$DOCKER_BIN" run -d --name "$NAME-db" --network "$NAME" \
  -e POSTGRES_PASSWORD -e POSTGRES_USER=cooknote -e POSTGRES_DB=cooknote postgres:18 >/dev/null
for ((i = 0; i < 60; i++)); do
  "$DOCKER_BIN" exec "$NAME-db" pg_isready -U cooknote -d cooknote >/dev/null 2>&1 && break
  sleep 1
done
(( i < 60 )) || die "the throwaway database didn't start"

# The same Java, jar files and garbage collector as on Lambda, or Java ignores the cache.
say "Starting it once to make the start-up cache"
COOKNOTE_DB_PASSWORD="$password" "$DOCKER_BIN" run -d --name "$NAME-app" --network "$NAME" \
  -e COOKNOTE_DB_HOST="$NAME-db" -e COOKNOTE_DB_PASSWORD -e COOKNOTE_PHOTO_STORAGE_DIR=/tmp/photos \
  --entrypoint java "$NAME-plain" -XX:+UseSerialGC -XX:AOTCacheOutput=/tmp/app.aot -jar /app/app.jar >/dev/null
log=""
for ((i = 0; i < 90; i++)); do
  log="$("$DOCKER_BIN" logs "$NAME-app" 2>&1 || true)"
  grep -qE 'Started [A-Za-z]+ in|Application run failed' <<<"$log" && break
  sleep 2
done
if ! grep -qE 'Started [A-Za-z]+ in' <<<"$log"; then
  grep -E 'ERROR|Caused by' <<<"${log//"$password"/***}" | head -n 10 >&2 || true
  die "the backend didn't start against the throwaway database"
fi
# One request, so the cache also holds what answering needs. The image has no curl.
"$DOCKER_BIN" exec "$NAME-app" bash -c \
  'exec 3<>/dev/tcp/127.0.0.1/8080 && printf "GET /api/v1/status HTTP/1.0\r\n\r\n" >&3 && head -n1 <&3 | grep -q " 200"' \
  || die "the backend started but didn't answer"
# Java writes the cache when it stops.
"$DOCKER_BIN" stop -t 180 "$NAME-app" >/dev/null
"$DOCKER_BIN" cp "$NAME-app:/tmp/app.aot" "$TMP/app.aot" >/dev/null || die "Java didn't write the start-up cache"
[[ -s "$TMP/app.aot" ]] || die "the start-up cache is empty"
! grep -qaF "$password" "$TMP/app.aot" || die "the start-up cache holds the database password"
say "Start-up cache: $(( $(wc -c < "$TMP/app.aot") / 1000000 )) MB"

# A new image with only the file added. Saving the container instead would keep its settings, password included.
"$DOCKER_BIN" build --platform linux/amd64 --provenance=false -t "$IMAGE" -f - "$TMP" <<DOCKERFILE
FROM $NAME-plain
COPY --chmod=644 app.aot /app/app.aot
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:AOTCache=/app/app.aot", "-jar", "/app/app.jar"]
DOCKERFILE
if [[ -n "${PUSH_DOCKER_CONFIG:-}" ]]; then DOCKER_CONFIG="$PUSH_DOCKER_CONFIG" "$DOCKER_BIN" push "$IMAGE"
else "$DOCKER_BIN" push "$IMAGE"; fi
"$DOCKER_BIN" image rm "$NAME-plain" >/dev/null 2>&1 || true
say "Pushed $IMAGE"
