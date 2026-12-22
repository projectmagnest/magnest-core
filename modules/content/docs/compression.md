# Compressing saved images

[Back to the content context](index.md)

Stories: [CORE-COMP-1 to 5](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/compressing-saved-images.md)
(compressing saved images), and the content side of
[CORE-IMG-14 to 16](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md#core-img-14-set-how-much-images-are-compressed)
(the size and quality used when saving). The settings themselves are kept by
[users](../../../modules/users/docs/image-settings.md); the pixels are made by
[storage](../../../modules/storage/docs/image-processing.md#compress-a-stored-image-compressstoredimageusecase).

## How an image is stored

`image_item` records it (migration `V202612231100__content_compression.sql`):

| Column | Meaning |
| --- | --- |
| `stored_as` | `original` or `compressed`; `NULL` only for images saved before this migration, until the start after it. |
| `compress_max_side`, `compress_quality` | The settings used. Set exactly when `stored_as = 'compressed'` (check constraint). |
| `original_width`, `original_height`, `original_size` | The upload before compressing; `NULL` when not known. |
| `keep_original` | The user chose "Keep original" (CORE-COMP-2), or compressing would not make the file smaller. |

`GET /api/v1/items/{id}` answers them as `storage` (`ImageStorage`) with two derived flags
(`domain/Compression.kt`, `CompressionRules`):

- `canCompress`: an original that is not animated. The "…" menu then offers "Compress", also after "Keep original".
- `suggestCompress`: `canCompress`, larger than 1 MB (1,000,000 bytes, as the web app shows sizes), and not kept.

**Images saved before.** At the first start after the migration, `BackfillStorageDetailsUseCase` asks storage which
files of the rows with `stored_as IS NULL` are compressed (`StoredFiles.compressed`: the stored fingerprint differs
from the upload's), in batches of 500. Those are recorded as compressed with **2560 px, 90 %**, the fixed settings
compression used before (`CompressionInfo.BEFORE_SETTINGS`), without the size from before, which was never kept. All
others are originals. Decision Q7 of the feature.

## When saving

`UploadImageUseCase` reads the owner's settings through `SaveSettingsSource` (adapter `UsersFacadeSaveSettings` →
`UsersFacade.imageSaveSettings`) when the image arrives, and passes size and quality to `ImageUploads.store`.
While "Always compress images" is on, `mode=original` is stored compressed, never refused (CORE-IMG-16). Storage's
rules for animated files and files that would grow still apply, so `storedAs` in the upload answer
(`ImageUploadResult.storedAs`, since API 1.2.0) says what was really stored; the browser extension shows it.
An idempotent repeat (`upload_request.stored_as`, `compress_max_side`, `compress_quality`) answers the same.

`GET /api/v1/images/save-options` gives a save popup all it needs in one request: limits, the user's size and
quality, `originalsAllowed`, the last choice (`lastSaveMode`) and the disk state. Apps with a token may call it
(`config/ContentAppTokenEndpoints`, scope `images:write`).

## Compressing one image (`CompressImageUseCase`)

`POST /api/v1/items/{id}/compression` answers the new `ItemDetail` and `freedBytes`. The order keeps the original
safe at every step:

1. The image must be the caller's, outside the trash, an original and not animated (`content.item-not-found` 404,
   `content.image-already-compressed`, `content.image-animated` 409).
2. Storage writes the new file (`StoredFiles.compress`) with the **current** settings. It keeps the fingerprint of
   the upload, so a later upload of the same original is still a duplicate (CORE-COMP-5). If the WebP would not be
   smaller, nothing is stored, the image gets `keep_original` (no suggestion any more) and the answer is
   `content.compression-not-smaller` (409). An unreadable file fails with storage's code; nothing changed.
3. One conditional `UPDATE` points the image to the new file and records the details, only while it still points to
   the original (`JooqCompressionRepository.replaceFile`). If the image changed meanwhile (trashed, compressed by
   another request), nothing is changed and the new file is left for storage's daily clean-up.
4. Only then storage is asked to release the original (`StoredFiles.releaseReplaced`). It is removed only when no
   image uses it and no upload claimed it in the last 10 minutes (an upload that reuses a file points to it within
   milliseconds). Otherwise it stays and storage's daily clean-up removes it once unused.

`freedBytes` is the net space: the original's size less the new file, and 0 when the original stays (another image
uses it, as after "Save a copy", or it was saved minutes ago). Title, description, collections, source, file name
and the date saved are not touched (CORE-COMP-3).

`PUT /api/v1/items/{id}/keep-original` (204) hides the suggestion for good.

`POST /api/v1/items/compression-estimate {itemIds}` answers what compressing would do with the current settings:
`toCompress` (originals, not animated), `alreadyCompressed`, `animated`, `sharedFiles` (of those to compress, files
that another image uses), `estimatedFreedBytes` and the settings. The estimate counts only files nothing else uses
and takes storage's `estimateCompressedSize` (bytes per pixel of the target size, measured on real images, see the
[size test](../../../modules/storage/docs/image-processing.md#sizes)); it is capped at each file's size. Files that
would not get smaller are found only while compressing. Other users' images and images in the trash are not counted.

## Compressing several images (`CompressionRunsUseCase`, `RunCompressionUseCase`)

| Endpoint | Answer |
| --- | --- |
| `POST /api/v1/compression-runs {itemIds}` (1 to 500) | 202 with the run. Ids that are not the caller's images outside the trash are left out. |
| `GET /api/v1/compression-runs` | The caller's runs not seen yet, newest first, at most 20: running ones and finished ones whose summary was not shown. |
| `GET /api/v1/compression-runs/{id}` | One run (`content.compression-run-not-found` 404 for another user's). |
| `POST /api/v1/compression-runs/{id}/seen` | 204. A finished run is deleted then; a running one stays. |

Tables `compression_run` (owner, `started_at`, `finished_at`) and `compression_run_item` (one row per image, in the
order chosen: `pending`, `compressed`, `skipped`, `failed`, with `freed_bytes`). The counts of a run are counted from
its items, so a run is always consistent with what happened.

`CompressionRunWorker` (`adapter/inbound/schedule`) runs each run on a virtual thread, one image after the other,
with the same `CompressImageUseCase.attempt`. Compressing waits for storage's limited processing threads like any
upload, so the server stays responsive. Per image:

- compressed → `compressed`, with its net freed bytes;
- already compressed, animated, would not get smaller, trashed or gone meanwhile → `skipped`;
- unreadable file, full disk, any other error → `failed`; the original stays unchanged and the run goes on.

After the last image `finished_at` is set. After a restart, runs that were going on continue with the images left
(`ApplicationReadyEvent`, not for the admin command). Deleting an account for good deletes its runs.

The web app shows a message when the run starts and a summary when it ends, also on the next visit ("18 compressed,
6 skipped, 74 MB freed.", with "N failed" when some failed), and then marks it seen.

## How it is built

`domain/Compression.kt` (`CompressionInfo`, `SaveSettings`, `CompressionRules`, `RunItemState`, `CompressionRun`,
the exceptions), ports `SaveSettingsSource`, `CompressionRepository`, `CompressionRunRepository`,
`CompressionRunLauncher`; use cases `SaveOptionsUseCase`, `CompressImageUseCase`, `CompressionChoicesUseCase`
(keep original, estimate), `CompressionRunsUseCase`, `RunCompressionUseCase`, `BackfillStorageDetailsUseCase`;
`adapter/inbound/rest/CompressionController`, `adapter/outbound/persistence/JooqCompressionRepository`,
`JooqCompressionRunRepository`, `adapter/outbound/users/UsersFacadeSaveSettings`.

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `CompressImageUseCaseTest` | Store → repoint → release order; a changed image keeps its original; unreadable and not-smaller files change nothing; a run records each image and goes on after a failure. |
| Unit | `UploadImageUseCaseTest` | The owner's settings are read when the image arrives; "Always compress" stores originals compressed. |
| Component | `CompressionComponentTest` | Save options; details recorded; always compress; suggestion and "Keep original"; compressing one (details, duplicates, net space); shared files; refusals; estimate; runs with skipped and failed images, resuming after a restart; the backfill. |
| Integration | `app/…/CompressionIntegrationTest` | Over HTTP with libvips and the contract: settings per user and for new accounts, always compress, compressing one, duplicates, runs. |
