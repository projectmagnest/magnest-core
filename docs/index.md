# magnest-core documentation

The navigator for this repository. Every document lives next to the code it describes (`<module>/docs/`);
the folders below are **symlinks** to those places, so the whole documentation can be browsed from here.

Requirements, concepts and designs are in the PRD repository
[magnest-prd](https://github.com/projectmagnest/magnest-prd) ([index](https://github.com/projectmagnest/magnest-prd/blob/main/index.md)).
This repository documents how they are built.

## Start here

- [Architecture overview](architecture-overview.md): modules, dependencies, layers and the main decisions
- [Architecture rules](platform/architecture-rules/rules.md): what the build and ArchUnit enforce
- [Test levels](platform/testing/test-levels.md): unit, component, integration, contract and E2E tests
- [Build](build-logic/index.md): convention plugins, code generation and quality gates

## Bounded contexts

| Context | Status | Documentation |
| --- | --- | --- |
| setup | Built: first start, setup page, setup code, secret key, HTTPS rules (CORE-START-1 to 6) | [modules/setup](modules/setup/index.md) |
| users | Accounts, roles, first admin, password changes, reset links, account notices, image save mode | [modules/users](modules/users/index.md) |
| auth | Signing in (CORE-AUTH-1 to 6, 8 to 10, 12): sessions, CSRF, slowing down guessing, second factor, recovery codes, devices, password, reset links | [modules/auth](modules/auth/index.md) |
| content | Server built: saving images, library, collections, item view, trash (CORE-IMG, LIB, COL, ITEM, TRASH-1 to 6); web app: library, collections, item view, saving images, disk warning and storage per user, trash | [modules/content](modules/content/index.md) |
| canvas | Planned | [modules/canvas](modules/canvas/index.md) |
| sharing | Planned; holds the trash rule for shared content (CORE-TRASH-7) | [modules/sharing](modules/sharing/index.md) |
| backup | Built: the copy of the database and keys before every update and putting it back (CORE-UPD-8); nightly backups planned | [modules/backup](modules/backup/index.md) |
| updates | Built: daily check, banner, Update button, updating and going back with the updater (CORE-UPD-1 to 8) | [modules/updates](modules/updates/index.md) |
| storage | Media folder check on start; image files: receiving, libvips processing, previews, clean-up; free disk space (media and database disk) | [modules/storage](modules/storage/index.md) |

## Shared modules

| Module | Documentation |
| --- | --- |
| `platform:common`: shared kernel, error codes | [platform/common](platform/common/index.md) |
| `platform:web`: problem details, clock | [platform/web](platform/web/index.md) |
| `platform:persistence`: jOOQ helpers, keyset paging | [platform/persistence](platform/persistence/index.md), [paging](platform/persistence/paging.md) |
| `platform:architecture-rules`: ArchUnit rules | [platform/architecture-rules](platform/architecture-rules/index.md) |
| `platform:testing`: test infrastructure | [platform/testing](platform/testing/index.md) |
| `api-spec`: the HTTP API contract | [api-spec](api-spec/index.md), [conventions](api-spec/api-conventions.md), [versioning](api-spec/versioning.md) |

## Application, web and running

| Module | Documentation |
| --- | --- |
| `app`: the runnable server | [app](app/index.md), [configuration](app/configuration.md), [admin command](app/admin-command.md), [database updates](app/database-updates.md) |
| `web`: React web app | [web](web/index.md), [structure](web/structure.md), [UI kit](web/ui-kit.md), [testing](web/testing.md) |
| Docker image and Compose | [docker](docker/index.md) (installing a release, updating), [updater in Compose](docker/updater.md), [releasing](docker/releasing.md) |
| `updater`: the program that updates Magnest | [updater](updater/index.md), [security](updater/security.md), [API](updater/api.md) |

## Writing documentation

See the `docs` skill (`.claude/skills/docs/SKILL.md`). In short: document every feature, rule and decision in
the module that owns it, add the page to that module's `index.md`, and add new modules to this page with a
symlink.
