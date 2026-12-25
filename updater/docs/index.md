# updater

[Back to the documentation](../../docs/index.md)

**Status:** built (CORE-UPD-4 to 6). A small separate program and image, `ghcr.io/projectmagnest/magnest-updater`,
the only container of a Magnest installation with access to Docker. It downloads the new images, switches the
version in `.env`, starts Magnest again with Compose, and goes back to the old version and the
[copy before the update](../../modules/backup/docs/update-copies.md) when the new version does not start.

PRD: [updater architecture](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md#technical-notes),
[CORE-UPD-6](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md#core-upd-6-know-when-an-update-failed).

- [Security](security.md): why Docker access is safe here, and how the updater keeps it narrow.
- [API](api.md): the three requests Magnest may send.
- Magnest's side of an update: [updates](../../modules/updates/docs/index.md).
- Installing, removing it, updating by hand: [docker](../../docker/docs/updater.md).

## What it is

- Its own Gradle project `:updater`, Kotlin with the JDK only (no Spring, no libraries): less code with Docker
  access to review. It does not use Magnest's modules.
- The image: Temurin 25 JRE on Alpine with `docker-cli` and `docker-cli-compose` (`docker/updater.Dockerfile`).
- It reads `.env` and `compose.yaml` of the installation mounted at `/install`, finds its own Compose project and
  the installation's host folder from its own container (`CliDocker.installation`), and runs only
  `docker compose … up --detach --no-deps --pull never magnest` (and `updater` for its own update).
- Its state is a JSON file in the volume `magnest-updater-state`, written (durably: temp file, fsync, atomic move)
  **before** every step, so a restart continues where it stopped.
- The key Magnest uses is made at the first start in the volume `magnest-updater-key`, which Magnest mounts
  read-only.

## Steps

| Phase | What happens | Next |
| --- | --- | --- |
| `idle` | Nothing to do. | `downloading` on `POST /v1/downloads` |
| `downloading` | `.env` must name a release version older than the target. Pulls `magnest:<to>` and `magnest-updater:<to>` and checks both are official ([security](security.md#official-images-only)). | `downloaded`, or `failed` (`updater.pull-failed`, `updater.not-official`) |
| `downloaded` | Waits for Magnest's copy. | `switching` on `POST /v1/switches` |
| `switching` | Checks the copy (manifest, version, sizes, SHA-256), that `.env` still names the old version and that compose.yaml still runs the official image. Writes `<to>` as the value of `MAGNEST_VERSION` into `.env` ([nothing else changes](#the-version-in-env)). | `waiting` |
| `waiting` | `compose up magnest`, then waits up to 5 minutes for the container to be healthy and to run `<to>`. | `succeeded`, or `rolling-back` with the problem and the last 100 log lines |
| `succeeded` | Starts a one-off container that replaces the updater with its new version (`self-update`). | — |
| `rolling-back` | Writes `MAGNEST_VERSION=<from>` back, leaves the restore request for the copy, `compose up magnest`, waits up to 5 minutes. If the old version still runs (Compose failed before replacing it), no restore request is written. | `rolled-back` or `not-back` |
| `rolled-back` | The old version runs with the copy. | the next update |
| `not-back` | The old version did not start either. Nothing is deleted: the copy is kept, the admin follows the steps on the page ([docker](../../docker/docs/updater.md#when-magnest-does-not-come-back)). | the next update |
| `failed`, `interrupted` | Nothing was switched. | the next update |

Volumes and media are never removed or changed: the updater only writes `.env` (one value), its own state, its key
and the restore request.

## The version in `.env`

`EnvFile` reads the value of the last line `MAGNEST_VERSION=` the way Docker Compose does, so that the updater and
Compose never see different versions:

| Line | Value |
| --- | --- |
| `MAGNEST_VERSION=0.1.0   # installed in May` | `0.1.0`: a `#` with a space directly before it starts a comment |
| `MAGNEST_VERSION="0.1.0" # note`, also with `'` or a tab before `#` | `0.1.0`: the value ends at the closing quote |
| `MAGNEST_VERSION=0.1.0#note` | `0.1.0#note` |
| `MAGNEST_VERSION=0.1.0<tab># note` | the whole text: without quotes, a tab does not start a comment |
| `MAGNEST_VERSION="0.1.0` | none: the quote is not closed, Compose refuses the file |

A value that is not exactly a release version is refused (`updater.not-a-release`). Writing replaces only the value:
the comment, quotes, line ends and all other lines stay.

Known limit: Compose also accepts `export MAGNEST_VERSION=…`, `MAGNEST_VERSION = …` and `MAGNEST_VERSION: …`. The
updater does not read these forms; when the file has no other version line, it refuses the update. Variables inside
the value are not supported either.

## Power loss and restarts

`Engine.resume()` runs at every start; `ResumeTest` has one test per row. "Magnest" below is whichever version
runs after the restart: it reads the updater's status and finishes its run
([updates](../../modules/updates/docs/index.md)).

| Stops during | After the restart | Result |
| --- | --- | --- |
| Magnest's check or the click | Nothing started. | Nothing changed. |
| `downloading` (updater) | The state is set to `interrupted`; Magnest marks the run `updates.interrupted`. Pulled images are kept for the next try. | Old version, nothing changed. |
| `downloaded`, before the copy | Magnest finds its run `downloading` with the updater `downloaded` and makes the copy then. | The update continues. |
| Magnest's copy (`copying`) | Magnest finds its run `copying`; the updater was never asked to switch: `updates.interrupted`. The unfinished copy is removed by the next one. | Old version, nothing changed. |
| `switching`, before `.env` is written | `switchAndWait` runs again: writes `.env`, starts the new version. | As without the stop. |
| `switching`/`waiting`, after `.env` | Compose may already have started the new version (it starts with the host, `restart: unless-stopped`). `switchAndWait` starts it again if needed and waits 5 more minutes. | `succeeded`, or going back. |
| The new version's database update | Flyway runs all pending changes in one transaction: none of them is kept. The new version starts again and tries again, or does not become healthy, and the updater goes back. | New version, or the old one with the copy. |
| `rolling-back` | `goBack` runs again. If the old version already runs and is healthy, it was restored: no second restore request (that would lose what was changed since). Otherwise the request is written again and the old version started. | Old version with the copy, or `not-back`. |
| The old version's restore | The restore is one transaction and the request stays until it is done, so the next start restores again from the start. | Old version with the copy. |
| `succeeded`, before the self-update | The self-update is started again. | New version, new updater. |
| The self-update | The one-off container is gone (`--rm`); the old updater, if still running, works with the new Magnest (the API is versioned). The next successful update tries again. | New version. |
| A damaged state file | Read as `interrupted`: the updater never acts on a state it cannot read. | Magnest marks the run interrupted. |

Docker itself starts the containers again after a power cut (`restart: unless-stopped`); `.env` then names either the
old or the new version, never anything else.

## Settings

None for admins. Fixed in the image: port 8081, `/install`, `/var/lib/magnest-updater/{state,key}`,
`/var/lib/magnest/backups`, wait 5 minutes, look every 5 seconds. Set at build time: the version and the image
repository (`-Pmagnest.image-repository`, only for the update tests).

## Build and tests

```bash
./gradlew :updater:check          # tests (Docker must run), detekt, Kover 80 %
./gradlew :updater:dockerImage    # ghcr.io/projectmagnest/magnest-updater:dev
scripts/release/smoke-test-updater.sh ghcr.io/projectmagnest/magnest-updater:dev
```

| Test | What |
| --- | --- |
| `EngineTest` | every step with a fake Docker, refusals, going back, not back, self-update |
| `ResumeTest` | the power-loss table |
| `ApiTest` | the HTTP API over a real port: key, exact fields, sizes, methods, query strings |
| `RulesTest`, `JsonTest`, `EnvFileTest`, `CopiesTest`, `CliDockerTest` | the parts, including the exact `docker` arguments |
| `ComposeEnvTest` | the `.env` lines of `EnvFileTest` read by the real `docker compose config`, in the image `docker:cli` (needs Docker) |
| `scripts/update-test` | real Compose: see its [README](../../scripts/update-test/README.md) |
