# Releasing

[Back to docker](index.md)

How a version of Magnest is numbered, released and published
([PRD: releases and versions](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/releases.md),
stories [CORE-REL-1 to 4](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/releases.md)).
Installing and updating a release: [index](index.md#installing-a-release).

## Versions

- One version for the server and its web app, [semantic versioning](https://semver.org): `0.2.1`, alphas
  `0.1.0-alpha.1`. An alpha comes before the version it names. The API keeps its own version
  ([API versioning](../../api-spec/docs/versioning.md)); the release notes name it.
- The version comes from the release, never from a file: `./gradlew ... -Pmagnest.version=0.1.0-alpha.1`
  (`app/build.gradle.kts`, which accepts only `dev`, `X.Y.Z` and `X.Y.Z-alpha.N`). Every other build is `dev`. It
  reaches the server through `build-info.properties` (`serverVersion` of `GET /api/v1/server/info`, Admin › Updates,
  the sign-in footer, the image label `org.opencontainers.image.version`).
- Git tags: `v0.1.0-alpha.1`. Image tags and `.env` use the version without `v`.

## Next version

`scripts/release/next_version.py` (tests: `test_next_version.py`; `test_release_notes.py` covers the notes; both run by `./gradlew check` as `releaseScriptTest`).
Input: the existing `v*` tags, the change (patch, minor, major) and alpha or not.

- The change is applied to the newest **stable** release (`0.0.0` before the first one).
- An alpha gets the next free number of that version.
- The result must be newer than every existing release; otherwise the release stops and says so.

| Tags | Choice | Result |
| --- | --- | --- |
| none | minor, alpha | `0.1.0-alpha.1` |
| `v0.1.0-alpha.1` | minor, alpha | `0.1.0-alpha.2` |
| `v0.1.0-alpha.2` | minor | `0.1.0` |
| `v0.1.0` | minor, alpha | `0.2.0-alpha.1` |
| `v0.1.0`, `v0.2.0-alpha.2` | patch, alpha | refused: `0.1.1-alpha.1` is not newer than `0.2.0-alpha.2` |

## Workflows

| File | When | Does |
| --- | --- | --- |
| `.github/workflows/checks.yml` | called by the two below | job `check`: `./gradlew check --continue` in a `debian:trixie` container with libvips 8.16 (Ubuntu 24.04's 8.15 does not refuse damaged JPEGs; the image has 8.18), Testcontainers through the runner's Docker socket. Job `e2e`: `:web:e2eTest` on the runner against the image; for a release it also uploads the tested jar and the release files |
| `.github/workflows/ci.yml` | every pull request, every push to `master` | `checks.yml` with version `dev` |
| `.github/workflows/release.yml` | by hand: Actions › Release › Run workflow | the release, below |
| `.github/release.yml` | release notes | groups merged pull requests by label: `feature` → New, `fix` → Fixed, others → Other changes; `skip-release-notes` leaves one out |

Rules: top-level `permissions: {}` and per job only what it needs; every action pinned to a commit SHA with its version
in a comment (update both together); `persist-credentials: false`; inputs reach scripts only through `env`, never
inside `run:` text. Check with `docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:latest`.

### Release workflow

Inputs: **What changed** (patch, minor, major), **Alpha** (yes by default), **What admins have to do** (optional
text for the notes). Only `master` is released, one run at a time (`concurrency: release`). Every job checks out the
same commit (`github.sha`).

| Job | Permissions | Does |
| --- | --- | --- |
| `version` | `contents: read` | refuses other branches, reads the `v*` tags, runs `next_version.py` |
| `checks` | `contents: read` | `checks.yml` with the release version (both jobs must pass), uploads `magnest.jar`, `compose.yaml`, `default.env.example` (from `docker/.env.example`), `magnest-api.yaml` (`:app:releaseFiles`) |
| `image` | `contents: read`, `packages: write`, `id-token: write`, `attestations: write` | builds the tested jar into the image for `linux/amd64` and `linux/arm64` (QEMU), and the tested updater libraries into `magnest-updater`; pushes both **by digest only, without a tag**, starts Magnest on both platforms with a throwaway PostgreSQL (`scripts/release/smoke-test.sh`: healthy, right `serverVersion`) and the updater (`scripts/release/smoke-test-updater.sh`: labels, healthy, a key, refuses requests without it, Compose present), adds the build attestations when the repository is public |
| `release` | `contents: write`, `packages: write` | 1. draft release with notes (`scripts/release/release-notes.sh` + notes generated from merged pull requests since the previous tag) and the three files; alphas are pre-releases. 2. image tags `X.Y.Z…` on both digests (the updater first, so that a Magnest that can be installed always has its updater). 3. publish the draft, which creates the git tag. 4. stable only: image tags `latest` |
| `cleanup` | `contents: write` | after a failure: deletes the draft, never a published release |

`:app:releaseFiles -Pmagnest.version=X` writes `app/build/release/`: `docker/compose.yaml` and `docker/.env.example`
with their placeholder `MAGNEST_VERSION=dev` replaced by `MAGNEST_VERSION=X` (it must appear exactly once in each), and
the bundled API description.

### When a step fails

No git tag and no public release exist until the image and every file are in place: the tag is created by publishing,
the last step but one.

| Fails in | Left behind | What to do |
| --- | --- | --- |
| `version` | nothing | fix the choice, run again |
| `checks` | nothing | fix, run again (same version: no tag was made) |
| `image` (push, smoke test) | image digests without a tag in GHCR; Compose cannot find them | run again. Untagged versions can be deleted in the package settings |
| `release` 1 (draft) | untagged digests, maybe a draft (only maintainers see drafts) | `cleanup` deletes the draft; run again or "Re-run failed jobs" |
| `release` 2 (version tag) | the image tag may exist without a release | "Re-run failed jobs" (same version), or run again: the tag is moved to the new digest. Nothing points admins to the version before its release exists |
| `release` 3 (publish) | image tag, draft deleted by `cleanup` | "Re-run failed jobs": the draft is made again and published |
| `release` 4 (`latest`) | the release is published, `latest` still on the previous stable version | "Re-run failed jobs": the job sees the published release and only sets the tags. Our Compose file never uses `latest` |

"Re-run failed jobs" keeps the outputs of the jobs that passed, so the version stays the same. Every step of the
`release` job can run again: a leftover draft is replaced, image tags are set again, publishing is skipped when done.

## One-time setup on GitHub

- **Package visibility.** The first push creates the package `ghcr.io/projectmagnest/magnest`, private like a
  package from a private repository. Make it public once (package settings › Change visibility), so that servers
  download it without an account (CORE-REL-1). Check that the package is linked to `magnest-core` and that the
  repository has write access to it (package settings › Manage Actions access). **The same once for
  `ghcr.io/projectmagnest/magnest-updater`**, created by the first release with the updater (0.1.0-alpha.2): until
  it is public, `docker compose pull` of that release fails for everyone.
- **Labels** `feature`, `fix` and `skip-release-notes` for pull requests.
- **Workflow permissions:** the default `GITHUB_TOKEN` permission can stay "read"; the jobs ask for more themselves.
- While the repository is private the images have no build attestation (the step is skipped with a notice), and
  the update check (CORE-UPD-1) cannot read the releases: it asks GitHub's API without a token.

## Checking locally

```bash
./gradlew :app:dockerImageMultiArch                       # both platforms build (Docker Desktop has QEMU)
./gradlew :app:dockerImage :app:releaseFiles -Pmagnest.version=0.1.0-alpha.1
scripts/release/smoke-test.sh ghcr.io/projectmagnest/magnest:0.1.0-alpha.1 linux/arm64 0.1.0-alpha.1
./gradlew :updater:dockerImage -Pmagnest.version=0.1.0-alpha.1
scripts/release/smoke-test-updater.sh ghcr.io/projectmagnest/magnest-updater:0.1.0-alpha.1 linux/arm64 0.1.0-alpha.1
python3 -I scripts/update-test/images.py && python3 -I scripts/update-test/scenarios.py   # updates, ~40 min
printf 'v0.1.0-alpha.1\n' | scripts/release/next_version.py --change minor --alpha true
```
