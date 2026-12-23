#!/usr/bin/env bash
# Tests the deploy scripts against a pretend AWS account, server and GitHub CLI (test/fake-*).
# Nothing reaches AWS, a server or GitHub.
#   bash deploy/test/run-tests.sh
# Needs bash, jq and python3; runs shellcheck too if it's installed. If the real AWS CLI is installed,
# it also checks that every command the scripts sent is one the CLI accepts (offline, see the end).
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SCRIPTS="$(cd "$HERE/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

export AWS_BIN="$HERE/fake-aws" FAKE_AWS_STATE="$WORK/state.json" FAKE_AWS_LOG="$WORK/calls.log"
export KEY_DIR="$WORK/keys" CLOUDFLARE_API_TOKEN=""
export SSH_BIN="$HERE/fake-ssh" FAKE_SSH_DIR="$WORK/server" FAKE_SSH_LOG="$WORK/ssh.log"
export GH_BIN="$HERE/fake-gh" FAKE_GH_LOG="$WORK/gh.log"
mkdir -p "$KEY_DIR"
chmod +x "$AWS_BIN" "$SSH_BIN" "$GH_BIN"

passed=0
pass() { passed=$((passed + 1)); printf '  ok  %s\n' "$*"; }
fail() { printf '  FAIL %s\n' "$*" >&2; exit 1; }
state() { jq -r "$1" "$FAKE_AWS_STATE"; }
calls() { wc -l < "$FAKE_AWS_LOG" | tr -d ' '; }
writes_since() { tail -n +"$(($1 + 1))" "$FAKE_AWS_LOG" \
  | grep -cE '"(create|put|attach|allocate|delete|release|detach|stop|add|remove|tag|update|start)-' || true; }
run() { "$@" > "$WORK/out.txt" 2>&1 || { cat "$WORK/out.txt" >&2; fail "$* exited with an error"; }; }
run_fails() { if "$@" > "$WORK/out.txt" 2>&1; then cat "$WORK/out.txt" >&2; fail "$* should have stopped"; fi; }
said() { grep -q -- "$1" "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "expected output: $1"; }; }

echo "shellcheck"
if command -v shellcheck >/dev/null; then
  # Warnings and errors fail the run; style notes (info) don't.
  (cd "$SCRIPTS" && shellcheck -x -s bash --severity=warning ./*.sh server/*.sh proof/*.sh test/run-tests.sh) \
    || fail "shellcheck found problems"
  pass "no warnings"
else
  echo "  (skipped, shellcheck isn't installed)"
fi

echo "setup.sh on an empty account"
before="$(calls 2>/dev/null || echo 0)"
run "$SCRIPTS/setup.sh" --dry-run
[[ ! -f "$FAKE_AWS_STATE" || "$(state '.buckets | length')" == 0 ]] || fail "dry run created a bucket"
[[ "$(writes_since "$before")" == 0 ]] || fail "dry run sent a write call"
[[ ! -s "$FAKE_GH_LOG" ]] || fail "dry run called GitHub"
said "\[dry run\] aws lightsail create-instances"
said "Plan small_3_2: 2.0 GB memory"
said "bundle-id small_3_2"
said "once the server exists, server.sh installs Docker"
pass "--dry-run changes nothing and shows the creates"

# A plan id that the Region doesn't offer stops before anything is created.
before="$(calls)"
BUNDLE=small_3_0 run_fails "$SCRIPTS/setup.sh" --dry-run
said "no plan called small_3_0"
pass "picks the cheapest active 2 GB Linux plan with IPv4, and a missing plan id stops the run"

# No ACME_EMAIL and no terminal to ask on: it builds AWS, installs Docker, then stops before .env.
run_fails "$SCRIPTS/setup.sh" --yes
[[ "$(state '.buckets["cooknote-nikhil"] != null')" == true ]] || fail "no bucket"
[[ "$(state '.users["cooknote-app"].policies[0]')" == *":policy/cooknote-app-s3" ]] || fail "app policy not attached"
[[ "$(state '.instances.cooknote.state')" == running ]] || fail "server not running"
[[ "$(state '.instances.cooknote.ports | join(",")')" == "22,80,443" ]] || fail "ports wrong"
[[ "$(state '.ips["cooknote-ip"].attachedTo')" == cooknote ]] || fail "static IP not attached"
pass "creates bucket, app user and policy, server, ports and attached static IP"
bucket='.buckets["cooknote-nikhil"]'
[[ "$(state "$bucket.versioning")" == Enabled ]] || fail "bucket versioning isn't on"
[[ "$(state "$bucket.public_access_block | [.BlockPublicAcls, .IgnorePublicAcls, .BlockPublicPolicy, .RestrictPublicBuckets] | join(\",\")")" \
  == true,true,true,true ]] || fail "not all four public-access blocks are on"
[[ "$(state "$bucket.lifecycle" | jq -S -c .)" == "$(jq -S -c . "$SCRIPTS/aws/bucket-lifecycle.json")" ]] \
  || fail "the bucket's lifecycle isn't deploy/aws/bucket-lifecycle.json"
[[ "$(state "$bucket.policy // \"none\"")" == none ]] || fail "the bucket has a policy"
! grep -q '"put-bucket-policy"' "$FAKE_AWS_LOG" || fail "setup tried to set a bucket policy"
want_policy="$(sed 's/YOUR-BUCKET-NAME/cooknote-nikhil/g' "$SCRIPTS/aws/app-user-policy.json" | jq -S -c .)"
[[ "$(state '.policies["cooknote-app-s3"].versions[-1]' | jq -S -c .)" == "$want_policy" ]] \
  || fail "the app user's policy isn't deploy/aws/app-user-policy.json"
pass "the bucket is private (four blocks, no policy), versioned and has the lifecycle; the app policy matches its file"
jq -e 'select(.args[:3] == ["secret","set","DEPLOY_KNOWN_HOSTS"] and (.stdin | contains("203.0.113.10 ssh-ed25519 AAAAC3NzaFAKEKEY")))' \
  "$FAKE_GH_LOG" >/dev/null || fail "DEPLOY_KNOWN_HOSTS not set from AWS's host key"
jq -e 'select(.args[:3] == ["variable","set","DEPLOY_HOST"])' "$FAKE_GH_LOG" >/dev/null || fail "DEPLOY_HOST not set"
pass "sets the GitHub deploy settings when the GitHub CLI is signed in"
[[ -e "$FAKE_SSH_DIR/docker" ]] || fail "install.sh didn't run"
said "set ACME_EMAIL"
[[ ! -e "$FAKE_SSH_DIR/env" ]] || fail "wrote .env without ACME_EMAIL"
[[ "$(state '.users["cooknote-app"].keys | length')" == 0 ]] || fail "made an app key it didn't use"
pass "installs Docker, then stops before .env when ACME_EMAIL is missing and it can't ask"

export ACME_EMAIL=owner@example.com
before="$(calls)"; ssh_before="$(wc -l < "$FAKE_SSH_LOG")"
run "$SCRIPTS/server.sh" --dry-run
[[ "$(writes_since "$before")" == 0 ]] || fail "dry run sent a write call to AWS"
[[ "$(tail -n +"$((ssh_before + 1))" "$FAKE_SSH_LOG" | jq -s 'map(select(.stdin | contains("# probe") | not)) | length')" == 0 ]] \
  || fail "dry run ran more than the read-only check on the server"
said "\[dry run\] write .env"
pass "server.sh --dry-run only looks at the server"

before="$(calls)"
run "$SCRIPTS/setup.sh" --yes
[[ "$(grep -cE '"create-(bucket|user|instances|policy)"|"allocate-static-ip"' <(tail -n +"$((before + 1))" "$FAKE_AWS_LOG"))" == 0 ]] \
  || fail "second run created AWS resources again"
env_file="$FAKE_SSH_DIR/env"
for want in '^COOKNOTE_S3_BUCKET=cooknote-nikhil$' '^COOKNOTE_S3_REGION=ap-southeast-2$' '^ACME_EMAIL=owner@example.com$' \
  '^AWS_SECRET_ACCESS_KEY=fake-secret' '^# database password: made with openssl on the server$' \
  '^# bootstrap password: made with openssl on the server$' '^COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true$' \
  '^COOKNOTE_ADMIN_BOOTSTRAP_USERNAME=cook_admin$' '^IMAGE_REGISTRY=ghcr.io/nikhil-amin$' '^APP_DOMAIN=cooknote.nikhilamin.com$'; do
  grep -q "$want" "$env_file" || { cat "$env_file" >&2; fail ".env has no line like $want"; }
done
[[ "$(state '.users["cooknote-app"].keys | length')" == 1 ]] || fail "the app should have exactly one key"
! grep -q fake-secret "$WORK/out.txt" || fail "secret printed to the screen"
said "FIRST ADMINISTRATOR PASSWORD (shown once"
# Nothing secret may be in a command line: the access key and the administrator password are made
# or sent through standard input only.
[[ "$(jq -s 'map(select(.cmd | test("fake-secret|fake-admin-password"))) | length' "$FAKE_SSH_LOG")" == 0 ]] \
  || fail "a secret appeared in an SSH command line"
! grep -q 'fake-admin-password' "$FAKE_SSH_DIR/env" || fail "the administrator password was sent from this computer"
[[ -z "$(find "$KEY_DIR" -type f)" ]] || fail "saved something on this computer"
pass "running it again picks up where it stopped: .env with a new key, which goes only to the server"
grep -q ' cooknote-deploy$' "$FAKE_SSH_DIR/authorized_keys" || fail "deploy key not in authorized_keys"
jq -e 'select(.args[:3] == ["secret","set","DEPLOY_SSH_KEY"] and (.stdin | contains("PRIVATE KEY")))' \
  "$FAKE_GH_LOG" >/dev/null || fail "DEPLOY_SSH_KEY not set in GitHub"
# shellcheck disable=SC2016  # a literal $HOME, as cron sees it
grep -q '^0 21 \* \* \* $HOME/cooknote/backup-db.sh' "$FAKE_SSH_DIR/cron" || fail "no backup in cron"
[[ "$(jq -s 'map(select(.args[:3] == ["workflow","run","deploy.yml"])) | length' "$FAKE_GH_LOG")" == 1 ]] \
  || fail "deploy not started exactly once"
said "Nothing on the server or in GitHub"
pass "adds the deploy key (private half only to GitHub), the backup cron line, and starts the deploy"

before="$(calls)"; ssh_before="$(wc -l < "$FAKE_SSH_LOG")"; gh_before="$(wc -l < "$FAKE_GH_LOG")"
echo 'ssh-ed25519 AAAAOTHER someone-else' >> "$FAKE_SSH_DIR/authorized_keys"
run "$SCRIPTS/setup.sh" --yes
[[ "$(grep -cE '"create-(bucket|user|instances|policy|access-key)"|"allocate-static-ip"' <(tail -n +"$((before + 1))" "$FAKE_AWS_LOG"))" == 0 ]] \
  || fail "third run created something again"
[[ "$(wc -l < "$FAKE_SSH_LOG")" == "$((ssh_before + 1))" ]] || fail "changed the server on a third run"
! tail -n +"$((gh_before + 1))" "$FAKE_GH_LOG" | grep -q '"workflow"' || fail "started a deploy with nothing changed"
said "Already there; left as it is"
pass "running it again when everything is there changes nothing and doesn't deploy"

# --ai: only the AI lines change; the key goes through standard input, never a command line.
printf 'openai\nllama-model\nhttps://ai.example.com/v1\nExample AI\nSECRET-AI-KEY-123\n' \
  | SERVER_AI_STDIN=1 run "$SCRIPTS/server.sh" --ai --yes
for want in '^COOKNOTE_ANALYZER=openai$' '^COOKNOTE_AI_MODEL=llama-model$' '^COOKNOTE_AI_BASE_URL=https://ai.example.com/v1$' \
  '^COOKNOTE_AI_PROVIDER_NAME=Example AI$' '^COOKNOTE_AI_API_KEY=SECRET-AI-KEY-123$' \
  '^COOKNOTE_S3_BUCKET=cooknote-nikhil$' '^AWS_SECRET_ACCESS_KEY=fake-secret'; do
  grep -q "$want" "$FAKE_SSH_DIR/env" || { cat "$FAKE_SSH_DIR/env" >&2; fail ".env has no line like $want after --ai"; }
done
[[ "$(grep -c '^COOKNOTE_ANALYZER=' "$FAKE_SSH_DIR/env")" == 1 ]] || fail "--ai duplicated the analyzer line"
[[ -e "$FAKE_SSH_DIR/backend-restarted" ]] || fail "--ai didn't restart the backend"
[[ "$(jq -s 'map(select(.cmd | contains("SECRET-AI-KEY-123"))) | length' "$FAKE_SSH_LOG")" == 0 ]] \
  || fail "the AI key appeared in an SSH command line"
! grep -q 'SECRET-AI-KEY-123' "$WORK/out.txt" || fail "the AI key was printed"
printf '\n' | SERVER_AI_STDIN=1 run "$SCRIPTS/server.sh" --ai --yes
grep -q '^COOKNOTE_ANALYZER=$' "$FAKE_SSH_DIR/env" || fail "an empty answer should switch analysis off"
! grep -q 'COOKNOTE_AI_API_KEY' "$FAKE_SSH_DIR/env" || fail "the AI key stayed after switching off"
pass "--ai replaces only the AI lines, never passes the key as an argument, and Enter switches analysis off"

FAKE_GH_SIGNED_OUT=1 run "$SCRIPTS/server.sh" --yes --new-deploy-key
[[ "$(grep -c ' cooknote-deploy$' "$FAKE_SSH_DIR/authorized_keys")" == 1 ]] || fail "old deploy key kept"
grep -q someone-else "$FAKE_SSH_DIR/authorized_keys" || fail "removed someone else's key"
deploy_file="$(ls "$KEY_DIR"/cooknote-deploy-key-*)"
[[ "$(stat -c %a "$deploy_file")" == 600 ]] || fail "deploy key file isn't private"
said "Run the Deploy workflow from the Actions tab"
rm -f "$deploy_file"
pass "--new-deploy-key replaces only the deploy key; with GitHub signed out it saves a private file"

gh_before="$(wc -l < "$FAKE_GH_LOG")"
run "$SCRIPTS/setup.sh" --yes --no-github
said "variable DEPLOY_HOST"
[[ "$(wc -l < "$FAKE_GH_LOG")" == "$gh_before" ]] || fail "--no-github still called GitHub"
pass "--no-github prints the GitHub settings instead"

rm -f "$FAKE_SSH_DIR/env"
"$AWS_BIN" --region ap-southeast-2 --output json iam delete-access-key --user-name cooknote-app --access-key-id "$(state '.users["cooknote-app"].keys[0]')"
before="$(calls)"
FAKE_SSH_FAIL_ENV=1 run_fails "$SCRIPTS/server.sh" --yes
said "the new access key was deleted again"
[[ "$(state '.users["cooknote-app"].keys | length')" == 0 ]] || fail "left an extra key behind"
grep -q '"delete-access-key"' <(tail -n +"$((before + 1))" "$FAKE_AWS_LOG") || fail "didn't delete the unused key"
pass "deletes the new key again if .env can't be written"
"$AWS_BIN" --region ap-southeast-2 --output json iam create-access-key --user-name cooknote-app >/dev/null
"$AWS_BIN" --region ap-southeast-2 --output json iam create-access-key --user-name cooknote-app >/dev/null
run_fails "$SCRIPTS/server.sh" --yes
said "already has 2 access keys"
pass "stops when the app user already has 2 keys"
"$AWS_BIN" --region ap-southeast-2 --output json iam delete-access-key --user-name cooknote-app --access-key-id "$(state '.users["cooknote-app"].keys[0]')"
run "$SCRIPTS/server.sh" --yes

echo "access.sh"
KEY_DIR="$SCRIPTS" run_fails "$SCRIPTS/access.sh" grant zoe --yes
said "KEY_DIR is inside the repository"
[[ "$(state '.users["cooknote-zoe"].keys // [] | length')" == 0 ]] || fail "made a key it couldn't save"
run "$SCRIPTS/access.sh" revoke zoe --yes
pass "refuses to save a key inside the repository, before making one"

run "$SCRIPTS/access.sh" grant ravi --yes
[[ "$(state '.users["cooknote-ravi"].groups | join(",")')" == cooknote-viewers ]] || fail "ravi not a viewer"
[[ "$(state '.users["cooknote-ravi"].path')" == /cooknote-people/ ]] || fail "wrong path"
[[ "$(state '.groups["cooknote-operators"].policies | length')" == 2 ]] || fail "operators should have 2 policies"
ls "$KEY_DIR"/cooknote-ravi-access-key-*.csv >/dev/null || fail "no key file for ravi"
pass "grant makes a viewer with a key"

run "$SCRIPTS/access.sh" grant ravi operator --yes
[[ "$(state '.users["cooknote-ravi"].groups | join(",")')" == cooknote-operators ]] || fail "not moved to operators"
[[ "$(state '.users["cooknote-ravi"].keys | length')" == 1 ]] || fail "should keep one key"
pass "grant again changes the level and keeps the key"

run "$SCRIPTS/access.sh" list
said "ravi: operator; key ending"
pass "list shows level and key"

run_fails "$SCRIPTS/access.sh" grant app --yes
run_fails "$SCRIPTS/access.sh" grant 'Bad Name' --yes
pass "refuses the app's name and bad names"

before="$(calls)"
run "$SCRIPTS/access.sh" revoke ravi --dry-run
[[ "$(writes_since "$before")" == 0 ]] || fail "dry-run revoke wrote"
run "$SCRIPTS/access.sh" revoke ravi --yes
[[ "$(state '.users["cooknote-ravi"]')" == null ]] || fail "ravi still exists"
[[ "$(state '.users["cooknote-app"] != null')" == true ]] || fail "app user touched"
pass "revoke deletes the person's user and key, and nothing else"

echo "teardown.sh and back"
run "$SCRIPTS/teardown.sh" --dry-run
[[ "$(state '.instances.cooknote.state')" == running ]] || fail "dry run touched the server"
run "$SCRIPTS/teardown.sh" --yes
[[ "$(state '.instances | length')" == 0 ]] || fail "server still there"
[[ "$(state '.ips | length')" == 0 ]] || fail "static IP not released"
snap="$(state '.snapshots | keys[0]')"
[[ "$snap" == cooknote-* ]] || fail "no snapshot"
grep -q '"stop-instance"' "$FAKE_AWS_LOG" || fail "didn't stop before the snapshot"
[[ "$(state '.buckets | length')" == 1 && "$(state '.users | length')" == 1 ]] || fail "pause removed the bucket or app user"
said "it uses the newest snapshot, $snap"
jq -e 'select(.args[:3] == ["variable","delete","DEPLOY_HOST"])' "$FAKE_GH_LOG" >/dev/null || fail "DEPLOY_HOST not cleared"
pass "pause stops, snapshots, deletes the server, releases the IP, clears DEPLOY_HOST, keeps data"

gh_before="$(wc -l < "$FAKE_GH_LOG")"
run "$SCRIPTS/setup.sh" --yes
[[ "$(state '.instances.cooknote.from')" == "$snap" ]] || fail "not restored from the newest snapshot"
[[ "$(state '.ips["cooknote-ip"].attachedTo')" == cooknote ]] || fail "IP not attached after restore"
said "From snapshot $snap"
tail -n +"$((gh_before + 1))" "$FAKE_GH_LOG" | grep -q '"workflow"' || fail "no deploy after the restore"
pass "setup.sh brings it back from the newest snapshot, with a new static IP, and deploys"

echo "status.sh"
before="$(calls)"
run "$SCRIPTS/status.sh"
[[ "$(writes_since "$before")" == 0 ]] || fail "status sent a write call"
said "photos/:"
said "backups/:"
pass "status changes nothing and counts photos and backups"

run_fails "$SCRIPTS/setup.sh" --dry-run --from-snapshot no-such-snapshot --fresh
pass "--from-snapshot and --fresh can't be used together"

printf 'no\n' | run_fails "$SCRIPTS/teardown.sh" --yes --no-snapshot
[[ "$(state '.instances | length')" == 1 ]] || fail "deleted without the typed name"
pass "--no-snapshot needs the server's name typed"

echo "teardown.sh --everything"
run "$SCRIPTS/access.sh" grant mia --yes
printf 'cooknote\nnope\ncooknote-app\n' > "$WORK/answers"
run "$SCRIPTS/teardown.sh" --yes --everything < "$WORK/answers"
[[ "$(state '.snapshots | length')" == 0 ]] || fail "snapshots kept"
[[ "$(state '.buckets | length')" == 1 ]] || fail "bucket deleted without typing its name"
[[ "$(state '.users | length')" == 0 && "$(state '.groups | length')" == 0 ]] || fail "users or groups left"
[[ "$(state '.policies | length')" == 0 ]] || fail "policies left"
pass "deletes only what was confirmed by typing; removes people, groups and policies"
printf 'cooknote-nikhil\n' | run "$SCRIPTS/teardown.sh" --yes --everything
[[ "$(state '.buckets | length')" == 0 ]] || fail "bucket not deleted"
grep -q '"delete-objects"' "$FAKE_AWS_LOG" || fail "the versioned bucket wasn't emptied version by version"
! grep -q '"rm"' "$FAKE_AWS_LOG" || fail "used a plain s3 rm on a versioned bucket"
pass "bucket goes only after its name is typed, and every version and delete marker is removed first"

run "$SCRIPTS/status.sh"
said "No server called cooknote"
pass "status works on an empty account"

echo "someone else's AWS account, from scratch, with a settings file"
export FAKE_AWS_STATE="$WORK/state2.json" FAKE_SSH_DIR="$WORK/server2"
printf 'BUCKET=taken-name\n' > "$WORK/settings.env"
AWS_SETTINGS="$WORK/settings.env" run_fails "$SCRIPTS/setup.sh" --yes
said "already used by another AWS account"
pass "a bucket name someone else owns stops with a clear message"
cat > "$WORK/settings.env" <<'SETTINGS'
# a friend's copy
REGION=eu-west-2
BUCKET="cooknote-friend"   # their own name
INSTANCE=fe-server
STATIC_IP=fe-ip
DOMAIN=food.example.com
DNS_ZONE=example.com
SETTINGS
AWS_SETTINGS="$WORK/settings.env" run "$SCRIPTS/setup.sh" --yes
said "Region: eu-west-2"
[[ "$(state '.buckets | keys | join(",")')" == cooknote-friend ]] || fail "wrong bucket"
[[ "$(state '.instances["fe-server"].state')" == running ]] || fail "server not made with their name"
[[ "$(state '.ips["fe-ip"].attachedTo')" == fe-server ]] || fail "IP not attached to their server"
grep -q 'eu-west-2a' "$FAKE_AWS_LOG" || fail "availability zone didn't follow the Region"
said "an A record named food with content"
grep -q '^COOKNOTE_S3_BUCKET=cooknote-friend$' "$FAKE_SSH_DIR/env" || fail "their server's .env doesn't use their bucket"
pass "builds everything from nothing with their own names and Region, server included"
AWS_SETTINGS="$WORK/settings.env" BUCKET=cooknote-other run "$SCRIPTS/setup.sh" --dry-run
said "S3 bucket cooknote-other"
pass "an environment variable wins over the settings file"

echo "helper policies"
for f in people-viewer-policy people-operator-policy; do
  ! grep -q '"s3:' "$SCRIPTS/aws/$f.json" || fail "$f has an S3 permission"
  ! grep -qi 'delete-instance\|DeleteInstance\|iam:\|aws-portal\|billing' "$SCRIPTS/aws/$f.json" || fail "$f is too wide"
done
jq -e '[.Statement[].Action[]] | all(startswith("lightsail:Get"))' "$SCRIPTS/aws/people-viewer-policy.json" >/dev/null \
  || fail "the viewer policy has an action that isn't a read"
jq -e '[.Statement[].Action[]] | sort == ["lightsail:CreateInstanceSnapshot","lightsail:RebootInstance","lightsail:StartInstance","lightsail:StopInstance"]' \
  "$SCRIPTS/aws/people-operator-policy.json" >/dev/null || fail "the operator policy isn't start, stop, reboot and snapshot"
jq -e '.Statement[0].Condition.StringEquals["aws:ResourceTag/app"] == "YOUR-APP-TAG"' "$SCRIPTS/aws/people-operator-policy.json" >/dev/null \
  || fail "the operator policy isn't limited to the app's server"
pass "helper policies hold no S3 permission and match the levels in access.sh"
run "$SCRIPTS/access.sh" grant sam operator --yes
run "$SCRIPTS/access.sh" revoke sam --yes
[[ "$(state '.users["cooknote-sam"]')" == null && "$(state '.users["cooknote-app"] != null')" == true ]] || fail "revoke touched another user"
pass "grant and revoke touch only that helper's user (cooknote-<name> under /cooknote-people/)"

echo "proof.sh (throwaway, feature 016)"
export DOCKER_BIN="$HERE/fake-docker" FAKE_DOCKER_LOG="$WORK/docker.log"
export CURL_BIN="$HERE/fake-curl" FAKE_CURL_LOG="$WORK/curl.log"
chmod +x "$DOCKER_BIN" "$CURL_BIN"
PROOF="$SCRIPTS/proof/proof.sh"
main_state="$FAKE_AWS_STATE"
export FAKE_AWS_STATE="$WORK/proof-state.json"
db='postgresql://proof_owner:s3cret%2Fword@ep-test-1.ap-southeast-2.aws.neon.tech/neondb?sslmode=require'
left() { state '[.roles, .functions, .repos, .apps, .logs] | map(. // {} | length) | add'; }

before="$(calls)"
run "$PROOF" --dry-run </dev/null
[[ "$(writes_since "$before")" == 0 && "$(left)" == 0 ]] || fail "dry run changed something"
[[ ! -e "$FAKE_DOCKER_LOG" && ! -e "$FAKE_CURL_LOG" ]] || fail "dry run used Docker or the network"
said "would create the Lambda function cooknote-proof-api"
said "would create the app cooknote-proof"
pass "--dry-run changes nothing and asks for nothing"

run_fails "$PROOF" <<<"n"
said "Nothing was made"
run_fails "$PROOF" --yes <<<"${db/ep-test-1./ep-test-1-pooler.}"
said "pooled address"
[[ "$(left)" == 0 ]] || fail "made something after a refusal"
pass "answering no, or a pooled address, stops before anything is made"

FAKE_DOCKER_LOGIN=refused run_fails "$PROOF" --yes <<<"$db"
said "couldn't sign Docker in to ECR: error storing credentials"
FAKE_DOCKER_CACHE="x s3cret/word x" run_fails "$PROOF" --yes <<<"$db"
said "the start-up cache holds the database password"
jq -se 'map(select(.args[0] == "push")) == []' "$FAKE_DOCKER_LOG" >/dev/null || fail "pushed an image with the password in it"
: > "$FAKE_DOCKER_LOG"
pass "a refused Docker sign-in says why, and the next run carries on from there"
run "$PROOF" --yes <<<"$db"
jq -se 'map(select(.args[0] == "login" or .args[0] == "push")) | length == 2 and all(.config != null)' "$FAKE_DOCKER_LOG" >/dev/null \
  || fail "the ECR sign-in went to Docker's usual store"
jq -se 'map(select(.args[0] == "login"))[-1].stdin == "fake-ecr-password"' "$FAKE_DOCKER_LOG" >/dev/null || fail "wrong ECR password"
[[ ! -e "$(jq -rs 'map(select(.args[0] == "login"))[-1].config' "$FAKE_DOCKER_LOG")" ]] || fail "the ECR sign-in was left behind"
! grep -q s3cret "$WORK/out.txt" || fail "the password was printed"
said "Successfully applied 14 migrations"
said "Nothing failed"
! grep -q 'FAIL' "$WORK/out.txt" || fail "a check failed against a working rewrite"
said "An answer that takes 35 s: status 504"
said "PASS.*replaces a made-up CloudFront-Viewer-Address"
said "PASS.*without the secret is refused"
! grep -q '198.51.100.7' "$WORK/out.txt" || fail "the owner's own address was printed"
api='.functions["cooknote-proof-api"]'
[[ "$(state "$api.Environment.Variables | [.COOKNOTE_DB_PASSWORD, .SPRING_FLYWAY_ENABLED, .SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT] | join(\" \")")" \
  == "s3cret/word false 15000" ]] || fail "the function doesn't have the planned settings"
[[ "$(state "$api.MemorySize")" == 2048 ]] || fail "the backend doesn't have 2 GB"
[[ "$(state '.functions | map(.sids | sort | join(",")) | unique | join(" ")')" == "public-invoke,public-url" ]] || fail "wrong public permissions"
[[ "$(state '.apps[].rules | map(.source) | join(" ")')" == "/api/v1/<*> /api/<*>" ]] || fail "wrong rewrites"
jq -se 'map(select(.args[0] == "run")) | length == 1 and .[0].password == "s3cret/word"' "$FAKE_DOCKER_LOG" >/dev/null \
  || fail "the database wasn't migrated exactly once"
# Without a folder it may write to, the backend doesn't start.
jq -se 'map(select(.args[0] == "run"))[0].args | index("COOKNOTE_PHOTO_STORAGE_DIR=/tmp/photos") != null' "$FAKE_DOCKER_LOG" >/dev/null \
  || fail "the migration run has no photo folder it can write to"
jq -se 'map(select(.args[0] == "build" and (.stdin | contains("-XX:AOTCache=/app/app.aot") and contains("--chmod=644")))) | length == 1' \
  "$FAKE_DOCKER_LOG" >/dev/null || fail "the image doesn't use the start-up cache"
jq -se 'all(.args[0] != "commit")' "$FAKE_DOCKER_LOG" >/dev/null || fail "saved the container, and the password with it"
secret="$(state '.functions["cooknote-proof-echo"].Environment.Variables.EDGE_SECRET')"
[[ ${#secret} == 48 ]] || fail "no secret for the path"
[[ "$(state '.apps[].rules[1].target')" == *"/$secret/api/<*>" ]] || fail "Amplify doesn't send the secret"
pass "makes both functions, the rewrite and the tables, and prints a result for every check"

before="$(calls)"
run "$PROOF" --yes </dev/null
[[ "$(tail -n +"$((before + 1))" "$FAKE_AWS_LOG" | grep -cE '"(create|add|start)-' || true)" == 0 ]] || fail "a second run made something again"
pass "a second run only repeats the checks"

# What the first version of the proof left: no cache, no secret.
state 'del(.functions[].Description, .functions["cooknote-proof-echo"].Environment)' > "$WORK/old.json"
cp "$WORK/old.json" "$FAKE_AWS_STATE"
before="$(calls)"; : > "$FAKE_DOCKER_LOG"
run "$PROOF" --dry-run </dev/null
[[ "$(writes_since "$before")" == 0 && ! -s "$FAKE_DOCKER_LOG" ]] || fail "dry run of the update changed something"
run "$PROOF" --yes </dev/null
[[ "$(state "$api | [.Description, .updates, .Environment.Variables.COOKNOTE_DB_PASSWORD] | join(\" \")")" \
  == "with a Java start-up cache 1 s3cret/word" ]] || fail "the backend function wasn't updated in place"
jq -se 'map(select(.args[0] == "run")) | length == 1 and .[0].password == "s3cret/word"' "$FAKE_DOCKER_LOG" >/dev/null \
  || fail "the update didn't use the function's own database"
said "Nothing failed"
secret2="$(state '.functions["cooknote-proof-echo"].Environment.Variables.EDGE_SECRET')"
[[ ${#secret2} == 48 ]] || fail "the update gave the echo function no secret"
pass "an earlier proof is updated in place, without asking for the database again"

IDLE_MINUTES=0 run "$PROOF" --idle --yes </dev/null
said "First answer from the database after"
said "Init Duration"
[[ "$(state "$api.Timeout")" == 61 ]] || fail "--idle didn't force a cold start"
pass "--idle forces a cold start and times the first answer"

FAKE_REWRITE=trusting run_fails "$PROOF" --yes </dev/null
said "FAIL.*the made-up one arrived"
FAKE_REWRITE=broken REWRITE_WAIT=0 run_fails "$PROOF" --yes </dev/null
said "FAIL.*POST arrives as POST"
said "checks failed"
pass "a rewrite that doesn't work is reported as failed"

# The real log lines hold only file names for the function settings; the files are checked separately.
jq -c .args "$FAKE_DOCKER_LOG" > "$WORK/docker-args.log"
for log in "$FAKE_AWS_LOG" "$FAKE_CURL_LOG" "$WORK/out.txt" "$WORK/docker-args.log"; do
  [[ -s "$log" ]] || fail "nothing to check in $log"
  ! grep -qE 's3cret|fake-ecr-password|fake-upload-signature'"|$secret|$secret2" "$log" || fail "a secret was printed or put in a command line"
done
pass "no secret in any command line or output"

before="$(calls)"
run "$PROOF" --delete --dry-run </dev/null
[[ "$(writes_since "$before")" == 0 && "$(left)" != 0 ]] || fail "--delete --dry-run changed something"
run "$PROOF" --delete --yes </dev/null
[[ "$(left)" == 0 ]] || fail "--delete left something behind"
said "delete the throwaway database"
run "$PROOF" --delete --yes </dev/null
pass "--delete removes everything it made and is safe to run twice"
export FAKE_AWS_STATE="$main_state"

if command -v aws >/dev/null && [[ "${SKIP_CLI_CHECK:-}" != 1 ]]; then
  echo "AWS CLI accepts every command the scripts sent"
  # Each call goes to a closed local port: the CLI checks the options first, then fails to connect.
  # "Could not connect" means the options were fine; anything else means a wrong command or option.
  sort -u "$FAKE_AWS_LOG" > "$WORK/unique.log"
  check_call() {
    local argv err
    mapfile -d '' -t argv < <(jq -j '.[] | ., "\u0000"' <<<"$1")
    [[ "${argv[4]:-}" == s3 || "${argv[3]:-}" == s3 ]] && return 0   # s3 rm/ls are high-level commands
    err="$(AWS_ACCESS_KEY_ID=x AWS_SECRET_ACCESS_KEY=x AWS_MAX_ATTEMPTS=1 \
      timeout 60 aws --endpoint-url http://127.0.0.1:9 "${argv[@]}" 2>&1 >/dev/null || true)"
    grep -q 'Could not connect' <<<"$err" \
      || printf '  rejected: aws %s\n    %s\n' "${argv[*]:4}" "$(head -n 3 <<<"$err")" >> "$WORK/rejected.txt"
  }
  # Several at a time, because starting the CLI is slow.
  at_once="$(nproc 2>/dev/null || echo 4)"; (( at_once <= 8 )) || at_once=8
  while IFS= read -r line; do
    while (( $(jobs -rp | wc -l) >= at_once )); do wait -n || true; done
    check_call "$line" &
  done < "$WORK/unique.log"
  wait
  [[ ! -s "$WORK/rejected.txt" ]] || { cat "$WORK/rejected.txt" >&2; fail "the AWS CLI rejected some commands"; }
  pass "$(wc -l < "$WORK/unique.log" | tr -d ' ') distinct calls accepted"
fi

echo "All $passed checks passed."
