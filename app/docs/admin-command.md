# Admin command

[Back to app](index.md)

Story: [CORE-AUTH-12](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-12-restore-access-for-a-locked-out-admin)
(restore access for a locked-out admin).

```bash
docker compose exec magnest magnest-admin reset-admin <username>
docker compose exec magnest magnest-admin reset-admin <username> --turn-off-second-factor
```

It prints the path of a [reset link](../../modules/users/docs/reset-links.md), for example
`/reset-password/25gYBBqz…`, and when it expires (24 hours). The admin opens it at the address they use for Magnest:
the server may not know the address it is reached at (reverse proxy, VPN), so it prints only the path. With
`--turn-off-second-factor` the admin's second factor and recovery codes are deleted first; after signing in, the admin
sees a notice and is offered to add it again. Before the link is made, the admin is signed out of every browser, app
and extension (`auth-api` `AccessFacade.signOutEverywhere`): whoever got into the account must not stay in it, and the
command prints "Every browser, app and extension of <username> is signed out."

| Exit code | Meaning |
| --- | --- |
| 0 | Link printed. |
| 1 | No active admin with that username (ignoring case). The admins are listed. |
| 2 | Wrong usage (no username, more than one, unknown option). Usage and admins are printed. |

The other commands: [copy before update and go back](#copy-before-update-and-go-back).

The output is English text for the admin's terminal, like the server log; it is not user interface, so it is not
in the web app's locale files.

## How it works

- `docker/magnest-admin` (in the image as `/usr/local/bin/magnest-admin`) starts the server's own jar again with
  `--magnest.command=<command>` and the remaining arguments. It inherits the container's settings, so it uses the same
  database and data folder.
- `MagnestApplication.main` sees `--magnest.command` and calls `command/AdminCommandLine`: no banner, only warnings
  logged, `--server.port=-1` (the web server is not started: nothing listens on a port, so the command cannot be
  reached over the network), and `SchedulingConfiguration` is off (no jobs).
- `AdminCommandRunner` (an `ApplicationRunner`, only with `magnest.command`) runs the command and returns its exit
  code. Spring settings among the arguments (`--spring.x=…`, names with a dot) are not passed on to the command.
- `ResetAdminCommand` uses only `-api` facades: `UsersFacade` (find the admin), `AuthApi`'s `SecondFactorFacade`
  (turn off, adds the notice), `AccessFacade` (sign out everywhere) and `AccountRecoveryFacade` (create the link).
- The process needs the database and a second JVM (25 % of the container's memory) for a few seconds; the running
  server is not touched.

Tests: `AdminCommandIntegrationTest` (output, link works over HTTP, second factor off or kept, only admins, wrong
usage, command mode starts no web server and no jobs); the E2E test in `account.spec.ts` runs the real script with
`docker compose exec`.

## Copy before update and go back

Story: [CORE-UPD-8](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md#core-upd-8-copy-the-database-before-every-update),
for updating by hand. The Update button makes the same copy by itself.

```bash
docker compose exec magnest magnest-admin copy-before-update
docker compose exec magnest magnest-admin go-back <copy-id>
```

`copy-before-update` (`CopyBeforeUpdateCommand`, through backup-api `UpdateCopies`) copies the database and the data
folder into the volume `magnest-backups` and prints the copy's id and the way back. Exit code 0: done; 1: the copy
could not be made (not enough space with both numbers, or why), so do not update; 2: wrong usage. The running server
is not stopped: changes made after the copy are not in it, so update right after.

`go-back <copy-id>` is plain shell in `docker/magnest-admin` (no Java, works with a broken server too: `docker
compose run --rm --no-deps --entrypoint magnest-admin magnest go-back <id>`). It checks the id's pattern and that the
copy is complete, writes `restore-request.json`, and says which version to set in `.env`. That version puts the copy
back at its next start ([update copies](../../modules/backup/docs/update-copies.md#restoring-restorerequestedcopyusecase)).
Exit code 0: request written; 1: no complete copy with that id; 2: wrong usage (the copies are listed).

Tests: `UpdateCopyIntegrationTest` (the command's output and copy, a restart with a restore request starts on the
copy), `scripts/update-test`.
