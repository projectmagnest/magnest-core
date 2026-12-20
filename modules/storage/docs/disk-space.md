# Disk space

[Back to storage](index.md)

Stories: CORE-IMG-11 (warn when the disk runs out of space), CORE-IMG-12 (stop uploads before the disk is full).

## Which disks

- The media folder's disk (`magnest.storage.media-dir`).
- The database's disk, when the server can see it: `magnest.storage.database-dir` names a folder on it. PostgreSQL
  runs in its own container, so `docker/compose.yaml` mounts its volume read-only at `/var/lib/magnest/db-disk` and
  sets the setting. The files there belong to the postgres user; Magnest only asks the operating system for the
  free space of that disk. Outside Docker, or when the folder does not exist, only the media disk is watched (one
  log line at start).

Free space is what this process may use (`FileStore.usableSpace`), so space reserved for root does not count.

## Rule

`domain/DiskThresholds`, settings in [configuration](../../../app/docs/configuration.md):

| State | When (on any watched disk) | Effect |
| --- | --- | --- |
| `low` | Less than `low-space` (10 GB) or `low-space-percent` (10 %) of the disk free, whichever is smaller | Every signed-in user sees a warning; admins see free and total bytes. |
| `full` | Less than `full-space` (1 GB) free | New images are refused with `storage.disk-full` (409); the warning changes; "Add images" is off. |

The disk with the least room decides: the worst state, then the least free space (its numbers are the ones admins
see).

## Where it is checked

- `DiskSpaceUseCase.requireRoom()` before an upload is read (`ReceiveImageUseCase`) and again before it is written
  (`StoreImageUseCase`), so an upload that was received while there was room still fails with the reason if the disk
  filled up meanwhile. The web app offers "Retry" for it.
- `DiskSpace` (storage-api) for content's `GET /api/v1/images/disk-space`, which the web app asks every minute.

Every question measures again: asking the operating system costs microseconds, and the answer is never stale.
Reading, browsing, moving to the trash and deleting never ask.

## Tests

Unit `DiskThresholdsTest` (thresholds, the disk with the least room, `requireRoom`), `SaveImageUseCasesTest` (both
checks); component `DiskFullComponentTest`, `DiskLowComponentTest` (real disks, thresholds set so that every machine
is full or low; the database folder mounted); E2E `web/e2e/disk-space.spec.ts` (the server restarted with such
settings).
