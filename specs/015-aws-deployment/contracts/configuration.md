# Contract: configuration

## New backend settings (`application.yaml`, documented in `.env.example`)

| Environment variable | Property | Default | Meaning |
|---|---|---|---|
| `COOKNOTE_PHOTO_STORAGE` | `cooknote.photos.storage` | `local` | `local` (disk) or `s3`. Anything else stops startup with a message naming the setting |
| `COOKNOTE_S3_BUCKET` | `cooknote.photos.s3.bucket` | (empty) | Required when `s3` |
| `COOKNOTE_S3_REGION` | `cooknote.photos.s3.region` | (empty) | Required when `s3` |
| `COOKNOTE_S3_ENDPOINT` | `cooknote.photos.s3.endpoint` | (empty) | Tests only (S3Mock); not in `.env.example` |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | AWS SDK default chain | | Only in production `.env`; never logged |
| `SERVER_FORWARD_HEADERS_STRATEGY` | `server.forward-headers-strategy` | (unset, so none) | `native` in production and CI end-to-end only |
| `SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS` | `spring.flyway.ignore-migration-patterns` | `""` | Set to `*:future` only by `release.sh` for a rollback start |

`COOKNOTE_PHOTO_STORAGE_DIR` is required only when storage is `local`. Startup diagnostics print
the storage type and bucket name, never keys.

## Server `.env` (`~/cooknote/.env`), as written by `server.sh`

```text
# Written by deploy/server.sh on <date>. Never commit this file.
APP_DOMAIN=cooknote.nikhilamin.com
ACME_EMAIL=<owner email>
COOKNOTE_DB_PASSWORD=<made on the server>
COOKNOTE_S3_BUCKET=cooknote-nikhil
COOKNOTE_S3_REGION=ap-southeast-2
AWS_ACCESS_KEY_ID=<app user key>
AWS_SECRET_ACCESS_KEY=<app user secret>
IMAGE_REGISTRY=ghcr.io/nikhil-amin
# Optional, only when the owner entered a provider:
COOKNOTE_ANALYZER=<openai|anthropic>
COOKNOTE_AI_MODEL=<model>
COOKNOTE_AI_BASE_URL=<address or empty>
COOKNOTE_AI_PROVIDER_NAME=<name or empty>
COOKNOTE_AI_API_KEY=<typed hidden>
# Temporary, removed after the first healthy release:
COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=true
COOKNOTE_ADMIN_BOOTSTRAP_USERNAME=<asked>
COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD=<made on the server, shown once>
```

`compose.prod.yml` fixes the rest for the backend:
- `COOKNOTE_DB_HOST=db`;
- `COOKNOTE_PHOTO_STORAGE=s3`;
- `COOKNOTE_SESSION_COOKIE_SECURE=true`;
- `SERVER_FORWARD_HEADERS_STRATEGY=native`.

Any other `COOKNOTE_*` line the owner adds to `.env` (for example `COOKNOTE_AI_MONTHLY_BUDGET_USD`)
is passed to the backend.

## `deploy/server/.env.example`

The same keys with placeholder values and one comment each. `deploy/settings.example.env` lists the
settings-file fields from [data-model.md](../data-model.md) with CookNote defaults. Neither holds a
real value (Principle IV).

## Root `.env.example` (local development)

Adds `COOKNOTE_PHOTO_STORAGE=local` with a comment saying `s3` is for production and set up by
`deploy/`. No S3 keys are added to the local example.
