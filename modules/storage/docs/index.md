# Storage context

[Back to documentation index](../../../docs/index.md)

Status: **media folder check, receiving and processing images, stored files and their cleanup, free disk space
built** (CORE-START-1, CORE-IMG-3, 4, 5, 8, 9, 11, 12).

## Responsibility

Stored files and the storage layer: plain files on disk now, S3-compatible storage later. Receiving uploads,
image processing with libvips (WebP compression, previews, conversions for downloading), fingerprints for duplicate
detection, removing files nothing uses any more. Storage does not know items or users: permission checks and the
duplicate rule belong to content, which uses the facades below.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `storage-api` | `io.projectmagnest.core.storage.api` | `ImageUploads` (receive → store or discard, `limits()` for clients), `StoredFiles` (by fingerprint, open, convert, compress a stored image, release the replaced original, estimate, which are compressed), `CompressionSettings`, `CompressionDetails`, `CompressionOutcome`, `DiskSpace` (free space, see [disk space](disk-space.md)), `FileUsage` (implemented by content's `ContentFileUsage`), `StoredFileId`, `ImageFormat`, `SaveMode`, `FileVariant`, `ImageRejection` with its exceptions. |
| `storage-impl` | `io.projectmagnest.core.storage` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `storage`. Migrations: `storage-impl/src/main/resources/db/migration/storage/`.

| Table | Purpose |
| --- | --- |
| `stored_file` | A file stored once: `storage_key` (path in the media folder), `sha256` of the stored bytes (unique), `upload_sha256` (before compression), `size`, `mime_type`, `created_at`, `claimed_at` (last saved or reused; see [daily clean-up](#daily-clean-up)). Indexes: `upload_sha256`, `(claimed_at, id)`. |

`claimed_at` is an addition to the PRD data model: it protects a file that was just reused from being removed as
unused before its new item is recorded.

## Requirements

Based on: [Saving images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md), [Backend: image files](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backend.md#image-files), [Content model: saving images](https://github.com/projectmagnest/magnest-prd/blob/main/concept/content-model.md#saving-images), [Backup](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backup.md).

How images are checked, compressed and previewed: [image processing](image-processing.md).

## Media folder layout

| Path | Content |
| --- | --- |
| `files/<2>/<2>/<id>` | The stored file, named by the stored file's id (first two and next two characters as folders). Never changed after it is written. |
| `previews/<2>/<2>/<id>-s.webp`, `-m.webp`, `-a.webp` | Small (400 px wide), medium (1200 px) and, for animated GIF and WebP, an animated small preview. Can always be made again from the stored file. |
| `tmp/<token>/` | An upload waiting for a decision, and the work files made from it. Same disk, so files are installed by an atomic move. |

The location is configurable: `magnest.storage.media-dir` (`MAGNEST_STORAGE_MEDIA_DIR`, default
`/var/lib/magnest/media`). In Docker, `MAGNEST_MEDIA_DIR` in `.env` chooses the host folder mounted there.

## Daily clean-up

`StorageCleanupJob` (`magnest.storage.cleanup-cron`, default 03:50) runs `CleanUpStorageUseCase`:

1. Temporary uploads older than an hour (aborted requests, crashes).
2. Files under `files/` older than an hour without a row (a crash after the files were moved into place and before
   the row was written), with their previews.
3. Stored files that no item uses any more: rows whose `claimed_at` is more than a day ago are checked in batches
   of 500 with `FileUsage` (content); unused ones are deleted with a conditional `DELETE … WHERE claimed_at < …`, so a
   file reused in the meantime stays. Without a `FileUsage` bean every file counts as used.

## Releasing files

storage-api `FileRelease.releaseIfUnused(ids)` (`FileReleaseAdapter` → `CleanUpStorageUseCase.releaseIfUnused`) is
called by content right after it deleted items for good (CORE-TRASH-4, 5), so that the space is free at once. Like
step 3 above, it asks `FileUsage` and deletes conditionally, but with an hour instead of a day: a file saved or reused
in the last hour (an upload about to point to it) stays for the daily clean-up. It needs no free disk space.

`StoredFiles.releaseReplaced(id)` (`CleanUpStorageUseCase.releaseReplaced`) is called by content after it pointed an
image to its compressed version (CORE-COMP-3, 4). The same check with 10 minutes instead of an hour (decision Q12 of
compression: an upload reusing a file points to it within milliseconds), and it answers the bytes freed, which content
shows; 0 when the original stays.

## Built so far

| Topic | Where | Notes |
| --- | --- | --- |
| Media folder on start | `config/StorageProperties`, `adapter/outbound/file/MediaFolder`, `config/StorageModuleConfiguration` | Created if missing and checked for writing while the server starts (CORE-START-1). If it cannot be written, the server refuses to start; `MediaFolderFailureAnalyzer` names the folder and the setting. Test: `MediaFolderTest`. |
| libvips on start | `adapter/outbound/image/Libvips`, `config/LibvipsFailureAnalyzer` | Started when the `imageProcessor` bean is created; without libvips the server refuses to start and says what to install. On a Mac it points vips-ffm to Homebrew's libraries. |
| Receiving an image | `ReceiveImageUseCase`, `adapter/outbound/file/FileUploadArea`, `domain/ImageSniffer`, `PngAnimation`, `ImageLimits` | Size limit while streaming, format by content, pixel limit from the header (CORE-IMG-4, 5). |
| Storing an image | `StoreImageUseCase`, `adapter/outbound/file/FileMediaStore`, `adapter/outbound/image/VipsImageProcessor`, `ThreadPoolProcessingSlots`, `adapter/outbound/persistence/JooqStoredFileRepository` | Compression, previews, stored once (CORE-IMG-3, 8, 9). |
| Reading files | `StoredFilesUseCase`, `adapter/inbound/facade/StoredFilesAdapter` | By fingerprint (CORE-IMG-7), files and previews, JPEG/PNG conversion (CORE-ITEM-6). |
| Compressing a stored image | `CompressStoredImageUseCase`, `StoreFileUseCase` (shared with storing an upload), `domain/Compression.kt` | Target size, WebP, fingerprint kept, estimate (CORE-IMG-14, CORE-COMP-3 to 5): [image processing](image-processing.md#compress-a-stored-image-compressstoredimageusecase). |
| Clean-up | `CleanUpStorageUseCase`, `adapter/inbound/schedule/StorageCleanupJob` | See above. |
| Releasing files | `CleanUpStorageUseCase.releaseIfUnused`, `adapter/inbound/facade/FileReleaseAdapter` | See [releasing files](#releasing-files). |
| Free disk space | `DiskSpaceUseCase`, `domain/DiskThresholds`, `adapter/outbound/file/FileStoreDiskProbe`, `adapter/inbound/facade/DiskSpaceAdapter` | Low and full, media and database disk (CORE-IMG-11, 12): [disk space](disk-space.md). |

Tests: unit `ImageSnifferTest`, `PngAnimationTest`, `ImageRulesTest`, `SaveImageUseCasesTest`,
`StoredFilesAndCleanupTest`, `CompressionRulesTest` (fakes in `Fakes.kt`); component `ImageUploadsComponentTest` (every format with real
libvips, fixtures in `componentTest/resources/images`, made by `scripts/make-image-fixtures.py`),
`StorageCleanupComponentTest`, `DiskFullComponentTest`, `DiskLowComponentTest`; unit `DiskThresholdsTest`. The size
report `CompressionSizeReport` runs only on request ([sizes](image-processing.md#sizes)).

## Endpoints

None: content serves files after its own permission check. Error codes of rejected images (`storage.image-*`,
`storage.disk-full`) reach clients through content's upload endpoint.
