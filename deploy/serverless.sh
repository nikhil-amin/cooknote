#!/usr/bin/env bash
# Sets up CookNote's pay-per-use hosting in AWS (decision 0026): the backend on Lambda, the screens on
# Amplify Hosting, the database on Neon, photos in the existing S3 bucket. Only the owner runs it.
#
#   ./serverless.sh --dry-run      show what it would make, change nothing
#   ./serverless.sh                make whatever is missing (asks first); safe to run again
#   ./serverless.sh --new-image    also build and release a new backend image from this checkout
#   ./serverless.sh --domain       connect the site's address to Amplify and print the DNS records to add
#
# Add --yes to skip the questions and --no-github to print the GitHub settings instead of setting them.
# The first run needs Docker and the Neon connection string (DATABASE_URL, or it asks without showing it).
# The Lightsail server is left alone: it keeps running until you point the site's address here.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

FUNCTION="${FUNCTION:-$APP}"
ECR_REPO="${ECR_REPO:-$APP}"
FUNCTION_ROLE="$APP-lambda"
SCHEDULER_ROLE="$APP-scheduler"
DEPLOY_ROLE="$APP-github-deploy"
SCHEDULE="$APP-daily"
AMPLIFY_APP="$APP"
BRANCH="main"
# Every night at 21:00 UTC (2:30 AM in India): expired sessions, the photo clean-up, old sign-in counts.
DAILY_CRON="cron(0 21 * * ? *)"
LOGS_POLICY="arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole"
GITHUB_OIDC="token.actions.githubusercontent.com"
DOCKER_BIN="${DOCKER_BIN:-docker}"
BUILD_IMAGE="${BUILD_IMAGE:-$SCRIPT_DIR/serverless/build-image.sh}"   # tests use a stand-in
IMAGE=""
SECRET=""
FUNCTION_EXISTED=0

usage() { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit "${1:-0}"; }

MODE=setup
NEW_IMAGE=0
parse_common_flags "$@"
set -- ${REST_ARGS[@]+"${REST_ARGS[@]}"}
while (($#)); do
  case "$1" in
    --new-image) NEW_IMAGE=1 ;;
    --domain) MODE=domain ;;
    -h|--help) usage ;;
    *) warn "unknown option $1"; usage 1 ;;
  esac
  shift
done

umask 077
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

trust() { jq -c -n --arg service "$1" \
  '{Version: "2012-10-17", Statement: [{Effect: "Allow", Principal: {Service: $service}, Action: "sts:AssumeRole"}]}'; }

# The placeholders of lib.sh's render, plus the names this script makes.
render_policy() {
  render "$1" | sed -e "s/YOUR-FUNCTION/$FUNCTION/g" -e "s/YOUR-REPOSITORY/$ECR_REPO/g" \
    -e "s/YOUR-AMPLIFY-APP-ID/${2:-}/g" | jq -c .
}

# Makes the role if it's missing, then gives it exactly the inline policy in the file.
ensure_role() {
  local name="$1" trust_policy="$2" policy_name="$3" policy="$4"
  if exists iam get-role --role-name "$name"; then
    aws_write iam update-assume-role-policy --role-name "$name" --policy-document "$trust_policy"
    ok "Role $name already exists"
  else
    aws_write iam create-role --role-name "$name" --assume-role-policy-document "$trust_policy" \
      --tags "Key=app,Value=$APP" >/dev/null
    ok "Role $name created"
  fi
  aws_write iam put-role-policy --role-name "$name" --policy-name "$policy_name" --policy-document "$policy"
}

ensure_function_role() {
  step "Role for the function: photos in $BUCKET, and its logs"
  # The server's policy without its backup statement: there is no nightly backup on Lambda (0029).
  ensure_role "$FUNCTION_ROLE" "$(trust lambda.amazonaws.com)" app-s3 \
    "$(render_policy "$POLICY_DIR/app-user-policy.json" | jq -c 'del(.Statement[] | select(.Sid == "DatabaseBackups"))')"
  aws_write iam attach-role-policy --role-name "$FUNCTION_ROLE" --policy-arn "$LOGS_POLICY"
}

ensure_repository() {
  step "Image repository $ECR_REPO (keeps the five newest images)"
  if exists ecr describe-repositories --repository-names "$ECR_REPO"; then ok "Already exists"
  else
    aws_write ecr create-repository --repository-name "$ECR_REPO" --tags "Key=app,Value=$APP" >/dev/null
    ok "Created"
  fi
  aws_write ecr put-lifecycle-policy --repository-name "$ECR_REPO" \
    --lifecycle-policy-text "file://$POLICY_DIR/ecr-lifecycle.json" >/dev/null
}

# Docker's sign-in is kept in a temporary folder: under WSL, Docker's usual store is a Windows helper that
# can refuse ECR's long passwords.
sign_in_to_ecr() {
  local registry="${IMAGE%%/*}"
  mkdir -p "$TMP/docker"
  awscli ecr get-login-password --output text \
    | DOCKER_CONFIG="$TMP/docker" "$DOCKER_BIN" login --username AWS --password-stdin "$registry" >/dev/null \
    || die "couldn't sign Docker in to $registry (see above)"
}

ensure_image() {
  step "Backend image"
  if exists lambda get-function --function-name "$FUNCTION"; then FUNCTION_EXISTED=1; fi
  if (( FUNCTION_EXISTED && !NEW_IMAGE )); then
    IMAGE="$(aws_read lambda get-function --function-name "$FUNCTION" | jq -r '.Code.ImageUri')"
    ok "The function keeps its image ($IMAGE). --new-image builds a new one; merging to master does too."
    return 0
  fi
  local tag
  tag="$(git -C "$REPO_ROOT" rev-parse --short=12 HEAD 2>/dev/null || date -u +%Y%m%d%H%M%S)"
  IMAGE="$ACCOUNT_ID.dkr.ecr.$REGION.amazonaws.com/$ECR_REPO:$tag"
  if (( DRY_RUN )); then
    note "[dry run] would build backend/ with its start-up cache and push it as $IMAGE"
    return 0
  fi
  command -v "$DOCKER_BIN" >/dev/null || die "Docker isn't installed or isn't running. See deploy/README.md."
  sign_in_to_ecr
  PUSH_DOCKER_CONFIG="$TMP/docker" DOCKER_BIN="$DOCKER_BIN" "$BUILD_IMAGE" "$IMAGE"
  ok "Pushed $IMAGE"
}

# Reads postgresql://user:password@host/database (from DATABASE_URL, or typed without showing it).
ask_database() {
  local address="${DATABASE_URL:-}"
  if [[ -z "$address" ]]; then
    say "    Paste the Neon connection string (Sydney, PostgreSQL 18, connection pooling off). It isn't shown,"
    say "    and is kept only in the function's settings."
    read -r -s -p "    Connection string: " address || true
    printf '\n'
  fi
  [[ "$address" =~ ^postgres(ql)?://([^:/@]+):([^@/]+)@([^/@?:]+)(:[0-9]+)?/([^?]+)(\?.*)?$ ]] \
    || die "that isn't a connection string like postgresql://user:password@host/database"
  DB_USER="${BASH_REMATCH[2]}"; DB_PASSWORD="${BASH_REMATCH[3]}"; DB_HOST="${BASH_REMATCH[4]}"
  DB_PORT="${BASH_REMATCH[5]#:}"; DB_NAME="${BASH_REMATCH[6]}"
  [[ "$DB_HOST" != *-pooler.* ]] || die "that is the pooled address. In Neon, switch connection pooling off and copy it again."
  DB_USER="$(printf '%b' "${DB_USER//%/\\x}")"
  DB_PASSWORD="$(printf '%b' "${DB_PASSWORD//%/\\x}")"
  confirm "    Use database $DB_NAME on $DB_HOST? Its tables are created when the function first starts." \
    || die "Stopped. The function wasn't made."
}

make_public() {
  local policy
  if ! exists lambda get-function-url-config --function-name "$FUNCTION"; then
    aws_write lambda create-function-url-config --function-name "$FUNCTION" --auth-type NONE >/dev/null; fi
  policy="$(aws_read lambda get-policy --function-name "$FUNCTION" 2>/dev/null || true)"
  # A public address needs both permissions; the second only works through that address. The function
  # still refuses everything that doesn't come through Amplify (EdgeRequestFilter).
  if ! grep -q public-url <<<"$policy"; then
    aws_write lambda add-permission --function-name "$FUNCTION" --statement-id public-url \
      --action lambda:InvokeFunctionUrl --principal '*' --function-url-auth-type NONE >/dev/null; fi
  if ! grep -q public-invoke <<<"$policy"; then
    aws_write lambda add-permission --function-name "$FUNCTION" --statement-id public-invoke \
      --action lambda:InvokeFunction --principal '*' --invoked-via-function-url >/dev/null; fi
}

updated() { wait_for "$FUNCTION" .LastUpdateStatus Successful lambda get-function-configuration --function-name "$FUNCTION"; }

ensure_function() {
  step "Lambda function $FUNCTION (2 GB, x86_64)"
  if (( FUNCTION_EXISTED )); then
    ok "Already exists; its settings are left as they are"
    if (( NEW_IMAGE )); then
      aws_write lambda update-function-code --function-name "$FUNCTION" --image-uri "$IMAGE" >/dev/null
      updated
    fi
  elif (( DRY_RUN )); then
    note "[dry run] would ask for the Neon connection string and create $FUNCTION from the image,"
    note "with a new secret path for Amplify, and give it a public address that only Amplify can use"
    return 0
  else
    ask_database
    SECRET="$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')"
    # From a private file, because it holds the password and the secret.
    DB_HOST="$DB_HOST" DB_PORT="${DB_PORT:-5432}" DB_NAME="$DB_NAME" DB_USER="$DB_USER" DB_PASSWORD="$DB_PASSWORD" \
      SECRET="$SECRET" jq -n --arg role "arn:aws:iam::$ACCOUNT_ID:role/$FUNCTION_ROLE" --arg image "$IMAGE" \
      --arg app "$APP" --arg bucket "$BUCKET" \
      '{Role: $role, PackageType: "Image", Code: {ImageUri: $image}, Architectures: ["x86_64"],
        MemorySize: 2048, Timeout: 90, Description: "CookNote backend (Spring Boot)", Tags: {app: $app},
        Environment: {Variables: {
          SPRING_PROFILES_ACTIVE: "lambda",
          COOKNOTE_DB_HOST: env.DB_HOST, COOKNOTE_DB_PORT: env.DB_PORT, COOKNOTE_DB_NAME: env.DB_NAME,
          COOKNOTE_DB_USERNAME: env.DB_USER, COOKNOTE_DB_PASSWORD: env.DB_PASSWORD,
          COOKNOTE_S3_BUCKET: $bucket, COOKNOTE_EDGE_SECRET: env.SECRET,
          AWS_LWA_PASS_THROUGH_PATH: ("/" + env.SECRET + "/internal/daily")}}}' > "$TMP/function.json"
    local i
    for ((i = 0; i < 12; i++)); do   # a new role takes a few seconds to be usable
      awscli lambda create-function --function-name "$FUNCTION" --cli-input-json "file://$TMP/function.json" \
        >/dev/null 2>"$TMP/create.err" && break
      grep -q 'cannot be assumed' "$TMP/create.err" || die "couldn't create $FUNCTION: $(cat "$TMP/create.err")"
      sleep 5
    done
    (( i < 12 )) || die "Lambda still can't use the role $FUNCTION_ROLE. Run this again in a minute."
    rm -f "$TMP/function.json"
    ok "Created"
    wait_for "$FUNCTION" .Configuration.State Active lambda get-function --function-name "$FUNCTION"
  fi
  make_public
  if [[ -z "$(aws_read logs describe-log-groups --log-group-name-prefix "/aws/lambda/$FUNCTION" \
      | jq -r --arg g "/aws/lambda/$FUNCTION" '.logGroups[] | select(.logGroupName == $g) | .logGroupName')" ]]; then
    aws_write logs create-log-group --log-group-name "/aws/lambda/$FUNCTION"; fi
  aws_write logs put-retention-policy --log-group-name "/aws/lambda/$FUNCTION" --retention-in-days 30
}

ensure_schedule() {
  step "Daily task at 21:00 UTC: expired sessions, photo clean-up"
  ensure_role "$SCHEDULER_ROLE" "$(trust scheduler.amazonaws.com)" start-daily-task \
    "$(render_policy "$POLICY_DIR/scheduler-policy.json")"
  if exists scheduler get-schedule --name "$SCHEDULE"; then ok "Schedule $SCHEDULE already exists"; return 0; fi
  jq -n --arg arn "arn:aws:lambda:$REGION:$ACCOUNT_ID:function:$FUNCTION" \
    --arg role "arn:aws:iam::$ACCOUNT_ID:role/$SCHEDULER_ROLE" \
    '{Arn: $arn, RoleArn: $role, Input: "{\"source\":\"cooknote.daily\"}", RetryPolicy: {MaximumRetryAttempts: 2}}' \
    > "$TMP/target.json"
  local i
  for ((i = 0; i < 12; i++)); do   # the same wait for a new role
    if (( DRY_RUN )); then aws_write scheduler create-schedule --name "$SCHEDULE"; break; fi
    awscli scheduler create-schedule --name "$SCHEDULE" --schedule-expression "$DAILY_CRON" \
      --schedule-expression-timezone UTC --flexible-time-window Mode=OFF --target "file://$TMP/target.json" \
      >/dev/null 2>"$TMP/schedule.err" && break
    grep -qi 'role' "$TMP/schedule.err" || die "couldn't create the schedule: $(cat "$TMP/schedule.err")"
    sleep 5
  done
  (( i < 12 )) || die "EventBridge Scheduler still can't use the role $SCHEDULER_ROLE. Run this again in a minute."
  ok "Schedule $SCHEDULE created"
}

app_id() { aws_read amplify list-apps --max-results 100 | jq -r --arg n "$AMPLIFY_APP" '[.apps[] | select(.name == $n)][0].appId // empty'; }

function_url() { aws_read lambda get-function-url-config --function-name "$FUNCTION" | jq -r '.FunctionUrl | rtrimstr("/")'; }

read_secret() {
  SECRET="$(aws_read lambda get-function-configuration --function-name "$FUNCTION" \
    | jq -r '.Environment.Variables.COOKNOTE_EDGE_SECRET // empty')"
}

ensure_amplify() {
  step "Amplify app $AMPLIFY_APP: the screens, and /api sent on to the function"
  local id
  id="$(app_id)"
  if [[ -z "$id" ]]; then
    aws_write amplify create-app --name "$AMPLIFY_APP" --platform WEB --tags "app=$APP" >/dev/null
    (( DRY_RUN )) && { note "[dry run] would add the /api rewrite, the page rule and the security headers"; return 0; }
    id="$(app_id)"
    ok "Created"
  else ok "Already exists"; fi
  if (( FUNCTION_EXISTED || !DRY_RUN )); then
    [[ -n "$SECRET" ]] || read_secret
    [[ -n "$SECRET" ]] || die "the function has no COOKNOTE_EDGE_SECRET, so Amplify can't be pointed at it"
    # From a private file, because the rewrite holds the secret. The second rule sends every address
    # that isn't a file to index.html, so links into the app work.
    SECRET="$SECRET" jq -n --arg api "$(function_url)" --rawfile headers "$POLICY_DIR/amplify-headers.yml" \
      '{customRules: [
          {source: "/api/<*>", target: ($api + "/" + env.SECRET + "/api/<*>"), status: "200"},
          {source: "</^[^.]+$|\\.(?!(css|gif|ico|jpg|jpeg|js|json|map|png|svg|ttf|txt|webmanifest|webp|woff|woff2|xml)$)([^.]+$)/>",
           target: "/index.html", status: "200"}],
        customHeaders: $headers}' > "$TMP/rules.json"
    aws_write amplify update-app --app-id "$id" --cli-input-json "file://$TMP/rules.json" >/dev/null
    rm -f "$TMP/rules.json"
    ok "Rewrite, page rule and security headers set"
  fi
  if ! exists amplify get-branch --app-id "$id" --branch-name "$BRANCH"; then
    aws_write amplify create-branch --app-id "$id" --branch-name "$BRANCH" --stage PRODUCTION >/dev/null; fi
  APP_ID="$id"
}

ensure_deploy_role() {
  step "Role for GitHub Actions: push the image, update the function, upload the screens"
  local provider="arn:aws:iam::$ACCOUNT_ID:oidc-provider/$GITHUB_OIDC" trust_policy
  if ! aws_read iam list-open-id-connect-providers | jq -e --arg p "$provider" '.OpenIDConnectProviderList[] | select(.Arn == $p)' >/dev/null; then
    aws_write iam create-open-id-connect-provider --url "https://$GITHUB_OIDC" --client-id-list sts.amazonaws.com >/dev/null
    ok "GitHub sign-in to AWS added"
  fi
  # Only this repository's master branch, or its production environment, can use the role.
  trust_policy="$(jq -c -n --arg p "$provider" --arg repo "$GITHUB_REPO" --arg aud "$GITHUB_OIDC:aud" --arg sub "$GITHUB_OIDC:sub" \
    '{Version: "2012-10-17", Statement: [{Effect: "Allow", Principal: {Federated: $p},
      Action: "sts:AssumeRoleWithWebIdentity",
      Condition: {StringEquals: {($aud): "sts.amazonaws.com"},
                  StringLike: {($sub): ["repo:\($repo):ref:refs/heads/master", "repo:\($repo):environment:production"]}}}]}')"
  ensure_role "$DEPLOY_ROLE" "$trust_policy" deploy \
    "$(render_policy "$POLICY_DIR/github-deploy-policy.json" "${APP_ID:-YOUR-AMPLIFY-APP-ID}")"
}

ensure_github() {
  step "GitHub settings for the Deploy (serverless) workflow"
  local site="https://$BRANCH.${APP_ID:-APP-ID}.amplifyapp.com"
  local -a names=(SERVERLESS_ROLE_ARN SERVERLESS_REGION SERVERLESS_FUNCTION SERVERLESS_ECR_REPOSITORY
    SERVERLESS_AMPLIFY_APP_ID SERVERLESS_SITE_URL)
  local -a values=("arn:aws:iam::$ACCOUNT_ID:role/$DEPLOY_ROLE" "$REGION" "$FUNCTION" "$ECR_REPO"
    "${APP_ID:-APP-ID}" "$site")
  local i
  if (( DRY_RUN )); then note "[dry run] would set ${names[*]}"; return 0; fi
  for i in "${!names[@]}"; do
    if (( GITHUB )); then
      "$GH_BIN" variable set "${names[$i]}" --body "${values[$i]}" --repo "$GITHUB_REPO" </dev/null
    else
      (( i == 0 )) && note "In GitHub, Settings > Secrets and variables > Actions > Variables (or sign in with: gh auth login):"
      note "  ${names[$i]}  ${values[$i]}"
    fi
  done
  (( GITHUB )) && ok "Set ${names[*]}"
  return 0
}

summary() {
  step "Next"
  note "1. Upload the screens: in GitHub, Actions > Deploy (serverless) > Run workflow (on master)."
  note "2. Try the site at https://$BRANCH.${APP_ID:-APP-ID}.amplifyapp.com (the first page after a quiet spell takes about 10 s)."
  note "3. Connect the site's address: ./serverless.sh --domain, then add the records it prints in Cloudflare."
}

# ---- the site's address ----

connect_domain() {
  step "Connect $DOMAIN to Amplify"
  local id prefix="${DOMAIN%."$DNS_ZONE"}" association
  [[ "$prefix" != "$DOMAIN" ]] || die "DOMAIN $DOMAIN isn't under DNS_ZONE $DNS_ZONE"
  id="$(app_id)"
  [[ -n "$id" ]] || die "there's no Amplify app $AMPLIFY_APP yet. Run ./serverless.sh first."
  if ! exists amplify get-domain-association --app-id "$id" --domain-name "$DNS_ZONE"; then
    aws_write amplify create-domain-association --app-id "$id" --domain-name "$DNS_ZONE" \
      --sub-domain-settings "prefix=$prefix,branchName=$BRANCH" >/dev/null
    ok "Asked Amplify for a certificate for $DOMAIN (only $prefix; nothing else in $DNS_ZONE changes)"
  fi
  (( DRY_RUN )) && return 0
  association="$(aws_read amplify get-domain-association --app-id "$id" --domain-name "$DNS_ZONE")"
  note "Status: $(jq -r '.domainAssociation.domainStatus' <<<"$association")"
  note "Add these in Cloudflare, DNS only (grey cloud), not proxied:"
  jq -r '.domainAssociation.certificateVerificationDNSRecord // empty | "  1. certificate check: " + .' <<<"$association"
  jq -r '.domainAssociation.subDomains[]?.dnsRecord // empty | "  2. the site (replaces the A record): " + .' <<<"$association"
  note "Record 1 can go in now. Record 2 moves visitors from the Lightsail server to Amplify: add it when"
  note "you switch, in place of the A record for $DOMAIN. Run this again to see the status."
}

preflight
if [[ "$MODE" == domain ]]; then
  connect_domain
  exit 0
fi
ensure_function_role
ensure_repository
ensure_image
ensure_function
ensure_schedule
ensure_amplify
ensure_deploy_role
ensure_github
summary
