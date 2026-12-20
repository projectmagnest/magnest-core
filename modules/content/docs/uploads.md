# Saving images

[Back to content](index.md)

Stories: CORE-IMG-1 to 10 (server side). The popup, the upload panel and the duplicate summary are in the web app
(`web/src/features/saving-images`, see [web structure](../../../web/docs/structure.md#saving-images)).

## One request per file

`POST /api/v1/images?mode=original|compressed&collectionId=…&duplicates=hold|save&fileName=…` with the file as the
raw body (`application/octet-stream`), not multipart: Spring hands the body over unread (`InputStreamResource`, see
the [template override](../../../api-spec/docs/index.md#what-the-build-does)), storage streams it to disk, hashing and
counting while it reads. The web app sends three at a time with `XMLHttpRequest` for progress.

`UploadImageUseCase`, in this order:

1. The file name is cleaned (`UploadFileName`: folders, control characters and spaces around it removed; over 255
   characters → `content.file-name-invalid`), and the collection, if any, must be the user's and outside the trash.
   Both before the body is read.
2. storage `receive`: disk space, size limit, format by content, pixel limit (see
   [image processing](../../../modules/storage/docs/image-processing.md)); its errors reach the client unchanged.
3. Duplicates (CORE-IMG-7), unless `duplicates=save`: storage answers which stored files have these bytes, as stored
   or before compression (`findByFingerprint`); content looks for the user's newest item outside the trash with one of
   them. Found → the upload is discarded and the answer is `200 {duplicateOf: {itemId, savedAt}}`. Only the user's
   own library is compared, so nobody learns what others saved.
4. storage `store` (compression, previews, stored once by content hash).
5. `item`, `image_item` and `collection_item` in one transaction (`JooqItemRepository.insertImage`); the collection
   row is locked first. If it went to the trash meanwhile → `content.collection-not-found`, and the stored file, now
   unused, is removed by storage's daily clean-up.

Answer `201 {item}` with what a grid needs: id, width and height as shown, format, animated, animated preview,
saved time. Times are kept to the microsecond (PostgreSQL's precision), so cursors and neighbours compare exactly.

Steps 2 to 4 are not one transaction: processing may take seconds, and no database connection is held meanwhile.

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
