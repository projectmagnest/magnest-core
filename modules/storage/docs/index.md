# Storage context

[Back to documentation index](../../../docs/index.md)

Status: **not built yet.** Gradle modules, packages and the architecture test exist.

## Responsibility

Stored files and the storage layer: plain files on disk now, S3-compatible storage later. Image processing (WebP compression, previews) and duplicate detection by fingerprint.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `storage-api` | `io.projectmagnest.core.storage.api` | Facades, DTOs and events other contexts may use. |
| `storage-impl` | `io.projectmagnest.core.storage` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `storage`. Migrations: `storage-impl/src/main/resources/db/migration/storage/`. Planned tables from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
| `stored_file` | A file in storage: storage key, sha256, upload_sha256 (before compression), size, MIME type. |

## Requirements

Based on: [Backend: image files](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backend.md#image-files), [Content model: saving images](https://github.com/projectmagnest/magnest-prd/blob/main/concept/content-model.md#saving-images), [Backup](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backup.md).

## Notes for the implementation

- Files are never changed after they are saved, only added or removed; this keeps incremental backups simple.
- A file is removed only when nothing uses it any more.
- The storage location is configurable (`MAGNEST_MEDIA_DIR` in compose, mounted at `/var/lib/magnest/media`).
- Image processing is CPU work: run it with coroutines on a bounded dispatcher, never on request threads.

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/storage/storage.yaml` (API-first).
