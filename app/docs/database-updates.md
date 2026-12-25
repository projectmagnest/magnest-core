# Database updates

[Back to app](index.md)

How the server updates its database when a new version starts
([CORE-REL-3](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/releases.md#core-rel-3-update-by-hand)).
Each context keeps its Flyway migrations in `db/migration/<context>` (`be-implementation` skill); `:app` decides how
they run: `database/DatabaseUpdateConfiguration.kt` and `database/DatabaseUpdate.kt`.

## Rules

| Rule | How |
| --- | --- |
| All updates of a version run together or not at all | `group(true)`: every pending migration of one start in one transaction. PostgreSQL changes tables inside a transaction, so a failure leaves nothing half done. Migrations therefore never use statements that cannot run in a transaction (`CREATE INDEX CONCURRENTLY`, `VACUUM`). |
| Versions can be skipped | Flyway applies every pending migration in order; `0.1.0-alpha.1` → `0.1.0-alpha.3` applies both versions' migrations in one go. |
| Every row says which version applied it | `installedBy("magnest <version>")`: the `installed_by` column of `public.flyway_schema_history`, written in the same transaction as the migration. Rows from before this rule say `magnest` (the database user). |
| An older version refuses a newer database | Before migrating, applied migrations that this build does not know (Flyway state `FUTURE_*`) stop the start with `DatabaseNewerThanServerException`. The log names the version of the newest such row and warns that going back needs a backup. A newer version without new migrations does not count: the older one still starts. |
| A failed update says what still works | `DatabaseUpdateFailedException`: nothing was changed, and the version that applied the newest migration before still works with the database. |

The texts for the admin come from `DatabaseNewerThanServerFailureAnalyzer` and `DatabaseUpdateFailedFailureAnalyzer`
(`src/main/resources/META-INF/spring.factories`). Example:

```text
The database was updated by Magnest 0.1.0-alpha.3, which is newer than this version (0.1.0-alpha.1). An older version
cannot use it.
Action:
Start Magnest 0.1.0-alpha.3 or newer: set MAGNEST_VERSION=0.1.0-alpha.3 in .env, then run docker compose up -d.
Going back to an older version is safe only by restoring a backup made before the update.
```

## Restoring a copy first

Before Flyway, `DatabaseUpdate` calls backup-api `RestoreBeforeStart`: if the updater (or `magnest-admin go-back`)
left a restore request for this version, the copy made before the update is put back first, in one transaction,
and then Flyway finds nothing to do. That is how going back after a new version changed the database works
(CORE-UPD-6). See [update copies](../../modules/backup/docs/update-copies.md#restoring-restorerequestedcopyusecase).
Admin commands never restore.

## Tests

| Test | Proves |
| --- | --- |
| `DatabaseUpdateIntegrationTest` | rows carry the server's version; skipped versions; a failing update leaves the database as it was and names the working version; an older version refuses and names the newer one; an older version starts if the newer one changed nothing; the real server refuses to start on a database with an unknown newer migration. Uses small test migrations in `src/integrationTest/resources/db/release-test` in a schema of their own. |
| `DatabaseUpdateFailureAnalyzerTest` | the log texts. |
| `UpdateCopyIntegrationTest` | a start with a restore request restores the copy before Flyway, also after a newer version changed the database. |
