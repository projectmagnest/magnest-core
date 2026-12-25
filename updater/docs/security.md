# Security

[Back to updater](index.md)

Access to the Docker socket is as powerful as root on the server. The updater has it so that Magnest does not: if
Magnest were taken over, the attacker must not get the server. So the updater must accept only the few requests
an update needs, only from Magnest, never from outside, and install only official Magnest images.

## Only Magnest can reach it

- The updater has no published port and is only on the Compose network `updater`, which is `internal: true` (no
  route to or from outside, not even to the internet: images are pulled by the Docker daemon, not the container).
  Only Magnest is also on that network.
- Every request needs the key: 32 random bytes, made by the updater at its first start in the volume
  `magnest-updater-key`. Magnest mounts that volume **read-only**. The key is compared in constant time
  (`MessageDigest.isEqual`). Other containers on the server do not have the volume.
- Compose files of other projects cannot join the network: it belongs to this project.

## Only the requests an update needs

- Three routes: `GET /v1/status`, `POST /v1/downloads`, `POST /v1/switches` ([API](api.md)). Anything else,
  also a query string, is 404.
- Bodies of at most 1 KiB, JSON with exactly the expected fields, no repeated names, depth limit (`Json.kt`).
- Every value is checked against a strict pattern before use (`Rules.kt`): a run id is a lowercase UUID, a
  version is `MAJOR.MINOR.PATCH[-alpha|beta|rc.N]`, a copy id is `<UTC time>_<version>`. No value is ever a
  path, an image name or a command argument chosen by Magnest: image names are built from the fixed repository
  and the checked version.
- The target must be newer than the version in `.env`: no downgrades through the API. Going back happens only
  inside the updater, to the version it replaced.
- Only one update at a time (`busy` phases); the switch must name the same run and version that was downloaded.

## Official images only

- The image names are fixed in the updater at build time: `ghcr.io/projectmagnest/magnest:<version>` and
  `…/magnest-updater:<version>`.
- After pulling, each image must carry the labels the Release workflow sets:
  `org.opencontainers.image.source=https://github.com/projectmagnest/magnest-core` and
  `org.opencontainers.image.version=<version>`. A label alone is not a signature; the trust comes from the
  registry name, which only the project's Release workflow can push to. The labels catch a wrong tag or a mix-up.
  (Releases also have GitHub build attestations; checking them needs network access and a tool in the updater,
  which is left for later.)
- Before switching, compose.yaml must still run the official image of the old version for `magnest`
  (`updater.unexpected-image`); an admin who builds or pins their own image updates by hand.

## Only what an update changes

- Commands run without a shell, with fixed arguments, a timeout and a cap on output (`ProcessRunner`).
- Compose is only ever asked to `up --detach --no-deps --pull never` one service. It never runs `down`, `rm`,
  `volume`, `prune` or anything that removes containers' data. Media and database volumes are not mounted in the
  updater at all.
- Files it writes: one value in `.env` (`MAGNEST_VERSION`; its comment, owner and permissions are kept), its state, its key, and
  `restore-request.json` in the backups volume. It reads the copy's manifest and files to check them.
- The container: read-only root file system, `tmpfs /tmp`, all capabilities dropped but `CHOWN` and
  `DAC_OVERRIDE` (to keep the owner of `.env` and write into the backups volume), `no-new-privileges`, 256 MB.
- It updates itself only to the version it has just installed, from the same official repository.

## What remains

Anyone with root or Docker access on the host can do anything anyway; the updater does not protect against them.
An admin who does not want Docker access in any container removes the updater and updates by hand
([docker](../../docker/docs/updater.md#without-the-updater)).
