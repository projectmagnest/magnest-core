# Content context

[Back to documentation index](../../../docs/index.md)

Status: **images, the library, collections and their sections, hidden collections, the item view, saving images, compressing saved
images and the trash are built** (server, and the
web app's features `library`, `collections`, `item-view`, `saving-images`, `trash`, see
[web structure](../../../web/docs/structure.md#routes)), with the disk warning and storage per user (CORE-IMG-11
to 13). Notes, snippets, tags and search come with their features; shared content in the trash (CORE-TRASH-7) with
sharing.

## Responsibility

The library: items (the root entity) with their media types (image so far; text: snippet or note later),
collections, the trash, and later tags and search. Content owns who may see an item; files themselves are stored by
the [storage](../../../modules/storage/docs/index.md) context.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `content-api` | `io.projectmagnest.core.content.api` | Facades, DTOs and events other contexts may use (none yet). |
| `content-impl` | `io.projectmagnest.core.content` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

content-impl uses storage-api (`ImageUploads`, `StoredFiles`, `FileRelease`, `DiskSpace`; implements `FileUsage`) and users-api
(`AccountPrincipal` for the signed-in user, `UserPurged`).

## Owned database schema

Postgres schema `content`, migrations `V202612210300__content_create_items_and_collections.sql`,
`V202612220100__content_trash_purge_at.sql`, `V202612231100__content_compression.sql`,
`V202612271000__content_sections.sql`, `V202612271100__content_hidden_collections.sql` and others in
`content-impl/src/main/resources/db/migration/content`.

| Table | Purpose |
| --- | --- |
| `item` | The root entity: owner, media type (`image`), title (≤ 200), description (≤ 2000), source URL, uploaded file name (≤ 255), `created_at` (= saved), `updated_at`, `deleted_at` and `purge_at` ([trash](trash.md)). |
| `image_item` | The item's stored file (`file_id`, storage's id) described as stored: format, width and height as shown, size, animated, whether an animated preview exists, whether it was saved as a screenshot and the app it was taken in (`screenshot_app`, MOB-IMG-4); how it is stored (original or compressed with which settings, the upload's size before) and "Keep original" ([compressing](compression.md)). |
| `collection` | Flat collections: owner, name (≤ 100, unique per owner ignoring case outside the trash), description, `created_at`, `sort_at`, `deleted_at`, `purge_at`, `hidden_at` ([hidden collections](hidden-collections.md)). |
| `collection_item` | An item in a collection since `added_at`, and its `section_id` there ([sections](sections.md)). Kept while either is in the trash, so both come back complete. |
| `section`, `deleted_section`, `deleted_section_item` | Sections of a collection, and deleted ones kept one hour for "Undo" ([sections](sections.md)). |
| `compression_run`, `compression_run_item` | Compressing several images in the background, one row per image with its outcome ([compressing](compression.md#compressing-several-images-compressionrunsusecase-runcompressionusecase)). |
| `upload_request` | `Idempotency-Key`s of uploads per owner, pending or with the answer they gave, for 90 days ([repeated requests](uploads.md#repeated-requests)). |

`owner_id` and `file_id` refer to other contexts by id only, without foreign keys. Deviations from the PRD data
model, on purpose: the image facts are columns of `image_item` instead of a JSONB `metadata` on `item` (fixed,
typed, needed by every grid); `collection.sort_at` keeps "newest addition, else creation" as a column so the
collections list can be paged with an index.

## Features

- [Saving images](uploads.md): the upload endpoint, duplicates, the save mode.
- [Library, collections and the item view](library.md): grids, orders, neighbours, collections, files and downloads.
- [Sections](sections.md): sections inside a collection, their order, moving images and "Undo".
- [Hidden collections](hidden-collections.md): the one rule which images the library shows, hiding and showing,
  moving a hidden collection to the trash with its images.
- [Compressing saved images](compression.md): how an image is stored, the suggestion, compressing one or many,
  the save options.
- [Trash](trash.md): moving to the trash, the trash page, restoring, deleting forever, the setting and the clean-up.

## Requirements

[Saving images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md),
[Library](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/library.md),
[Collections](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/collections.md),
[Sections](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/sections.md),
[Hidden collections](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/hidden-collections.md),
[Item view](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/item-view.md),
[Trash](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/trash.md),
[Compressing saved images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/compressing-saved-images.md); also
[Content model](https://github.com/projectmagnest/magnest-prd/blob/main/concept/content-model.md),
[Data model](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/data-model.md#items-and-files).

## Endpoints

All in `api-spec/src/main/openapi/content/content.yaml`, tags `images`, `library`, `collections`, `sections`, `hidden-collections`, `items`, `trash`, `compression`. Every one
needs sign-in and works on the caller's own content only; someone else's item or collection is answered exactly
like one that does not exist (404). Apps and extensions with a token may call only the endpoints content declares in
`config/ContentAppTokenEndpoints` ([auth: app tokens](../../../modules/auth/docs/app-tokens.md#what-a-token-may-call)).

| Endpoint | Story |
| --- | --- |
| `POST /api/v1/images?mode=&collectionId=&sectionId=&duplicates=&fileName=&sourceUrl=&screenshot=&screenshotApp=` (raw body, header `Idempotency-Key`) | CORE-IMG-1 to 7, 10, EXT-IMG-1, 5, EXT-QUEUE-3, MOB-IMG-4 |
| `GET /api/v1/collection-names` (ids and names of every collection outside the trash, in the collections list's order, not paged) | EXT-IMG-2 |
| `GET /api/v1/images/limits` (largest file, most pixels) | CORE-IMG-4, 5 |
| `GET /api/v1/images/save-options` (limits, size and quality, originals allowed, last choice, disk state) | CORE-IMG-3, 14, 16 |
| `PUT /api/v1/items/{id}/keep-original`, `POST /api/v1/items/{id}/compression`, `POST /api/v1/items/compression-estimate` | CORE-COMP-2, 3, 4 |
| `POST, GET /api/v1/compression-runs`, `GET /api/v1/compression-runs/{id}`, `POST …/{id}/seen` | CORE-COMP-4 |
| `GET /api/v1/images/disk-space` (`ok`/`low`/`full`; free and total bytes for admins) | CORE-IMG-11, 12 |
| `GET /api/v1/library/items`, `/library/unsorted/items`, `/library/counts` | CORE-LIB-1, CORE-COL-8 |
| `GET, POST /api/v1/collections`; `GET, PUT, DELETE /api/v1/collections/{id}` (`?withImages=true`) | CORE-COL-1 to 5, 7, CORE-HID-6 |
| `PUT, DELETE /api/v1/collections/{id}/hidden`; `GET …/trash-check` ([hidden collections](hidden-collections.md)) | CORE-HID-1, 2, 6 |
| `GET, POST /api/v1/collections/{id}/items` (`?outsideSections=true`); `POST …/items/removal` | CORE-COL-4, 6, CORE-LIB-4, CORE-ITEM-4, CORE-SEC-2 |
| `/api/v1/collections/{id}/sections…`, `POST /api/v1/collections/{id}/item-sections` ([sections](sections.md#endpoints-tag-sections-sectionscontroller-sectionsusecase)) | CORE-SEC-1 to 9 |
| `GET /api/v1/items/{id}?in=&collectionId=&sectionId=`; `PUT …/details` | CORE-ITEM-1 to 5, CORE-SEC-3, 6 |
| `GET /api/v1/items/{id}/file`, `/preview/{small,medium,animated}`, `/download?format=` | CORE-ITEM-1, 6, CORE-IMG-8, 9 |
| `POST /api/v1/items/trash`, `/items/collection-count` | CORE-ITEM-7, CORE-LIB-3, 4 |
| `POST /api/v1/items/restore`, `/api/v1/collections/{id}/restore` (`?withImages=true`; "Undo", restoring) | CORE-TRASH-1, 3, CORE-COL-7, CORE-HID-6 |
| `GET /api/v1/trash`, `/trash/items`, `/trash/collections`, `/trash/items/{id}`, `/trash/items/{id}/preview/{size}` | CORE-TRASH-2 |
| `POST /api/v1/trash/items/deletion`, `DELETE /api/v1/trash/collections/{id}`, `POST /api/v1/trash/emptying` | CORE-TRASH-4 |

### Error codes

| Code | Status | When |
| --- | --- | --- |
| `content.item-not-found` | 404 | The item does not exist, is in the trash or is someone else's; also an image to add to a collection. |
| `content.collection-not-found` | 404 | The same for a collection, also `in=collection` without `collectionId`. |
| `content.section-not-found` | 404 | Not a section of this collection (also of another user's), or a deleted one that can no longer be put back. |
| `content.section-name-invalid` | 422 | Section name empty or longer than 100 characters. |
| `content.section-name-taken` | 409 | The collection has a section with that name, ignoring case. |
| `content.preview-not-found` | 404 | No preview of that kind (an animated preview of a still image). |
| `content.collection-name-invalid` | 422 | Name empty or longer than 100 characters. |
| `content.collection-name-reserved` | 422 | "Unsorted" or "Magpie", ignoring case. |
| `content.collection-name-taken` | 409 | The user has a collection with that name outside the trash, ignoring case. |
| `content.collection-description-invalid` | 422 | Longer than 2000 characters. |
| `content.title-invalid`, `content.description-invalid` | 422 | Item title over 200, description over 2000 characters. |
| `content.too-many-items` | 422 | 0 or more than 500 items in one request. |
| `content.file-name-invalid` | 400 | Upload file name longer than 255 characters. |
| `content.source-url-invalid` | 400 | `sourceUrl` not an absolute `http`/`https` address, or over 2048 characters. |
| `content.idempotency-key-invalid` | 400 | `Idempotency-Key` is not a UUID. |
| `content.image-animated`, `content.image-already-compressed`, `content.compression-not-smaller` | 409 | Compressing an image that cannot be compressed ([compressing](compression.md)). |
| `content.compression-run-not-found` | 404 | A compression run that does not exist or is someone else's. |
| `content.upload-in-progress` | 409 | Another request with the same key is still saving; `Retry-After` says when to ask again. |
| `storage.image-*`, `storage.disk-full` | 422, 409 | From storage, see [image processing](../../../modules/storage/docs/image-processing.md). |

## Built so far

| Topic | Where |
| --- | --- |
| Upload | `UploadImageUseCase`, `adapter/inbound/rest/ImagesController`, `domain/Texts.kt` (`UploadFileName`, `SourceUrl`, `IdempotencyKey`), `JooqUploadRequestRepository` ([uploads](uploads.md)) |
| Collection names for the extension | `ListCollectionNamesUseCase`, `JooqCollectionNameList`, `CollectionsController.listCollectionNames` |
| Endpoints for app tokens | `config/ContentAppTokenEndpoints` |
| Grids | `LibraryUseCase`, `CollectionsUseCase.items`, `adapter/outbound/persistence/JooqItemListings` |
| Collections | `CollectionsUseCase`, `JooqCollectionRepository` (+ `CollectionDetailsReader`), `CollectionsController`, `domain/Texts.kt` (`CollectionName`) |
| Sections | `SectionsUseCase`, `SectionsController`, `JooqSectionRepository` (+ `SectionDetailsReader`), `JooqDeletedSectionRepository` ("Undo"), `domain/Sections.kt`, `domain/Texts.kt` (`SectionName`) ([sections](sections.md)) |
| Hidden collections | `HidingUseCase`, `HiddenCollectionsController`, `JooqCollectionVisibility`, `LibraryRule` (the rule, used by `JooqItemListings` and `JooqItemRepository.findDuplicate`) ([hidden collections](hidden-collections.md)) |
| Item view, files | `ItemsUseCase`, `ItemFilesUseCase`, `ItemsController`, `domain/DownloadName` |
| Trash page, deleting forever | `TrashUseCase`, `TrashController`, `JooqTrashRepository`, `TrashRows.kt`, `domain/Trash.kt` (`TrashPeriod`), `FileReleases.kt` |
| Trash setting | `config/TrashProperties`, `TrashDaysFailureAnalyzer` (CORE-TRASH-6) |
| Automatic removal | `PurgeContentUseCase`, `adapter/inbound/schedule/ContentCleanupJob` (start + hourly), `adapter/inbound/event/ContentUserEventsListener`, `JooqContentCleanupRepository` |
| Files still used | `FileUsageUseCase`, `adapter/inbound/facade/ContentFileUsage` (storage-api `FileUsage`) |
| Storage per user | `FileUsageUseCase.storageBytes`, `adapter/inbound/facade/ContentStorageUsage` (users-api `StorageUsage`, Admin › Users, CORE-IMG-13): distinct stored files per owner, trash included, `JooqStorageUsageReader` |
| Compressing, save options | `CompressImageUseCase`, `CompressionChoicesUseCase`, `CompressionRunsUseCase`, `RunCompressionUseCase`, `BackfillStorageDetailsUseCase`, `SaveOptionsUseCase`, `CompressionController`, `adapter/inbound/schedule/CompressionRunWorker` ([compressing](compression.md)) |
| Disk warning | `RoomForImagesUseCase` (storage-api `DiskSpace`; numbers only for admins), `ImagesController.getDiskSpace` |
| Wiring | `config/ContentModuleConfiguration`, `config/ContentInsideCollectionsConfiguration` (sections, hiding), `config/ContentTrashConfiguration` |

## Tests

- Unit: `domain/ContentRulesTest`, `application/usecase/ContentUseCasesTest` (MockK), `UploadImageUseCaseTest`
  (`InMemoryUploadRequests`), `CompressImageUseCaseTest`, `config/TrashPropertiesTest`,
  `ArchitectureTest`.
- Component (`@ComponentTest`, fake storage `FakeStorage`, movable `TestClock`, `ContentClient`):
  `ImageUploadComponentTest`, `LibraryComponentTest`, `CollectionsComponentTest`, `ItemViewComponentTest`,
  `ContentCleanupComponentTest`, `DiskSpaceComponentTest` (`FakeStorage.disk`), `ContentStorageUsageComponentTest`,
  `TrashComponentTest`, `ExtensionUploadComponentTest`, `PhoneUploadComponentTest`, `CompressionComponentTest`,
  `SectionsComponentTest`, `SectionTablesComponentTest` (what the database guarantees), `HiddenCollectionsComponentTest`,
  `LibraryAtScaleComponentTest` (10,000 images, 200 sections: plans and times), `UpdateFromAlpha3ComponentTest`
  (a database of release 0.1.0-alpha.3 with real-looking data, updated: every list answers as before). The users context is not on the
  classpath: `FakeUsers` answers each user's image settings (default 1024 px, 95 %). `FakeStorage` also implements `FileRelease` (asks content's `FileUsage`, records
  `releaseRequests`).
  `signedInAs(user, admin = true)` for what only admins see.
- Integration (`:app`, real storage and libvips, contract checked): `SavingImagesIntegrationTest`,
  `TrashIntegrationTest`, `BrowserExtensionIntegrationTest`, `AndroidAppIntegrationTest` (every endpoint the Android
  app uses, with two members' tokens kept apart).
