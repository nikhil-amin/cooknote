#!/usr/bin/env bash
# Throwaway proof for feature 016: does Amplify's /api rewrite work in front of Lambda, and how fast does
# the backend start? Answers R1 and R2 of specs/016-serverless-hosting/research.md. Only the owner runs it.
#
#   ./proof.sh --dry-run      show what it would make, change nothing
#   ./proof.sh                make or update it (asks first), then run the checks; run again to repeat them
#   ./proof.sh --idle         wait 15 minutes, then time the first answer
#   ./proof.sh --delete       remove everything it made
#
# Add --yes to skip the questions. It makes, all named cooknote-proof: an ECR repository with the backend
# image, a role, two Lambda functions with public addresses, and an Amplify app. It needs Docker, python3
# and the address of an empty, throwaway Neon database, which it asks for without showing it.
source "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

NAME="cooknote-proof"
ECHO_FN="$NAME-echo"
API_FN="$NAME-api"
BRANCH="main"
DOCKER_BIN="${DOCKER_BIN:-docker}"
CURL_BIN="${CURL_BIN:-curl}"
IDLE_MINUTES="${IDLE_MINUTES:-15}"
REWRITE_WAIT="${REWRITE_WAIT:-120}"
TARGET_SECONDS=20
CACHED="with a Java start-up cache"   # the description that marks a backend function with the new image
LOGS_POLICY="arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole"
DB_URL="" DB_USER="" DB_PASSWORD="" SECRET=""
FAILED=0

usage() { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit "${1:-0}"; }

MODE=run
parse_common_flags "$@"
set -- ${REST_ARGS[@]+"${REST_ARGS[@]}"}
while (($#)); do
  case "$1" in
    --idle) MODE=idle ;;
    --delete) MODE=delete ;;
    -h|--help) usage ;;
    *) warn "unknown option $1"; usage 1 ;;
  esac
  shift
done
# shellcheck disable=SC2034  # lib.sh reads it; this script needs nothing from GitHub
NO_GITHUB=1

umask 077
TMP="$(mktemp -d)"
cleanup() {
  rm -rf "$TMP"
  if [[ -n "${MIGRATING:-}" ]]; then "$DOCKER_BIN" rm -f "$NAME-migrate" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT

# ---- making it ----

# Reads postgresql://user:password@host/database without showing it, into DB_URL, DB_USER, DB_PASSWORD.
ask_database() {
  local address host database
  say "    Paste the connection string of an EMPTY, THROWAWAY Neon database (Sydney, PostgreSQL 18, connection"
  say "    pooling off). It isn't shown. It is stored only in the throwaway function's settings."
  read -r -s -p "    Connection string: " address || true
  printf '\n'
  [[ "$address" =~ ^postgres(ql)?://([^:/@]+):([^@/]+)@([^/@?]+)/([^?]+)(\?.*)?$ ]] \
    || die "that isn't a connection string like postgresql://user:password@host/database"
  DB_USER="${BASH_REMATCH[2]}"; DB_PASSWORD="${BASH_REMATCH[3]}"; host="${BASH_REMATCH[4]}"; database="${BASH_REMATCH[5]}"
  [[ "$host" != *-pooler.* ]] || die "that is the pooled address. In Neon, switch connection pooling off and copy it again."
  DB_USER="$(printf '%b' "${DB_USER//%/\\x}")"
  DB_PASSWORD="$(printf '%b' "${DB_PASSWORD//%/\\x}")"
  DB_URL="jdbc:postgresql://$host/$database?sslmode=require"
  confirm "    Use database $database on $host? CookNote's tables are created in it." || die "Stopped. Nothing was made."
}

ensure_role() {
  step "Role $NAME"
  if exists iam get-role --role-name "$NAME"; then ok "Already exists"
  else
    aws_write iam create-role --role-name "$NAME" --tags "Key=app,Value=$NAME" --assume-role-policy-document \
      '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"lambda.amazonaws.com"},"Action":"sts:AssumeRole"}]}' >/dev/null
    ok "Created"
  fi
  aws_write iam attach-role-policy --role-name "$NAME" --policy-arn "$LOGS_POLICY"
}

# The sign-in is kept in a temporary folder, not in Docker's usual store: under WSL that is a Windows
# helper, which can refuse ECR's long passwords. It comes before the slow steps, so a refusal shows at once.
sign_in_to_ecr() {
  local password registry="${IMAGE%%/*}"
  mkdir -p "$TMP/docker"
  printf '{}\n' > "$TMP/docker/config.json"
  password="$(awscli ecr get-login-password --output text)" || die "AWS didn't give a password for ECR (see above)"
  printf '%s' "$password" | DOCKER_CONFIG="$TMP/docker" "$DOCKER_BIN" login --username AWS --password-stdin "$registry" \
    >/dev/null 2>"$TMP/login.err" || die "couldn't sign Docker in to ECR: $(cat "$TMP/login.err")"
}

ensure_image() {
  step "Backend image in ECR, with a Java start-up cache"
  if exists ecr describe-repositories --repository-names "$NAME"; then ok "Repository already exists"
  else
    aws_write ecr create-repository --repository-name "$NAME" --tags "Key=app,Value=$NAME" >/dev/null
    ok "Repository created"
  fi
  if (( DRY_RUN )); then
    note "[dry run] would build backend/, start it once here to make the tables and the cache, and push it to $IMAGE"
    return 0
  fi
  sign_in_to_ecr
  # Lambda doesn't take an image index, which is what Docker makes when it adds provenance.
  "$DOCKER_BIN" build --platform linux/amd64 --provenance=false --target build -t "$NAME-build" "$REPO_ROOT/backend"
  # As backend/Dockerfile, but with ordinary jar files: the cache doesn't work with Spring's unpacked layers.
  "$DOCKER_BIN" build --platform linux/amd64 --provenance=false -t "$NAME-plain" - <<EOF
FROM $NAME-build AS jar
RUN java -Djarmode=tools -jar /workspace/app.jar extract --destination /plain
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --home /app app
COPY --from=public.ecr.aws/awsguru/aws-lambda-adapter:1.1.0 /lambda-adapter /opt/extensions/lambda-adapter
COPY --from=jar /plain /app
WORKDIR /app
USER app
ENV JAVA_TOOL_OPTIONS="--enable-native-access=ALL-UNNAMED -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
EOF
  make_tables_and_cache
  # A new image with only the cache file added. Saving the container instead would save the password with it.
  # Lambda runs the image as a user of its own, so everybody must be able to read the file.
  "$DOCKER_BIN" build --platform linux/amd64 --provenance=false -t "$IMAGE" -f - "$TMP/cache" <<EOF
FROM $NAME-plain
COPY --chmod=644 app.aot /app/app.aot
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:AOTCache=/app/app.aot", "-jar", "/app/app.jar"]
EOF
  DOCKER_CONFIG="$TMP/docker" "$DOCKER_BIN" push "$IMAGE"
  rm -rf "$TMP/docker"
  ok "Pushed"
}

# Starts the backend here once, with Flyway on, so the function can be measured with Flyway off. Java
# writes the cache of loaded classes when that run stops.
make_tables_and_cache() {
  step "Create the tables in the throwaway database, and the start-up cache"
  local log="" i
  "$DOCKER_BIN" rm -f "$NAME-migrate" >/dev/null 2>&1 || true
  MIGRATING=1
  # Names only: Docker takes the values from the environment, so they never show in a command line.
  SPRING_DATASOURCE_URL="$DB_URL" COOKNOTE_DB_USERNAME="$DB_USER" COOKNOTE_DB_PASSWORD="$DB_PASSWORD" \
    SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT=15000 "$DOCKER_BIN" run -d --name "$NAME-migrate" \
    -e SPRING_DATASOURCE_URL -e COOKNOTE_DB_USERNAME -e COOKNOTE_DB_PASSWORD \
    -e SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT -e COOKNOTE_PHOTO_STORAGE_DIR=/tmp/photos "$NAME-plain" \
    java -XX:+UseSerialGC -XX:AOTCacheOutput=/tmp/app.aot -jar /app/app.jar >/dev/null
  for ((i = 0; i < 90; i++)); do
    log="$("$DOCKER_BIN" logs "$NAME-migrate" 2>&1 || true)"
    grep -qE 'Started [A-Za-z]+ in|Application run failed' <<<"$log" && break
    sleep 2
  done
  log="${log//"$DB_PASSWORD"/***}"
  if ! grep -qE 'Started [A-Za-z]+ in' <<<"$log"; then
    grep -E 'ERROR|Caused by|FATAL' <<<"$log" | head -n 10 >&2 || true
    die "the backend didn't start against that database"
  fi
  note "$(grep -oE 'Successfully applied [0-9]+ migrations?|Schema .* is up to date' <<<"$log" | head -n1 || true)"
  ok "The migrations work on Neon"
  # One request, so the cache also holds what answering needs. The image has no curl.
  "$DOCKER_BIN" exec "$NAME-migrate" bash -c \
    'exec 3<>/dev/tcp/127.0.0.1/8080 && printf "GET /api/v1/status HTTP/1.0\r\n\r\n" >&3 && head -n1 <&3 | grep -q " 200"' \
    || die "the backend started, but didn't answer"
  "$DOCKER_BIN" stop -t 180 "$NAME-migrate" >/dev/null
  mkdir -p "$TMP/cache"
  "$DOCKER_BIN" cp "$NAME-migrate:/tmp/app.aot" "$TMP/cache/app.aot" >/dev/null || die "Java didn't write the start-up cache"
  [[ -s "$TMP/cache/app.aot" ]] || die "the start-up cache is empty"
  ! grep -qaFf <(printf '%s\n' "$DB_PASSWORD") "$TMP/cache/app.aot" || die "the start-up cache holds the database password"
  "$DOCKER_BIN" rm -f "$NAME-migrate" >/dev/null
  MIGRATING=""
  ok "Start-up cache: $(( $(wc -c < "$TMP/cache/app.aot") / 1000000 )) MB"
}

# create-function from a private file, because its settings hold the database password.
create_function() {
  local name="$1" file="$2" i
  if (( DRY_RUN )); then note "[dry run] would create the Lambda function $name"; return 0; fi
  for ((i = 0; i < 12; i++)); do   # a new role takes a few seconds to be usable
    awscli lambda create-function --function-name "$name" --cli-input-json "file://$file" \
      >/dev/null 2>"$TMP/create.err" && break
    grep -q 'cannot be assumed' "$TMP/create.err" || die "couldn't create $name: $(cat "$TMP/create.err")"
    sleep 5
  done
  (( i < 12 )) || die "Lambda still can't use the role $NAME. Run this again in a minute."
  ok "Created $name"
}

make_public() {
  local name="$1" policy
  if ! exists lambda get-function-url-config --function-name "$name"; then
    aws_write lambda create-function-url-config --function-name "$name" --auth-type NONE >/dev/null; fi
  policy="$(aws_read lambda get-policy --function-name "$name" 2>/dev/null || true)"
  # A public address needs both permissions; the second only works through that address.
  if ! grep -q public-url <<<"$policy"; then
    aws_write lambda add-permission --function-name "$name" --statement-id public-url \
      --action lambda:InvokeFunctionUrl --principal '*' --function-url-auth-type NONE >/dev/null; fi
  if ! grep -q public-invoke <<<"$policy"; then
    aws_write lambda add-permission --function-name "$name" --statement-id public-invoke \
      --action lambda:InvokeFunction --principal '*' --invoked-via-function-url >/dev/null; fi
}

function_url() { aws_read lambda get-function-url-config --function-name "$1" | jq -r '.FunctionUrl | rtrimstr("/")'; }

zip_file() { python3 -c 'import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as z: z.write(sys.argv[2], sys.argv[3])' "$1" "$2" "$3"; }

settings_of() { aws_read lambda get-function-configuration --function-name "$1"; }
updated() { wait_for "$1" .LastUpdateStatus Successful lambda get-function-configuration --function-name "$1"; }

# The secret part of the path that Amplify sends requests to. A request without it didn't come through Amplify.
read_secret() { SECRET="$(settings_of "$ECHO_FN" | jq -r '.Environment.Variables.EDGE_SECRET // empty')"; }

ensure_functions() {
  local role="arn:aws:iam::$ACCOUNT_ID:role/$NAME" echo_exists=0
  step "Lambda functions"
  if exists lambda get-function --function-name "$ECHO_FN"; then echo_exists=1; read_secret; fi
  if (( echo_exists )) && [[ -n "$SECRET" ]]; then ok "$ECHO_FN already exists"
  elif (( echo_exists && DRY_RUN )); then note "[dry run] would give $ECHO_FN the secret path"
  else
    SECRET="$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')"
    zip_file "$TMP/echo.zip" "$SCRIPT_DIR/proof/echo/index.mjs" index.mjs
    # From private files, because they hold the secret.
    if (( echo_exists )); then
      jq -n --rawfile zip <(base64 -w0 "$TMP/echo.zip") '{ZipFile: $zip}' > "$TMP/echo-code.json"
      aws_write lambda update-function-code --function-name "$ECHO_FN" --cli-input-json "file://$TMP/echo-code.json" >/dev/null
      updated "$ECHO_FN"
      SECRET="$SECRET" jq -n '{Environment: {Variables: {EDGE_SECRET: env.SECRET}}}' > "$TMP/echo-settings.json"
      aws_write lambda update-function-configuration --function-name "$ECHO_FN" \
        --cli-input-json "file://$TMP/echo-settings.json" >/dev/null
      updated "$ECHO_FN"
    else
    SECRET="$SECRET" jq -n --arg role "$role" --arg app "$NAME" --rawfile zip <(base64 -w0 "$TMP/echo.zip") \
      '{Role: $role, Runtime: "nodejs24.x", Handler: "index.handler", Timeout: 60, MemorySize: 512,
        Environment: {Variables: {EDGE_SECRET: env.SECRET}},
        Code: {ZipFile: $zip}, Tags: {app: $app}}' > "$TMP/echo.json"
    create_function "$ECHO_FN" "$TMP/echo.json"
    fi
  fi
  if (( API_EXISTS && API_CACHED )); then ok "$API_FN already exists"
  elif (( API_EXISTS )); then
    aws_write lambda update-function-code --function-name "$API_FN" --image-uri "$IMAGE" >/dev/null
    updated "$API_FN"
    aws_write lambda update-function-configuration --function-name "$API_FN" --description "$CACHED" >/dev/null
    updated "$API_FN"
  else
    # The planned production settings. The file system is read-only except /tmp.
    DB_URL="$DB_URL" DB_USER="$DB_USER" DB_PASSWORD="$DB_PASSWORD" \
      jq -n --arg role "$role" --arg app "$NAME" --arg image "$IMAGE" --arg cached "$CACHED" \
      '{Role: $role, Description: $cached, PackageType: "Image", Code: {ImageUri: $image}, Timeout: 60, MemorySize: 2048, Tags: {app: $app},
        Environment: {Variables: {
          SPRING_DATASOURCE_URL: env.DB_URL, COOKNOTE_DB_USERNAME: env.DB_USER, COOKNOTE_DB_PASSWORD: env.DB_PASSWORD,
          SPRING_FLYWAY_ENABLED: "false", SPRING_JPA_HIBERNATE_DDL_AUTO: "none",
          SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT: "15000", SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE: "3",
          SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE: "0", SPRING_DATASOURCE_HIKARI_IDLE_TIMEOUT: "10000",
          COOKNOTE_ANALYSIS_POLLERENABLED: "false", COOKNOTE_PHOTOS_SWEEPENABLED: "false",
          COOKNOTE_PHOTO_STORAGE_DIR: "/tmp/photos", AWS_LWA_ASYNC_INIT: "true"}}}' > "$TMP/api.json"
    create_function "$API_FN" "$TMP/api.json"
  fi
  if (( DRY_RUN )); then note "[dry run] would give both functions a public address"; return 0; fi
  local name
  for name in "$ECHO_FN" "$API_FN"; do
    wait_for "$name" .Configuration.State Active lambda get-function --function-name "$name"
    make_public "$name"
  done
}

app_id() { aws_read amplify list-apps --max-results 100 | jq -r --arg n "$NAME" '[.apps[] | select(.name == $n)][0].appId // empty'; }

ensure_amplify() {
  step "Amplify app with the /api rewrite"
  local id deployment job
  id="$(app_id)"
  if [[ -z "$id" ]] && (( DRY_RUN )); then
    note "[dry run] would create the app $NAME, which sends /api/v1/ to $API_FN and the rest of /api/ to $ECHO_FN"
    return 0
  fi
  if [[ -z "$id" ]]; then
    aws_write amplify create-app --name "$NAME" --platform WEB --tags "app=$NAME" >/dev/null
    id="$(app_id)"
    ok "Created"
  else ok "Already exists"; fi
  if (( !DRY_RUN )); then
    # The backend has no filter for the secret yet (that is T022), so only the echo function uses it.
    SECRET="$SECRET" jq -n --arg api "$(function_url "$API_FN")" --arg echo "$(function_url "$ECHO_FN")" \
      '{customRules: [{source: "/api/v1/<*>", target: ($api + "/api/v1/<*>"), status: "200"},
        {source: "/api/<*>", target: ($echo + "/" + env.SECRET + "/api/<*>"), status: "200"}]}' > "$TMP/rules.json"
    aws_write amplify update-app --app-id "$id" --cli-input-json "file://$TMP/rules.json" >/dev/null
  fi
  if ! exists amplify get-branch --app-id "$id" --branch-name "$BRANCH"; then
    aws_write amplify create-branch --app-id "$id" --branch-name "$BRANCH" >/dev/null; fi
  (( DRY_RUN )) && return 0
  if [[ "$(aws_read amplify list-jobs --app-id "$id" --branch-name "$BRANCH" | jq -r '[.jobSummaries[] | select(.status == "SUCCEED")] | length')" == 0 ]]; then
    printf '<!doctype html><title>CookNote proof</title><p>proof page</p>\n' > "$TMP/index.html"
    zip_file "$TMP/site.zip" "$TMP/index.html" index.html
    deployment="$(awscli amplify create-deployment --app-id "$id" --branch-name "$BRANCH")"
    job="$(jq -r .jobId <<<"$deployment")"
    # The upload address is signed, so it goes to curl through standard input.
    jq -r '"url = \"\(.zipUploadUrl)\""' <<<"$deployment" \
      | "$CURL_BIN" -fsS -K - -T "$TMP/site.zip" -H 'Content-Type: application/zip' >/dev/null
    aws_write amplify start-deployment --app-id "$id" --branch-name "$BRANCH" --job-id "$job" >/dev/null
    wait_for "Page upload" .job.summary.status SUCCEED amplify get-job --app-id "$id" --branch-name "$BRANCH" --job-id "$job"
  fi
}

# ---- measuring it ----

result() {
  local colour="$GREEN"
  [[ "$1" == FAIL ]] && { colour="$RED"; FAILED=$((FAILED + 1)); }
  [[ "$1" == INFO ]] && colour=""
  printf '    %s%-4s%s  %s\n' "$colour" "$1" "$RESET" "$2"
}
check() { local what="$1" got="$2" want="$3"
  if [[ "$got" == "$want" ]]; then result PASS "$what"; else result FAIL "$what (expected $want, got ${got:-nothing})"; fi; }

# fetch NAME URL [curl options]: prints "STATUS SECONDS"; the answer is in $TMP/NAME.body and .head.
fetch() {
  local name="$1" url="$2"; shift 2
  : > "$TMP/$name.body"; : > "$TMP/$name.head"
  # The address goes through standard input, because it can hold the secret.
  printf 'url = "%s"\n' "$url" | "$CURL_BIN" -4 -sS --max-time 60 -o "$TMP/$name.body" -D "$TMP/$name.head" \
    -w '%{http_code} %{time_total}' "$@" -K - 2>/dev/null || true
}
answer() { jq -r "$2" "$TMP/$1.body" 2>/dev/null | tr -d '\r' || true; }

find_addresses() {
  local id
  id="$(app_id)"
  [[ -n "$id" ]] || die "the proof isn't set up yet. Run ./proof.sh first."
  SITE="https://$BRANCH.$id.amplifyapp.com"
  ECHO_URL="$(function_url "$ECHO_FN")"
  read_secret
}

# Repeats a request until it answers 200. Prints every try and leaves the seconds in WAITED.
until_ok() {
  local what="$1" url="$2" limit="$3" start tries=0 got
  start="$(date +%s%N)"
  while :; do
    tries=$((tries + 1))
    got="$(fetch "until" "$url")"
    WAITED="$(( ($(date +%s%N) - start) / 1000000 ))"
    WAITED="$(printf '%d.%03d' $((WAITED / 1000)) $((WAITED % 1000)))"
    note "$what, try $tries: status ${got%% *} after ${got##* } s"
    [[ "${got%% *}" == 200 ]] && return 0
    (( ${WAITED%%.*} < limit )) || return 1
    sleep 1
  done
}

run_checks() {
  local method got s
  find_addresses
  step "Waiting for the addresses to answer"
  until_ok "Echo function, directly" "$ECHO_URL/$SECRET/api/echo" 60 || die "the echo function doesn't answer on its own address"
  until_ok "Amplify page" "$SITE/" 60 || die "the Amplify page doesn't answer"
  # A changed rewrite takes a while to reach every Amplify server.
  until_ok "Echo function, through Amplify" "$SITE/api/echo" "$REWRITE_WAIT" || warn "the rewrite doesn't work (yet)"

  step "R1: the /api rewrite ($SITE)"
  for method in GET POST PUT DELETE; do
    got="$(fetch m "$SITE/api/echo?n=1" -X "$method")"
    check "$method arrives as $method" "${got%% *} $(answer m .method)" "200 $method"
  done
  fetch h "$SITE/api/echo" -H 'X-XSRF-TOKEN: proof-token' -H 'Cookie: PROOF_SESSION=one; PROOF_XSRF=two' >/dev/null
  check "X-XSRF-TOKEN arrives" "$(answer h '.headers["x-xsrf-token"]')" proof-token
  check "Both cookies arrive" "$(answer h '.cookies | sort | join("; ")')" "PROOF_SESSION=one; PROOF_XSRF=two"
  check "Both Set-Cookie answers come back" "$(grep -ciE '^set-cookie: PROOF_(SESSION|XSRF)=' "$TMP/h.head" || true)" 2
  check "The session cookie keeps Secure, HttpOnly and SameSite=Strict" \
    "$(grep -iE '^set-cookie: PROOF_SESSION=' "$TMP/h.head" | grep -i 'secure' | grep -i 'httponly' | grep -ic 'samesite=strict' || true)" 1

  { printf '{"text":"'; head -c 1000000 /dev/zero | tr '\0' a; printf '"}'; } > "$TMP/big.json"
  fetch b "$SITE/api/echo" -X POST -H 'Content-Type: application/json' --data-binary "@$TMP/big.json" >/dev/null
  check "A 1 MB JSON body arrives whole" "$(answer b .bodySha256)" "$(sha256sum "$TMP/big.json" | cut -d' ' -f1)"
  fetch i "$SITE/api/echo?image=1" >/dev/null
  check "A 2 MB image comes back whole" "$(sha256sum "$TMP/i.body" | cut -d' ' -f1)" \
    "$(tr -d '\r' < "$TMP/i.head" | awk 'tolower($1) == "x-proof-sha256:" {print $2}')"
  for s in 403 404 503; do
    got="$(fetch e "$SITE/api/echo?status=$s")"
    check "An error $s keeps its status and body" "${got%% *} $(answer e .method)" "$s GET"
  done
  fetch c1 "$SITE/api/echo?same=1" >/dev/null; fetch c2 "$SITE/api/echo?same=1" >/dev/null
  if [[ -n "$(answer c1 .requestId)" && "$(answer c1 .requestId)" != "$(answer c2 .requestId)" ]]; then
    result PASS "Answers aren't cached"; else result FAIL "Answers aren't cached (two requests got the same answer, or none)"; fi

  step "R1: the time limit (slow answers, all at once, about 45 s)"
  for s in 10 20 25 28 35 45; do fetch "w$s" "$SITE/api/echo?wait=$s" > "$TMP/w$s.time" & done
  wait
  for s in 10 20 25 28 35 45; do
    got="$(cat "$TMP/w$s.time")"
    result INFO "An answer that takes $s s: status ${got%% *} after ${got##* } s"
  done

  step "R4: who the visitor is, and whether a request came through Amplify"
  fetch x "$SITE/api/echo?n=1" -H 'X-Forwarded-For: 203.0.113.9' -H 'CloudFront-Viewer-Address: 203.0.113.9:1234' >/dev/null
  # The address itself isn't printed: it is the owner's own.
  got="$(answer x '.headers["cloudfront-viewer-address"] // ""')"
  case "$got" in
    203.0.113.9:*) result FAIL "Amplify replaces a made-up CloudFront-Viewer-Address (the made-up one arrived)" ;;
    *[.:]*:[0-9]*|*.*:[0-9]*) result PASS "Amplify replaces a made-up CloudFront-Viewer-Address" ;;
    *) result FAIL "Amplify replaces a made-up CloudFront-Viewer-Address (no address arrived)" ;;
  esac
  check "The secret path is removed and the query stays" "$(answer x '"\(.path) \(.query)"')" "/api/echo n=1"
  if [[ -n "$SECRET" && -s "$TMP/x.body" ]] && ! grep -qF -f <(printf '%s\n' "$SECRET") "$TMP/x.head" "$TMP/x.body"; then
    result PASS "The secret isn't in the answer"; else result FAIL "The secret isn't in the answer"; fi
  got="$(fetch d "$ECHO_URL/api/echo" -H 'CloudFront-Viewer-Address: 203.0.113.9:1234')"
  check "A direct request without the secret is refused" "${got%% *}" 403
  got="$(fetch d "$ECHO_URL/wrong/api/echo")"
  check "A direct request with a wrong secret is refused" "${got%% *}" 403

  step "The backend"
  if until_ok "Backend through Amplify" "$SITE/api/v1/status" 90; then
    check "The backend reaches Neon through Amplify" "$(answer "until" .components.database)" UP
  else result FAIL "The backend answers through Amplify"; fi
}

run_idle() {
  local now next since seconds got i lines=""
  find_addresses
  step "R2: the first answer after $IDLE_MINUTES idle minutes"
  confirm "Wait $IDLE_MINUTES minutes? Keep the site, the function and Neon's console closed meanwhile." || die "Stopped."
  # Changing any setting makes Lambda drop its running copies, so the next request is a real cold start.
  now="$(aws_read lambda get-function-configuration --function-name "$API_FN" | jq -r .Timeout)"
  next=60; [[ "$now" == 60 ]] && next=61
  aws_write lambda update-function-configuration --function-name "$API_FN" --timeout "$next" >/dev/null
  (( DRY_RUN )) && { note "[dry run] would wait, then time the first answer"; return 0; }
  wait_for "$API_FN" .LastUpdateStatus Successful lambda get-function-configuration --function-name "$API_FN"
  note "Waiting since $(date +%H:%M)"
  for ((i = IDLE_MINUTES; i > 0; i--)); do printf '    %s minutes left\n' "$i"; sleep 60; done
  since="$(date +%s)000"
  if until_ok "Backend through Amplify" "$SITE/api/v1/status" 120; then
    seconds="$WAITED"
    if (( ${seconds%%.*} < TARGET_SECONDS )); then result PASS "First answer from the database after $seconds s (target: under $TARGET_SECONDS s)"
    else result FAIL "First answer from the database after $seconds s (target: under $TARGET_SECONDS s)"; fi
  else result FAIL "No answer within 120 s"; fi
  for i in 1 2 3; do
    got="$(fetch warm "$SITE/api/v1/status")"
    result INFO "Warm answer $i: status ${got%% *} after ${got##* } s"
  done
  for ((i = 0; i < 12; i++)); do   # logs arrive a little later
    lines="$(aws_read logs filter-log-events --log-group-name "/aws/lambda/$API_FN" --start-time "$since" \
      --filter-pattern '?REPORT ?"Started " ?"[aot"' | jq -r '.events[].message' || true)"
    grep -q '^REPORT' <<<"$lines" && break
    sleep 5
  done
  while IFS= read -r got; do [[ -n "$got" ]] && result INFO "Log: ${got//$'\t'/  }"; done <<<"$lines"
  if ! grep -qE 'Init Duration|INIT_REPORT' <<<"$lines"; then
    warn "the log doesn't show a cold start, so this time may be too good. Run ./proof.sh --idle again."; fi
}

# ---- removing it ----

delete_all() {
  local id name arn
  step "Delete the proof"
  confirm "Delete the Amplify app, both functions, their logs, the role and the ECR repository named $NAME?" || die "Stopped."
  id="$(app_id)"
  if [[ -n "$id" ]]; then aws_write amplify delete-app --app-id "$id" >/dev/null; ok "Amplify app deleted"; fi
  for name in "$ECHO_FN" "$API_FN"; do
    if exists lambda get-function --function-name "$name"; then
      aws_write lambda delete-function --function-name "$name" >/dev/null; ok "$name deleted"; fi
  done
  for name in $(aws_read logs describe-log-groups --log-group-name-prefix "/aws/lambda/$NAME-" | jq -r '.logGroups[].logGroupName'); do
    aws_write logs delete-log-group --log-group-name "$name"; ok "Logs $name deleted"
  done
  if exists iam get-role --role-name "$NAME"; then
    for arn in $(aws_read iam list-attached-role-policies --role-name "$NAME" | jq -r '.AttachedPolicies[].PolicyArn'); do
      aws_write iam detach-role-policy --role-name "$NAME" --policy-arn "$arn"; done
    aws_write iam delete-role --role-name "$NAME"; ok "Role deleted"
  fi
  if exists ecr describe-repositories --repository-names "$NAME"; then
    aws_write ecr delete-repository --repository-name "$NAME" --force >/dev/null; ok "ECR repository deleted"; fi
  (( DRY_RUN )) || "$DOCKER_BIN" image rm "$IMAGE" "$NAME-plain" "$NAME-build" >/dev/null 2>&1 || true
  say ""
  say "Now delete the throwaway database in Neon's console: this script can't."
}

preflight
IMAGE="$ACCOUNT_ID.dkr.ecr.$REGION.amazonaws.com/$NAME:latest"
case "$MODE" in
  delete) delete_all; exit 0 ;;
  idle) run_idle ;;
  run)
    API_EXISTS=0 API_CACHED=0
    if exists lambda get-function --function-name "$API_FN"; then
      API_EXISTS=1
      settings="$(settings_of "$API_FN")"
      if [[ "$(jq -r .Description <<<"$settings")" == "$CACHED" ]]; then API_CACHED=1; fi
    fi
    if (( !API_CACHED && !DRY_RUN )); then
      command -v python3 >/dev/null || die "python3 isn't installed"
      "$DOCKER_BIN" version >/dev/null 2>&1 || die "Docker isn't running"
      if (( API_EXISTS )); then
        confirm "Update the proof in AWS account $ACCOUNT_ID with the start-up cache and the secret path?" \
          || die "Stopped. Nothing was changed."
        # The function already has the throwaway database's address and password, so there is no need to ask.
        DB_URL="$(jq -r .Environment.Variables.SPRING_DATASOURCE_URL <<<"$settings")"
        DB_USER="$(jq -r .Environment.Variables.COOKNOTE_DB_USERNAME <<<"$settings")"
        DB_PASSWORD="$(jq -r .Environment.Variables.COOKNOTE_DB_PASSWORD <<<"$settings")"
      else
        confirm "Make the throwaway proof in AWS account $ACCOUNT_ID? It costs a few cents at most if you delete it afterwards." \
          || die "Stopped. Nothing was made."
        ask_database
      fi
    fi
    ensure_role
    if (( !API_CACHED )); then ensure_image; fi
    ensure_functions
    ensure_amplify
    (( DRY_RUN )) && exit 0
    run_checks
    ;;
esac
(( DRY_RUN )) && exit 0
say ""
if (( FAILED )); then
  warn "$FAILED checks failed. Keep this output for research.md; feature 016 stops here until you choose an alternative."
  exit 1
fi
say "Nothing failed. Keep this output for research.md."
[[ "$MODE" == idle ]] || say "Next: ./proof.sh --idle, and at the end ./proof.sh --delete"
