# Content context

[Back to documentation index](../../../docs/index.md)

Status: **images, the library, collections, the item view and saving images are built** (server, and the web
app's features `library`, `collections`, `item-view`, `saving-images`, see
[web structure](../../../web/docs/structure.md#routes)), with the disk warning and storage per user (CORE-IMG-11
to 13). Notes, snippets, tags, search and the trash page come with their features.

## Responsibility

The library: items (the root entity) with their media types (image so far; text: snippet or note later),
collections, the trash, and later tags and search. Content owns who may see an item; files themselves are stored by
the [storage](../../../modules/storage/docs/index.md) context.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `content-api` | `io.projectmagnest.core.content.api` | Facades, DTOs and events other contexts may use (none yet). |
| `content-impl` | `io.projectmagnest.core.content` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

content-impl uses storage-api (`ImageUploads`, `StoredFiles`; implements `FileUsage`) and users-api
(`AccountPrincipal` for the signed-in user, `UserPurged`).

## Owned database schema

Postgres schema `content`, migration `V202612210300__content_create_items_and_collections.sql`.

| Table | Purpose |
| --- | --- |
| `item` | The root entity: owner, media type (`image`), title (≤ 200), description (≤ 2000), source URL, uploaded file name (≤ 255), `created_at` (= saved), `updated_at`, `deleted_at` (trash). |
| `image_item` | The item's stored file (`file_id`, storage's id) described as stored: format, width and height as shown, size, animated, whether an animated preview exists. |
| `collection` | Flat collections: owner, name (≤ 100, unique per owner ignoring case outside the trash), description, `created_at`, `sort_at`, `deleted_at`. |
| `collection_item` | An item in a collection since `added_at`. Kept while either is in the trash, so both come back complete. |

`owner_id` and `file_id` refer to other contexts by id only, without foreign keys. Deviations from the PRD data
model, on purpose: the image facts are columns of `image_item` instead of a JSONB `metadata` on `item` (fixed,
typed, needed by every grid); `collection.sort_at` keeps "newest addition, else creation" as a column so the
collections list can be paged with an index.

## Features

- [Saving images](uploads.md): the upload endpoint, duplicates, the save mode.
- [Library, collections and the item view](library.md): grids, orders, neighbours, collections, files and downloads.
- [Trash](trash.md): moving to the trash and removing for good.

## Requirements

[Saving images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md),
[Library](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/library.md),
[Collections](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/collections.md),
[Item view](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/item-view.md); also
[Content model](https://github.com/projectmagnest/magnest-prd/blob/main/concept/content-model.md),
[Data model](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/data-model.md#items-and-files).

## Endpoints

All in `api-spec/src/main/openapi/content/content.yaml`, tags `images`, `library`, `collections`, `items`. Every one
needs sign-in and works on the caller's own content only; someone else's item or collection is answered exactly
like one that does not exist (404).

| Endpoint | Story |
| --- | --- |
| `POST /api/v1/images?mode=&collectionId=&duplicates=&fileName=` (raw body) | CORE-IMG-1 to 7, 10 |
| `GET /api/v1/images/limits` (largest file, most pixels) | CORE-IMG-4, 5 |
| `GET /api/v1/images/disk-space` (`ok`/`low`/`full`; free and total bytes for admins) | CORE-IMG-11, 12 |
| `GET /api/v1/library/items`, `/library/unsorted/items`, `/library/counts` | CORE-LIB-1, CORE-COL-8 |
| `GET, POST /api/v1/collections`; `GET, PUT, DELETE /api/v1/collections/{id}` | CORE-COL-1 to 5, 7 |
| `GET, POST /api/v1/collections/{id}/items`; `POST …/items/removal` | CORE-COL-4, 6, CORE-LIB-4, CORE-ITEM-4 |
| `GET /api/v1/items/{id}?in=&collectionId=`; `PUT …/details` | CORE-ITEM-1 to 5 |
| `GET /api/v1/items/{id}/file`, `/preview/{small,medium,animated}`, `/download?format=` | CORE-ITEM-1, 6, CORE-IMG-8, 9 |
| `POST /api/v1/items/trash`, `/items/collection-count` | CORE-ITEM-7, CORE-LIB-3, 4 |
| `POST /api/v1/items/restore`, `/api/v1/collections/{id}/restore` ("Undo") | CORE-TRASH-1, CORE-COL-7 |

### Error codes

| Code | Status | When |
| --- | --- | --- |
| `content.item-not-found` | 404 | The item does not exist, is in the trash or is someone else's; also an image to add to a collection. |
| `content.collection-not-found` | 404 | The same for a collection, also `in=collection` without `collectionId`. |
| `content.preview-not-found` | 404 | No preview of that kind (an animated preview of a still image). |
| `content.collection-name-invalid` | 422 | Name empty or longer than 100 characters. |
| `content.collection-name-reserved` | 422 | "Unsorted" or "Magpie", ignoring case. |
| `content.collection-name-taken` | 409 | The user has a collection with that name outside the trash, ignoring case. |
| `content.collection-description-invalid` | 422 | Longer than 2000 characters. |
| `content.title-invalid`, `content.description-invalid` | 422 | Item title over 200, description over 2000 characters. |
| `content.too-many-items` | 422 | 0 or more than 500 items in one request. |
| `content.file-name-invalid` | 400 | Upload file name longer than 255 characters. |
| `storage.image-*`, `storage.disk-full` | 422, 409 | From storage, see [image processing](../../../modules/storage/docs/image-processing.md). |

## Built so far

| Topic | Where |
| --- | --- |
| Upload | `UploadImageUseCase`, `adapter/inbound/rest/ImagesController`, `domain/Texts.kt` (`UploadFileName`) |
| Grids | `LibraryUseCase`, `CollectionsUseCase.items`, `adapter/outbound/persistence/JooqItemListings` |
| Collections | `CollectionsUseCase`, `JooqCollectionRepository` (+ `CollectionDetailsReader`), `CollectionsController`, `domain/Texts.kt` (`CollectionName`) |
| Item view, files | `ItemsUseCase`, `ItemFilesUseCase`, `ItemsController`, `domain/DownloadName` |
| Trash and removal | `PurgeContentUseCase`, `adapter/inbound/schedule/ContentCleanupJob`, `adapter/inbound/event/ContentUserEventsListener`, `JooqContentCleanupRepository` |
| Files still used | `FileUsageUseCase`, `adapter/inbound/facade/ContentFileUsage` (storage-api `FileUsage`) |
| Storage per user | `FileUsageUseCase.storageBytes`, `adapter/inbound/facade/ContentStorageUsage` (users-api `StorageUsage`, Admin › Users, CORE-IMG-13): distinct stored files per owner, trash included, `JooqStorageUsageReader` |
| Disk warning | `RoomForImagesUseCase` (storage-api `DiskSpace`; numbers only for admins), `ImagesController.getDiskSpace` |
| Wiring | `config/ContentModuleConfiguration` |

## Tests

- Unit: `domain/ContentRulesTest`, `application/usecase/ContentUseCasesTest` (MockK), `ArchitectureTest`.
- Component (`@ComponentTest`, fake storage `FakeStorage`, movable `TestClock`, `ContentClient`):
  `ImageUploadComponentTest`, `LibraryComponentTest`, `CollectionsComponentTest`, `ItemViewComponentTest`,
  `ContentCleanupComponentTest`, `DiskSpaceComponentTest` (`FakeStorage.disk`), `ContentStorageUsageComponentTest`.
  `signedInAs(user, admin = true)` for what only admins see.
- Integration (`:app`, real storage and libvips, contract checked): `SavingImagesIntegrationTest`.
