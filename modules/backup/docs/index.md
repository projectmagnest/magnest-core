# backup

[Back to the documentation](../../../docs/index.md)

**Status:** the copy before an update is built (CORE-UPD-8, with going back in CORE-UPD-6). Nightly backups,
destinations, the recovery key and restoring by hand (CORE-BAK-1 to 10) come in 0.1.0-alpha.3.

PRD: [backup architecture](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backup.md#before-every-update),
[updating](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md#core-upd-8-copy-the-database-before-every-update).

## Built so far

- [Copy before an update](update-copies.md): what is copied, the folder and manifest format, keeping the last 3,
  the space check, the restore request and the restore before the database update.
- `magnest-admin copy-before-update` makes the same copy by hand ([admin command](../../../app/docs/admin-command.md)).

## Public facade (`backup-api`)

| Type | Use |
| --- | --- |
| `UpdateCopies` | `make()` makes a copy and keeps the last `KEEP` (3); `list()` lists them, newest first. Used by the updates context and the admin command. |
| `UpdateCopy` | Id, version, time, newest database update, size. |
| `UpdateCopyFailedException` | `backup.not-enough-space` (with required and free bytes) or `backup.copy-failed`. A `ServerFaultException`. |
| `RestoreBeforeStart` | Called by `app`'s `DatabaseUpdate` before Flyway: restores the copy a restore request names, if there is one. |

## Owned database schema

None. The context reads and replaces the other contexts' schemas only as a whole (`pg_dump`, `pg_restore`), never
their tables, so it does not break "one schema per context". Later the nightly backups get their own schema.

## Layout

| Package (`io.projectmagnest.core.backup`) | Contents |
| --- | --- |
| `domain` | `CopyId` (`<UTC time>_<version>`), `CopyManifest`, `CopyRules` (space margin, which copies to remove), `RestoreRequest`, `RestoreRefusedException` |
| `application.port` | `DatabaseCopier`, `DataFolder`, `CopyStore` |
| `application.usecase` | `MakeUpdateCopyUseCase`, `RestoreRequestedCopyUseCase` |
| `adapter.inbound` | `UpdateCopiesAdapter` (the facade and `RestoreBeforeStart`) |
| `adapter.outbound.postgres` | `PostgresToolsDatabaseCopier` (`pg_dump`, `psql`, `pg_restore` as processes with fixed arguments), `PostgresConnection` |
| `adapter.outbound.file` | `FileCopyStore`, `ZipDataFolder`, `DurableFiles` |
| `config` | `BackupProperties` (`magnest.backup.*`), `BackupModuleConfiguration`, `RestoreFailureAnalyzer` |

## Settings

| Variable | Property | Default | Meaning |
| --- | --- | --- | --- |
| `MAGNEST_BACKUP_COPIES_DIR` | `magnest.backup.copies-dir` | `/var/lib/magnest/backups` | The volume `magnest-backups`. |
| (tests only) | `magnest.backup.postgres-tools-prefix` | empty | Runs the PostgreSQL tools through a prefix such as `docker exec -i <container>`. |

## Tests

| Level | Tests |
| --- | --- |
| Unit | `CopyRulesTest`, `MakeUpdateCopyUseCaseTest`, `RestoreRequestedCopyUseCaseTest` (fakes in `Fakes.kt`), `FileCopyStoreTest`, `ZipDataFolderTest`, `PostgresConnectionTest`, architecture tests |
| Component | `UpdateCopiesComponentTest`: real `pg_dump`/`pg_restore` (PostgreSQL 18 in Testcontainers), a database a newer version changed is put back |
| Integration | `app` `UpdateCopyIntegrationTest`: the command makes a copy; a restart with a restore request starts on the copy |
| Compose | `scripts/update-test` ([README](../../../scripts/update-test/README.md)): a copy that does not fit, and going back after a version that changed the database |

The component and integration tests run `pg_dump` and `pg_restore` inside the Testcontainers PostgreSQL with
`docker exec`, so the machine (and the CI container) needs the Docker command line, not only a running Docker.
Without it they fail at once with a message that says so.
