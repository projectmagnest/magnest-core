# Updater in Compose

[Back to docker](index.md)

The service `updater` in `compose.yaml` runs `ghcr.io/projectmagnest/magnest-updater:${MAGNEST_VERSION}`, the
program that installs a new version when an admin clicks "Update now" ([updater](../../updater/docs/index.md)).
It is the only container with the Docker socket. Why that is safe and how it is kept narrow:
[security](../../updater/docs/security.md).

```yaml
updater:
  volumes:
    - /var/run/docker.sock:/var/run/docker.sock   # to pull images and start Magnest again
    - .:/install                                  # .env (MAGNEST_VERSION only) and compose.yaml
    - magnest-backups:/var/lib/magnest/backups    # checks the copy, leaves the restore request
    - magnest-updater-key:/var/lib/magnest-updater/key
    - magnest-updater-state:/var/lib/magnest-updater/state
  networks: [updater]                             # internal; only Magnest is on it too
  read_only: true, cap_drop: [ALL], cap_add: [CHOWN, DAC_OVERRIDE], no-new-privileges, mem_limit: 256m
```

The folder of `compose.yaml` is mounted, so `compose.yaml` and `.env` must be in the same folder (as the release
files are). The updater finds the project name and the host folder from its own container's labels and mounts, so
`docker compose -p <name>` and other folders work. Rootless Docker or Podman: change the socket path on the left.

## Updating it

The updater updates itself after every successful update, to the version just installed, with a one-off container
(`<project>-updater-self-update`, removed when done). `docker compose pull && docker compose up -d` also updates
it.

## Without the updater

Delete the `updater` service (and `MAGNEST_UPDATER_URL` under `magnest`) from `compose.yaml`, then
`docker compose up -d --remove-orphans`. Admin › Updates then shows the steps to update by hand
([updating by hand](index.md#updating-by-hand)), with the copy command first. The volumes may stay.

## When Magnest does not come back

If neither the new nor the old version starts (Admin › Updates said "Magnest could not be started again"; the
updater's state is `not-back`):

```bash
docker compose logs --tail 200 magnest        # why it does not start
docker compose exec updater cat /var/lib/magnest-updater/state/state.json   # versions and copy id
```

`.env` names the old version again and the copy is kept in `magnest-backups`. Fix the cause (often disk space or
the database), then `docker compose up -d`; the old version restores the copy at its start if the request is
still there. Nothing is ever deleted by the updater.
