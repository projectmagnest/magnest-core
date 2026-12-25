# updates

[Back to the documentation](../../../docs/index.md)

**Status:** built (CORE-UPD-1 to 8): the daily check, the banner and Admin › Updates, the Update button, the run of
an update with the [updater](../../../updater/docs/index.md), the copy before it ([backup](../../../modules/backup/docs/index.md))
and going back.

PRD: [updating](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md),
[updater architecture](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md#technical-notes).

## Built so far

| Story | What |
| --- | --- |
| CORE-UPD-1 | `CheckForUpdatesUseCase`: asked every hour (`magnest.updates.check-cron`) and after every start, it asks GitHub's public release list (no token, nothing about the server) once 24 hours have passed (`CheckState.isDue`). `UpdateOffer`: stable servers get stable versions, alphas the newest newer version. The banner for admins (web `UpdateBanner`); "Later" is per admin (`updates.dismissal`) and holds until a newer version is offered. Dev builds never check. |
| CORE-UPD-2 | "Check for new versions every day", on by default; "Check now" also while it is off; the last check and a failed check, on Admin › Updates only. |
| CORE-UPD-3 | `UpdatesOverviewUseCase` + `UpdateDialog`: the notes of every release in between, newest first (`ReleaseNotes`), "From X to Y", the alpha note. |
| CORE-UPD-4 | `StartUpdateUseCase`: admins only, only the offered (published, newer) version, only one at a time (a unique index on unfinished runs), only with the updater. The download happens while Magnest runs. |
| CORE-UPD-5 | `AdvanceUpdateRunUseCase` moves the run on every 2 seconds; `GET /api/v1/updates/state` (every signed-in user) drives the overlay; the page reloads when Magnest is back; "Updated to X." |
| CORE-UPD-6 | The updater goes back to the old version and the copy when the new version is not healthy in 5 minutes; the run fails with `updates.not-started` and the new version's last log lines as details. "Not back" shows the log command. |
| CORE-UPD-7 | Without the updater (`updaterInstalled: false`) the page and the banner show the manual steps. |
| CORE-UPD-8 | Changes are refused (503) while the copy is made; a failed copy stops the update before anything is switched. |

## A run

```mermaid
sequenceDiagram
    participant A as Admin (web)
    participant M as Magnest (old)
    participant U as Updater
    participant N as Magnest (new)
    A->>M: POST /admin/updates/runs {version}
    M->>U: POST /v1/downloads {runId, version}
    M-->>A: 202, run "downloading"
    U->>U: pull both images, check they are official
    M->>U: GET /v1/status (every 2 s) → downloaded
    M->>M: run "copying": refuse changes, copy database + keys
    M->>U: POST /v1/switches {runId, version, copyId}
    M->>M: run "restarting"
    U->>N: .env MAGNEST_VERSION=new, compose up magnest
    U->>N: wait for healthy and the new version (5 min)
    N->>U: GET /v1/status → succeeded
    N->>N: run "succeeded"
```

If the new version is not healthy in time, the updater writes the old version back into `.env`, leaves a restore
request for the copy and starts the old version, which puts the copy back before its database update
([update copies](../../../modules/backup/docs/update-copies.md)) and then marks the run `failed` (`updates.not-started`).

The run's states are `downloading`, `copying`, `restarting`, `succeeded`, `failed`. Whichever version runs after a
restart reads the updater's status and finishes the run, so an interrupted update always ends; what happens on a
power cut at each step is in the [updater docs](../../../updater/docs/index.md#power-loss-and-restarts).

| Error code | Meaning |
| --- | --- |
| `updates.admin-required` (403) | Only admins see and start updates. |
| `updates.not-offered` (409) | The version is not the one offered now. |
| `updates.already-running` (409) | Another update runs. |
| `updates.updater-missing` (409) | No updater: update by hand. |
| `updates.update-in-progress` (503) | Every change while the copy is made (`ChangesDuringUpdateFilter`, all methods but GET, HEAD, OPTIONS). |
| `updates.download-failed` | The updater could not download the images, or they are not official, or it took over 30 minutes. |
| `updates.not-started` | The new version did not start; the old version runs again with the copy. |
| `updates.switch-refused` | The updater refused to switch (its code in the details, such as `updater.installation-changed`). |
| `updates.updater-unreachable` | The updater did not answer for 2 minutes (45 while restarting). |
| `updates.interrupted` | The server or the updater stopped in the middle; nothing was switched, or it was switched back. |
| `backup.not-enough-space`, `backup.copy-failed` | The copy before the update failed. |

## Endpoints

| Endpoint | Who | What |
| --- | --- | --- |
| `GET /api/v1/admin/updates` | admins | version, check settings and result, offer, releases, latest run, `updaterInstalled` |
| `PUT /api/v1/admin/updates/settings` | admins | `checkEnabled` |
| `POST /api/v1/admin/updates/checks` | admins | check now |
| `POST /api/v1/admin/updates/dismissals` | admins | "Later" for a version |
| `POST /api/v1/admin/updates/runs` | admins | start an update (202) |
| `GET /api/v1/updates/state` | signed-in users | `{updating}` for the overlay |

Contract: `api-spec/src/main/openapi/updates/updates.yaml` (API 1.3.0).

## Owned database schema `updates`

`check_state` (one row), `release` (the last check's releases), `dismissal` (per admin), `run` (at most one
unfinished: `run_one_unfinished`). Migration `V202612251000__updates_create.sql`.

## Layout

| Package (`io.projectmagnest.core.updates`) | Contents |
| --- | --- |
| `api` | `UpdateInProgress` (the one thing other contexts may ask) |
| `domain` | `Version` (semantic versions with pre-releases), `Release`, `ReleaseNotes`, `UpdateOffer`, `CheckState`, `UpdateRun`, `UpdaterStatus`, error codes and exceptions |
| `application.port` | `UpdateChecks`, `UpdateRuns`, `ReleaseSource`, `Updater`, `CopyBeforeUpdate`, `ChangeGate`, `AdminCheck` |
| `application.usecase` | check, overview, dismiss, start, advance, update state |
| `adapter.inbound` | `UpdatesController`, `UpdateStateController`, `UpdatesJobs`, `ChangesDuringUpdateFilter` |
| `adapter.outbound` | `GitHubReleaseSource`, `HttpUpdater` (bearer key from the shared volume), `BackupFacadeCopyBeforeUpdate` (backup-api), `UsersFacadeAdminCheck` (users-api), jOOQ repositories, `InMemoryChangeGate` |

## Settings

| Variable | Property | Default | Meaning |
| --- | --- | --- | --- |
| `MAGNEST_UPDATER_URL` | `magnest.updates.updater-url` | empty (compose: `http://updater:8081`) | Empty: no updater, the page shows the manual steps. |
| `MAGNEST_UPDATER_KEY_FILE` | `magnest.updates.updater-key-file` | `/var/lib/magnest/updater/key` | The key the updater wrote into the shared volume (read-only for Magnest). |
| `MAGNEST_UPDATES_RELEASES_URL` | `magnest.updates.releases-url` | GitHub's release list of magnest-core | Only for tests. |
| — | `magnest.updates.check-cron`, `run-interval` | `0 7 * * * *`, `2s` | |

## Decisions

- Magnest makes the copy itself (through backup-api) rather than the updater asking Magnest for it, as the PRD
  describes: Magnest already has the database tools and its own volume, and the updater then needs no access to
  the database. The updater only checks the copy's manifest before it switches.
- The dialog does not link to turning on backups: backups come in 0.1.0-alpha.3 (plan Q4).
- The banner is not shown on Admin › Updates itself, which shows the same.
- Dev builds never check (plan Q7): their version cannot be compared.

## Tests

| Level | Tests |
| --- | --- |
| Unit | `VersionTest`, `UpdateOfferTest`, `ReleaseNotesTest`, `CheckStateTest`, `CheckForUpdatesUseCaseTest`, `UpdatesOverviewUseCaseTest`, `UpdateRunUseCasesTest` |
| Component | `UpdatesComponentTest`: endpoints, admins only, the GitHub list and the updater as local fake servers, 503 during the copy |
| Web | `web/src/features/updates/Updating.test.tsx` (CORE-UPD-1 to 8) |
| Compose | `scripts/update-test` ([README](../../../scripts/update-test/README.md)): success, failed copy, failed download, failed migration, a version that never becomes healthy, interruptions |
