# Quickstart: validating the AWS deployment

Parts A to C need no AWS account and no live AI; they are what the implementation must pass. Part D
is the owner's one-time real run.

## A. Local checks (Windows, PowerShell, Docker running)

| Command | Folder | Proves |
|---|---|---|
| `.\mvnw verify` | `backend/` | The S3 adapter against S3Mock (`S3PhotoStorageIT`). Upload, serve, privacy, delete and sweep with `storage=s3` (`S3PhotoStorageAppIT`). Storage selection and startup messages. Forwarded client address. Rollback start against a newer schema. Plus all existing tests with `storage=local` |
| `npm test`, `npm run lint`, `npm run format:check`, `npm run build` | `frontend/` | Unchanged frontend still passes |

Expected: all green. `S3PhotoStorageAppIT` shows a private photo answering 404 to another user and
to a signed-out visitor, and that S3Mock has no object left after the recipe is deleted.

## B. Deployment script tests (bash: WSL or Git Bash with `jq`)

```bash
bash deploy/test/run-tests.sh
```

Expected: every check passes (see [contracts/deploy-commands.md](contracts/deploy-commands.md),
`test/run-tests.sh`), including:
- a dry run makes no call that changes anything;
- a second setup makes none;
- the bucket gets versioning, a full public-access block and no policy;
- `release.sh` rolls back to the previous tag and exits 1;
- the AI key never appears in any command line the pretend SSH records.

## C. Production images locally (Docker)

```bash
docker build -t cooknote-backend:local backend
docker build -t cooknote-frontend:local frontend
# Simulated provider for the e2e stack, in another terminal:
npm --prefix frontend run e2e:provider
IMAGE_REGISTRY=local IMAGE_TAG=local docker compose \
  -f deploy/server/compose.prod.yml -f deploy/ci/compose.e2e.yml up -d --wait
COOKNOTE_E2E_BASE_URL=http://localhost:8080 npm --prefix frontend run test:e2e
docker compose -f deploy/server/compose.prod.yml -f deploy/ci/compose.e2e.yml down -v
```

Expected:
- All journeys pass against nginx and the backend images.
- The response headers on `/` include the Content-Security-Policy from
  [research.md](research.md) R9.
- `curl -i localhost:8080/swagger-ui.html` returns the app page, not Swagger.
- `docker stats` shows the stack under 1.6 GB.

The same run happens in CI's `e2e` job on every pull request.

## D. Owner's real setup (once, after merge; costs money)

1. In AWS Settings, create the project `cooknote`, turn on MFA, note its account ID.
2. In WSL:
   ```bash
   aws login
   gh auth login
   cd cooknote/deploy
   ```
   Optionally create `settings.env` with `EXPECTED_ACCOUNT=<id>`, and
   `export CLOUDFLARE_API_TOKEN=…`.
3. `./setup.sh --dry-run`. Expected: a list of resources to create, the server's $12 price, and no
   change.
4. `./setup.sh`. Answer:
   - yes to the server;
   - your email;
   - the admin username;
   - Enter at the AI provider question to keep AI off for now.

   Write down the admin password it shows once.
5. When the Deploy workflow finishes:
   - open `https://cooknote.nikhilamin.com`;
   - sign in as the admin and change the password;
   - register a cook, add a recipe with a photo, and check that a second cook can't open the photo
     while the recipe is private.
6. `./setup.sh --dry-run` again. Expected: nothing to do.
7. Run the Monitor workflow from the Actions tab. Expected: green. The backup step is red until the
   first night's backup exists, so run `./backup-db.sh` on the server once to start it.
8. When ready for live AI: `./server.sh --ai`, after the accuracy evaluation (decision 0018).

## Rollback drill (optional, before relying on it)

Push a commit to a branch whose backend fails its health check, run Deploy on it by hand from that
ref, and check that:
- the job ends red;
- the site still answers;
- `~/cooknote/release.env` still names the previous commit.
