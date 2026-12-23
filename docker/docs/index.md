# Docker

[Back to documentation index](../../docs/index.md)

Docker Compose is the one official way to run Magnest
([PRD: installing](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md#installing)).

| File | Content |
| --- | --- |
| `docker/Dockerfile` | Image from the boot jar for `linux/amd64` and `linux/arm64`: Temurin 25 JRE on Alpine with the image library libvips (see [third-party licences](third-party-licences.md)), layered (dependencies change rarely), runs as user `magnest`, health check on `/actuator/health/liveness`, OCI labels with version and commit. The extract stage runs on the build machine's platform. |
| `docker/compose.yaml` | Magnest + PostgreSQL 18. The image is `ghcr.io/projectmagnest/magnest:${MAGNEST_VERSION}`; without that line in `.env` Compose refuses to start and says what to add. The database is only on an internal network without published ports. Volumes for data, media and the database. |
| `docker/compose.e2e.yaml` | Overrides for E2E tests: database in memory. |
| [releasing.md](releasing.md) | Versions, the CI and Release workflows, what a failed release leaves behind. |
| `docker/magnest-admin` | Admin commands inside the container, e.g. `docker compose exec magnest magnest-admin reset-admin <username>`. See [admin command](../../app/docs/admin-command.md). |
| `docker/compose.dev.yaml` | Local development only: PostgreSQL on `127.0.0.1:5433`, project `magnest-dev`. See [running locally](../../app/docs/running-locally.md). |
| `docker/.env.example` | Settings for admins: `MAGNEST_VERSION` and `MAGNEST_INSTALLATION_TYPE` are required. Copy to `docker/.env` (ignored by git). In the repository the version is the placeholder `dev`; a release attaches a copy with its version. |
| `.dockerignore` | Only `app/build/libs/magnest.jar` and `docker/magnest-admin` enter the build context. |

## Installing a release

CORE-REL-1. Each [release](https://github.com/projectmagnest/magnest-core/releases) has `compose.yaml` and
`.env.example` attached, with its version filled in.

```bash
mkdir magnest && cd magnest
# download compose.yaml and .env.example of the release into this folder, then:
mv .env.example .env        # set MAGNEST_INSTALLATION_TYPE=home or public
docker compose up -d
```

The image `ghcr.io/projectmagnest/magnest:<version>` comes from the GitHub Container Registry without an account,
for Intel and AMD (64-bit) and 64-bit ARM (Raspberry Pi 4 or 5). `.env` names the exact version
(`MAGNEST_VERSION=0.1.0-alpha.1`); Docker never changes it by itself. Without `MAGNEST_VERSION` or
`MAGNEST_INSTALLATION_TYPE`, Compose refuses to start and says what to add (CORE-START-2).

## Updating by hand

CORE-REL-3, also explained in Admin › Updates. In the folder with `compose.yaml`:

```bash
# set the new version in .env: MAGNEST_VERSION=0.1.0-alpha.2
docker compose pull
docker compose up -d
```

On its first start the new version updates the database by itself, all together or not at all; versions can be
skipped. An older version refuses a database that a newer one changed. See
[database updates](../../app/docs/database-updates.md). Going back is safe only with a backup (not built yet).

## Build and run locally

```bash
./gradlew :app:dockerImage                       # builds ghcr.io/projectmagnest/magnest:dev for this machine
cp docker/.env.example docker/.env               # MAGNEST_VERSION=dev, set MAGNEST_INSTALLATION_TYPE
docker compose -f docker/compose.yaml up -d
```

`-Pmagnest.version=0.1.0-alpha.1` builds that version's tag instead. `./gradlew :app:dockerImageMultiArch` checks that
the image builds for both platforms.

On the first start the log says that setup is open; on a public server it also shows the one-time setup code
(`docker compose logs magnest`). Behind a reverse proxy set `MAGNEST_TRUSTED_PROXIES` to the proxy's address or
network, so Magnest sees HTTPS and the real client addresses (see
[HTTPS and reverse proxies](../../modules/setup/docs/https.md)).

An admin who can no longer sign in (forgotten password, lost phone) gets a reset link with
`docker compose exec magnest magnest-admin reset-admin <username> [--turn-off-second-factor]`
([admin command](../../app/docs/admin-command.md)).

## Reverse proxy upload limit

Images are uploaded one file per request, up to `MAGNEST_IMAGES_MAX_FILE_SIZE` (35 MB by default), from the web app
and from the browser extension alike. A reverse proxy
often has a lower limit of its own and then refuses larger images before Magnest sees them. Set it at least as
high as Magnest's limit, for example:

| Proxy | Setting |
| --- | --- |
| nginx | `client_max_body_size 40m;` (default 1 MB) |
| Caddy | no limit by default; with `request_body { max_size 40MB }` set it at least as high |
| Traefik | no limit by default; the `buffering` middleware's `maxRequestBodyBytes` must be at least as high |

## Volumes

| Volume | Mounted at | Content |
| --- | --- | --- |
| `magnest-data` | `/var/lib/magnest/data` | Server secret key and small files (system backup). Keep it with `postgres-data`: without its key the server does not start ([secret key](../../modules/setup/docs/secret-key.md#behaviour)). |
| `magnest-media` or `MAGNEST_MEDIA_DIR` | `/var/lib/magnest/media` | Media files (media backup). Point it at a large disk. |
| `postgres-data` | `/var/lib/postgresql` | Database. |

## Not built yet

Updating from the web app (CORE-UPD, 0.1.0-alpha.2), the backup before an update, the Proxmox script and backups.
See the PRD.
