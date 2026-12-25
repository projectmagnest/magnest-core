# Docker

[Back to documentation index](../../docs/index.md)

Docker Compose is the one official way to run Magnest
([PRD: installing](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md#installing)).

| File | Content |
| --- | --- |
| `docker/Dockerfile` | Image from the boot jar for `linux/amd64` and `linux/arm64`: Temurin 25 JRE on Alpine with the image library libvips (see [third-party licences](third-party-licences.md)), layered (dependencies change rarely), runs as user `magnest`, health check on `/actuator/health/liveness`, OCI labels with version and commit. The extract stage runs on the build machine's platform. |
| `docker/compose.yaml` | Magnest + PostgreSQL 18 + the updater. The images are `ghcr.io/projectmagnest/magnest:${MAGNEST_VERSION}` and `…/magnest-updater:${MAGNEST_VERSION}`; without that line in `.env` Compose refuses to start and says what to add. The database and the updater are each only on an internal network without published ports. Volumes for data, media, the database, the copies before updates and the updater. |
| `docker/updater.Dockerfile` | The [updater](../../updater/docs/index.md) image: Temurin 25 JRE on Alpine with `docker-cli` and `docker-cli-compose`. See [updater in Compose](updater.md). |
| `docker/compose.e2e.yaml` | Overrides for E2E tests: database in memory; the updater only with the profile `update-test`. |
| [releasing.md](releasing.md) | Versions, the CI and Release workflows, what a failed release leaves behind. |
| `docker/magnest-admin` | Admin commands inside the container, e.g. `docker compose exec magnest magnest-admin reset-admin <username>`. See [admin command](../../app/docs/admin-command.md). |
| `docker/compose.dev.yaml` | Local development only: PostgreSQL on `127.0.0.1:5433`, project `magnest-dev`. See [running locally](../../app/docs/running-locally.md). |
| `docker/.env.example` | Settings for admins: `MAGNEST_VERSION` and `MAGNEST_INSTALLATION_TYPE` are required. Copy to `docker/.env` (ignored by git). In the repository the version is the placeholder `dev`; a release attaches a copy with its version. |
| `.dockerignore` | Only `app/build/libs/magnest.jar`, `docker/magnest-admin` and the updater's libraries enter the build context. |

## Installing a release

CORE-REL-1. Each [release](https://github.com/projectmagnest/magnest-core/releases) has `compose.yaml` and
`default.env.example` attached, with its version filled in. The file is `docker/.env.example` in the repository;
GitHub does not allow an attached file name to start with a dot, so the release names it `default.env.example`
(`:app:releaseFiles` writes it under that name, so that the notes name what the admin sees).

```bash
mkdir magnest && cd magnest
# download compose.yaml and default.env.example of the release into this folder, then:
mv default.env.example .env   # set MAGNEST_INSTALLATION_TYPE=home or public
docker compose up -d
```

The image `ghcr.io/projectmagnest/magnest:<version>` comes from the GitHub Container Registry without an account,
for Intel and AMD (64-bit) and 64-bit ARM (Raspberry Pi 4 or 5). `.env` names the exact version
(`MAGNEST_VERSION=0.1.0-alpha.1`); Docker never changes it by itself. Without `MAGNEST_VERSION` or
`MAGNEST_INSTALLATION_TYPE`, Compose refuses to start and says what to add (CORE-START-2).

## Updating

From 0.1.0-alpha.2 on, an admin updates from the web app: Admin › Updates, or the banner, then "Update now"
(CORE-UPD-1 to 8). Magnest copies its database and keys first, the [updater](updater.md) installs the new version
and goes back to the old one and the copy when the new one does not start. Media are not touched.

## Updating by hand

CORE-REL-3, also explained in Admin › Updates, for installations without the updater (or when it is broken). In the
folder with `compose.yaml`:

```bash
docker compose exec magnest magnest-admin copy-before-update   # a copy of the database and keys (CORE-UPD-8)
# set the new version in .env: MAGNEST_VERSION=0.1.0-alpha.3
docker compose pull
docker compose up -d
```

On its first start the new version updates the database by itself, all together or not at all; versions can be
skipped. An older version refuses a database that a newer one changed. See
[database updates](../../app/docs/database-updates.md). To go back, the command printed the way: with the old
version, `magnest-admin go-back <copy-id>`, set the old `MAGNEST_VERSION`, `docker compose up -d`
([admin command](../../app/docs/admin-command.md#copy-before-update-and-go-back)).

## From 0.1.0-alpha.1 to 0.1.0-alpha.2

alpha.1 has no updater, and its `compose.yaml` does not know the new volumes and the updater, so this one update is
by hand, with the new `compose.yaml`. After it, every update can be made from the web app. alpha.1 has no copy
command either: make a backup of the database first.

```bash
cd magnest                                            # the folder with compose.yaml and .env
docker compose exec postgres pg_dump -U magnest -Fc magnest > magnest-alpha1.dump   # a copy of the database
cp compose.yaml compose.alpha1.yaml                   # keep the old file
# download compose.yaml of 0.1.0-alpha.2 from its release into this folder (replacing the old one)
# in .env: MAGNEST_VERSION=0.1.0-alpha.2 (keep every other line; compare with default.env.example of the release)
docker compose pull
docker compose up -d
docker compose ps                                     # magnest, postgres and updater: running (healthy)
```

Admin › Updates then says "Up to date" and, from the next release on, offers it with an Update button. If
`MAGNEST_MEDIA_DIR` or other settings were changed in the old `compose.yaml` itself instead of `.env`, carry the
changes over. Going back to alpha.1: put `compose.alpha1.yaml` back as `compose.yaml`, set
`MAGNEST_VERSION=0.1.0-alpha.1`, and restore the dump (alpha.2 adds the schema `updates`, which alpha.1 refuses):
`docker compose stop magnest`, `docker compose exec -T postgres pg_restore -U magnest -d magnest --clean --if-exists < magnest-alpha1.dump`,
`docker compose up -d`.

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
| `magnest-backups` | `/var/lib/magnest/backups` (Magnest and updater) | The copies before the last 3 updates ([update copies](../../modules/backup/docs/update-copies.md)). |
| `magnest-updater-key` | `/var/lib/magnest-updater/key` (updater), `/var/lib/magnest/updater` read-only (Magnest) | The key Magnest uses to talk to the updater. |
| `magnest-updater-state` | `/var/lib/magnest-updater/state` (updater) | Where an update is. |

No update and no going back ever removes a volume or changes media.

## Not built yet

Nightly backups and restoring them (CORE-BAK, 0.1.0-alpha.3), the Proxmox script.
See the PRD.
