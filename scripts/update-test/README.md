# Update tests

[Back to the updater](../../updater/docs/index.md)

Real updates with Docker Compose, the real `docker/compose.yaml` and images built from this tree: what the unit and
component tests of the [updater](../../updater/docs/index.md) and [updates](../../modules/updates/docs/index.md)
cannot show. They take about 40 minutes and need Docker, so they are not part of `./gradlew check`; run them before
a release that changes updating, the copy or the database update.

```bash
python3 -I scripts/update-test/images.py      # test images into a local registry, ~15 min
python3 -I scripts/update-test/scenarios.py   # every scenario; or name some: success copy download …
```

## Test images (`images.py`)

A registry on `127.0.0.1:5000` (container `magnest-update-test-registry`) gets Magnest and updater images built
with `-Pmagnest.image-repository=localhost:5000/projectmagnest`, so the updater accepts only that repository, as a
real one accepts only `ghcr.io/projectmagnest`. The labels are the real ones.

| Version | Image |
| --- | --- |
| A `0.1.0-alpha.2` | this tree |
| B `0.1.0-alpha.3` | adds a database change |
| C `0.1.0-alpha.4` | B's change and one that fails (Flyway rolls the whole update back) |
| D `0.1.0-alpha.5` | B's change and one that works, and a health check that never passes |
| E `0.1.0-alpha.6` | only in the release list: no image |

## Scenarios (`scenarios.py`)

Each installation is a Compose project in `build/update-test/<name>` with the real `compose.yaml`, the image names
pointed at the registry and the release list served by a small local server instead of GitHub
(`MAGNEST_UPDATES_RELEASES_URL`). The admin's steps go through Magnest's API as the web app sends them.

| Scenario | From → to | Expected |
| --- | --- | --- |
| `success` | A → B | `succeeded`; B runs; its database change is there; the updater updated itself to B; a copy of A exists |
| `download` | B → E | `updates.download-failed`; B runs |
| `migration` | B → C | `updates.not-started` with C's log; B runs; the database is as before |
| `not-healthy` | B → D | `updates.not-started`; B runs with the copy: D's database change is gone; the restore request is gone |
| `interrupted` | B → D | the updater is killed while waiting, then every container while going back; the run ends `failed`; B runs with the copy; at most 3 copies |
| `copy` | A → B | the backups volume is 2 MB: `backup.not-enough-space`, nothing switched, A runs, changes allowed again |

After every scenario: the version that should run runs and is healthy, `.env` names it, every saved image and its
media file are unchanged (SHA-256), and no volume was removed.

The installations are left in place for a look afterwards; the next run replaces them. To remove everything:

```bash
for d in build/update-test/*/; do (cd "$d" && docker compose down --volumes); done
docker rm -f magnest-update-test-registry
```
