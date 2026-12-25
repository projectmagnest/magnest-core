# Copy before an update

[Back to backup](index.md)

Story: [CORE-UPD-8](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md#core-upd-8-copy-the-database-before-every-update).
Before Magnest stops for an update, it copies its database and its data folder (the keys) into the volume
`magnest-backups`. If the new version does not start, the updater starts the old version again with a restore
request, and the old version puts the copy back before it touches its database. Media files are not copied:
updates never change them.

## What is in a copy

```
/var/lib/magnest/backups/
  before-update/
    20261225T120000Z_0.1.0-alpha.2/   one copy: <UTC time>_<version it was made by>
      database.dump                   pg_dump --format=custom --no-owner --no-privileges
      data.zip                        the data folder (secret key, identity key, …), temporary files left out
      manifest.json                   written last: a copy without it is unfinished and never used
  .unfinished-<id>/                   a copy being written; renamed when complete, removed by the next copy
  restore-request.json                written by the updater when it goes back, removed after the restore
```

The copy is plain and unencrypted, like the volume it sits in (decision Q1 in the plan): it stays on the server,
and restic with encryption comes with the nightly backups in 0.1.0-alpha.3, which can then also copy these
folders elsewhere.

`manifest.json`:

```json
{
  "id": "20261225T120000Z_0.1.0-alpha.2",
  "version": "0.1.0-alpha.2",
  "createdAt": "2026-12-25T12:00:00Z",
  "databaseUpdate": "202612251000",
  "files": [
    { "name": "database.dump", "size": 123456, "sha256": "…" },
    { "name": "data.zip", "size": 2345, "sha256": "…" }
  ]
}
```

`restore-request.json`: `{"copyId": "<id>", "version": "<version that must restore it>"}`.

## Making a copy (`MakeUpdateCopyUseCase`)

1. Unfinished copies of earlier attempts are removed.
2. Space: the database's size plus the data folder plus 64 MB must be free in the volume, or
   `backup.not-enough-space` (with both numbers) and nothing is written. A disk that fills up while writing also
   ends as `backup.not-enough-space`; any other failure as `backup.copy-failed`.
3. `database.dump` and `data.zip` are written into `.unfinished-<id>/`, synced to disk, then `manifest.json`, and the
   folder is renamed to `before-update/<id>` (atomic).
4. Only the newest 3 copies are kept (`UpdateCopies.KEEP`).

The updates context refuses every change (503 `updates.update-in-progress`) from just before the copy until Magnest
stops, so that going back to the copy loses nothing ([updates](../../../modules/updates/docs/index.md)).

## Restoring (`RestoreRequestedCopyUseCase`)

`app`'s `DatabaseUpdate` calls `RestoreBeforeStart` first, before Flyway, on every start that is not an admin
command. With a restore request:

- The copy must exist with its manifest, be of **this** version, and every file must have its size and SHA-256.
  Otherwise the server does not start, and `RestoreFailureAnalyzer` says why and what to do (the request is kept).
- The database is replaced in **one transaction**: `psql` gets `BEGIN`, drops every schema the Magnest database user
  owns (and the tables in `public`), then the SQL from `pg_restore`, and `COMMIT` only after `pg_restore` ended
  without an error. A failure in between leaves the database as it was.
- Neither the copy nor going back waits without end for a table lock another connection holds: `pg_dump` runs with
  `--lock-wait-timeout` and the transaction that puts the copy back with `lock_timeout`, both **1 minute**. Then the
  copy fails (the update is refused, nothing changed) or going back fails like any other error in the transaction,
  with PostgreSQL's reason (`canceling statement due to lock timeout`). On a normal start nothing else is connected,
  so this happens only when something else still uses the database.
- The tools' input and outputs are read and written in threads of their own, never in Java's shared common pool:
  those reads block for as long as a tool runs, and putting back needs four at once, more than the common pool has on a
  machine with 4 CPUs (it then waited without end, which CI found).
- Then the data folder is replaced from `data.zip` (unpacked next to it, then moved in), and the request is removed.
- Then Flyway runs as on every start and finds nothing to do.

So the old version comes back with exactly the database and keys it had before the update, also when the new
version had already changed the database.

The copy itself is never changed or removed by a restore; it goes away only when it is older than the newest 3.
