# Saving images

[Back to content](index.md)

Stories: CORE-IMG-1 to 10 (server side). The popup, the upload panel and the duplicate summary are in the web app
(`web/src/features/saving-images`, see [web structure](../../../web/docs/structure.md#saving-images)).

## One request per file

`POST /api/v1/images?mode=original|compressed&collectionId=…&duplicates=hold|save&fileName=…&sourceUrl=…&screenshot=…&screenshotApp=…`
(header `Idempotency-Key` optional) with the file as the raw body (`application/octet-stream`), not multipart: Spring hands the body over unread (`InputStreamResource`, see
the [template override](../../../api-spec/docs/index.md#what-the-build-does)), storage streams it to disk, hashing and
counting while it reads. The web app sends three at a time with `XMLHttpRequest` for progress.

`UploadImageUseCase`, in this order:

1. The file name is cleaned (`UploadFileName`: folders, control characters and spaces around it removed; over 255
   characters → `content.file-name-invalid`), the page address checked (`SourceUrl`, below), the `Idempotency-Key`
   claimed (below), and the collection, if any, must be the user's and outside the trash. All before the body is
   read.
2. storage `receive`: disk space, size limit, format by content, pixel limit (see
   [image processing](../../../modules/storage/docs/image-processing.md)); its errors reach the client unchanged.
3. Duplicates (CORE-IMG-7), unless `duplicates=save`: storage answers which stored files have these bytes, as stored
   or before compression (`findByFingerprint`); content looks for the user's newest item outside the trash with one of
   them. Found → the upload is discarded and the answer is `200 {duplicateOf: {itemId, savedAt}}`. Only the user's
   own library is compared, so nobody learns what others saved.
4. storage `store` (compression, previews, stored once by content hash).
5. `item`, `image_item` and `collection_item` in one transaction (`JooqItemRepository.insertImage`), together with
   completing the `Idempotency-Key`; the collection row is locked first. If it went to the trash meanwhile → `content.collection-not-found`, and the stored file, now
   unused, is removed by storage's daily clean-up.

Answer `201 {item}` with what a grid needs: id, width and height as shown, format, animated, animated preview,
saved time. Times are kept to the microsecond (PostgreSQL's precision), so cursors and neighbours compare exactly.

Steps 2 to 4 are not one transaction: processing may take seconds, and no database connection is held meanwhile.

## From the browser extension (EXT-IMG-1, 5; EXT-QUEUE-3)

The browser extension saves with an app token (`images:write`, see
[auth: app tokens](../../../modules/auth/docs/app-tokens.md#what-a-token-may-call)) through the same endpoint, and
sends more:

| Parameter | Rule |
| --- | --- |
| `sourceUrl` | The page the image was saved from, shown as a link in the item's details (CORE-ITEM-5). Only absolute `http` and `https` addresses with a host, at most 2048 characters; else `400 content.source-url-invalid` before anything is read. Stored as sent (`item.source_url`); the server never opens it. |
| `screenshot` | `true` for a screenshot the extension took when it could not get the image itself (EXT-IMG-5). Stored in `image_item.screenshot`; the item's details show "Screenshot" next to the format (`ItemDetail.screenshot`). Nothing else changes. |
| `screenshotApp` | With `screenshot=true`: the app the screenshot was taken in, as the Android app names it (MOB-IMG-4), such as `Instagram`. Control characters removed, trimmed, at most 100 characters (`content.screenshot-app-invalid`), empty is none, ignored without `screenshot`. Stored in `image_item.screenshot_app`; the details say "Screenshot from Instagram" (`ItemDetail.screenshotApp`). Since API 1.4.0. |
| `Idempotency-Key` | A UUID per image, chosen by the client; anything else → `400 content.idempotency-key-invalid`. |

### Repeated requests

A connection that breaks after the server saved but before the answer arrived makes the extension send the image
again. With the same `Idempotency-Key` the image is never saved twice (PRD backend "Repeated requests"):

| What the key finds (`content.upload_request`, per owner and key) | Answer |
| --- | --- |
| Nothing | The request claims the key (a pending row) and saves. The row is completed with the answer in the item's transaction. |
| A completed key | `201` with the first answer and header `Idempotent-Replayed: true`; the body is not read and nothing is saved. Also when the item has since gone to the trash or been deleted. |
| A pending key (another request is saving) | Waits up to 30 seconds for that answer (asking every half second), then `409 content.upload-in-progress` with `Retry-After: 5`. |
| A pending key older than 10 minutes (the request died) | Taken over by exactly one request (a conditional update). |

A duplicate held back (`200 duplicateOf`) and any error give the key up, so "Save anyway" sends the same key with
`duplicates=save`. Keys belong to one user. They are forgotten after 90 days by the hourly content job
(`PurgeContentUseCase.forgetOldUploadKeys`), and with the account. Requests without the header behave as before.

A collection deleted while an image waited in a phone's queue (MOB-IMG-10): the upload answers `404
content.collection-not-found` and keeps nothing under the key, so the app sends the same key again without
`collectionId` (Unsorted) and tells the user. The server needs no option for it.

Code: `domain/Texts.kt` (`SourceUrl`, `ScreenshotApp`, `IdempotencyKey`), `application/port/UploadRequestRepository`,
`adapter/outbound/persistence/JooqUploadRequestRepository`, `UploadImageUseCase`. Tests: `UploadImageUseCaseTest`,
`ExtensionUploadComponentTest`, `PhoneUploadComponentTest`, `:app` `BrowserExtensionIntegrationTest`,
`AndroidAppIntegrationTest`.

A reverse proxy in front of Magnest must let request bodies of 35 MB through (the largest image, CORE-IMG-4), for
the web app and the extension alike.

## Limits for the popup (CORE-IMG-4, 5)

`GET /api/v1/images/limits` → `{maxFileSize, maxPixels}`, the server's settings as storage reads them
(`ImageUploads.limits()`). The web app uses the size to refuse a file that is too large in the popup, before
anything is sent; the server still checks both on every upload, and the pixel limit only there (counting pixels
needs the decoded file).

## Disk space (CORE-IMG-11, 12)

`GET /api/v1/images/disk-space` → `{state, freeBytes?, totalBytes?}` from storage's `DiskSpace` (rule and disks:
[disk space](../../../modules/storage/docs/disk-space.md)). Every signed-in user gets the state; only admins the numbers
(`RoomForImagesUseCase`), because only they can act on it. On a full disk storage's `receive` and `store` throw
`storage.disk-full` (409); browsing, the trash and deleting never ask.

## Storage per user (CORE-IMG-13)

Content implements users-api `StorageUsage` (`ContentStorageUsage`) for Admin › Users: per owner the sum of
`image_item.size` over the distinct stored files of all their items, items in the trash included (their files are
kept until the purge). A file several users have counts for each of them; a file in several of one user's items
once. Previews are storage's and not counted; the Magpie artworks are not items and will not be either.

## Save mode (CORE-IMG-3)

The user's last choice lives in users (`PUT /api/v1/users/me/image-save-mode`, see
[profile](../../../modules/users/docs/profile.md)); the upload carries the mode of the popup.
