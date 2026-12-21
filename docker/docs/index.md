# Docker

[Back to documentation index](../../docs/index.md)

Docker Compose is the one official way to run Magnest
([PRD: installing](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md#installing)).

| File | Content |
| --- | --- |
| `docker/Dockerfile` | Image from the boot jar: Temurin 25 JRE on Alpine with the image library libvips (see [third-party licences](third-party-licences.md)), layered (dependencies change rarely), runs as user `magnest`, health check on `/actuator/health/liveness`. |
| `docker/compose.yaml` | Magnest + PostgreSQL 18. The database is only on an internal network without published ports. Volumes for data, media and the database. |
| `docker/compose.e2e.yaml` | Overrides for E2E tests: database in memory. |
| `docker/magnest-admin` | Admin commands inside the container, e.g. `docker compose exec magnest magnest-admin reset-admin <username>`. See [admin command](../../app/docs/admin-command.md). |
| `docker/compose.dev.yaml` | Local development only: PostgreSQL on `127.0.0.1:5433`, project `magnest-dev`. See [running locally](../../app/docs/running-locally.md). |
| `docker/.env.example` | Settings for admins. Copy to `docker/.env` (ignored by git). |
| `.dockerignore` | Only `app/build/libs/magnest.jar` and `docker/magnest-admin` enter the build context. |

## Build and run

```bash
./gradlew :app:dockerImage                       # builds projectmagnest/magnest:dev
cp docker/.env.example docker/.env               # set MAGNEST_INSTALLATION_TYPE
MAGNEST_IMAGE=projectmagnest/magnest:dev docker compose -f docker/compose.yaml up -d
```

Without `MAGNEST_INSTALLATION_TYPE`, Compose refuses to start and says what to add (CORE-START-2).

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

Publishing images, the update command (with a backup first), the Proxmox script and backups. See the PRD.
