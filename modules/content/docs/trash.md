# Trash

[Back to content](index.md)

The [trash feature](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/trash.md) (CORE-TRASH-1
to 6): moving to the trash with "Undo", the trash page, restoring, deleting forever and the automatic clean-up after a
time the admin sets. CORE-TRASH-7 (shared content) waits for [sharing](../../../modules/sharing/docs/index.md#trash),
which is not built yet. Decisions: trash-feature questions of 2026-12-20 (files released at once, purge at start and
hourly).

## Moving to the trash

- Images: `POST /api/v1/items/trash {itemIds}` (1 to 500) sets `item.deleted_at` and `item.purge_at`. They disappear
  from every grid, count, cover and the item view at once; images that are someone else's or already in the trash are
  ignored. `POST /api/v1/items/collection-count {itemIds}` says how many of them are in collections, for the message.
- A collection: `DELETE /api/v1/collections/{id}` sets `collection.deleted_at` and `purge_at`; its images stay. With
  `?withImages=true` its images in no other collection go to the trash with it, at the same moment
  ([hidden collections](hidden-collections.md#moving-a-hidden-collection-to-the-trash-core-hid-6)).
- `collection_item` rows stay in both cases, so a later restore brings everything back where it was. Its name is free
  for a new collection at once (the unique index ignores the trash).
- Items in the trash still point to their files: storage keeps them, and they still count as the user's storage.

## How long things are kept (CORE-TRASH-6)

- `magnest.trash.days` (`MAGNEST_TRASH_DAYS`), default 30, for all users; `TrashProperties` → `TrashPeriod`
  (domain, 2 to 90). Outside the range the server does not start: `TrashDaysInvalidException`, explained by
  `TrashDaysFailureAnalyzer` (registered in `META-INF/spring.factories`).
- `purge_at = deleted_at + days` is stored when something is moved (`TrashPeriod.movedAt`), and never changes, so a
  shorter setting never deletes anything earlier than promised. Rows moved before the column existed got
  `deleted_at + 30 days` (migration `V202612220100`). `CHECK`: both dates are set, or neither.
- The web app shows the days left from `purgeAt` and the setting from `GET /api/v1/trash`.

## The trash page (CORE-TRASH-2)

| Endpoint | What |
| --- | --- |
| `GET /api/v1/trash` | `days` of this server, and the numbers of the user's images and collections in the trash. |
| `GET /api/v1/trash/items` | Paged list `trash-items`: `{image, deletedAt, purgeAt}`, last deleted first (`deleted_at DESC, id DESC`, index `item_trash_idx`). |
| `GET /api/v1/trash/collections` | Paged list `trash-collections`: name, `imageCount` (images outside the trash), dates (index `collection_trash_idx`). |
| `GET /api/v1/trash/items/{id}` | One image in the trash: the image, file size, dates, and the collections outside the trash it was in (where a restore puts it back). |
| `GET /api/v1/trash/items/{id}/preview/{small,medium,animated}` | Its previews. The stored file and downloads stay closed (`/items/{id}/file`, `/download` answer 404), and nothing can be changed or added to a collection. |

Only the user's own entries: anyone else's is `content.item-not-found` / `content.collection-not-found`.

## Restoring (CORE-TRASH-1, 3)

- Images: `POST /api/v1/items/restore {itemIds}` clears both dates of the user's images among them that are in the
  trash; they are back in the library and in their collections outside the trash, at their old places (the rows and
  `added_at` were kept). A collection in the trash is skipped until it is restored itself; one deleted forever took its
  rows with it. With no collection left the image is in Unsorted. Used for "Undo" and the trash page; the web app reads
  `GET /items/{id}` afterwards to say where a single image went.
- A collection: `POST /api/v1/collections/{id}/restore` answers the collection. Images that were in it are in it again,
  unless they were deleted forever. If the user gave its name to another collection meanwhile, it gets the first free
  number (`CollectionName.firstFree`: "Autumn palette 2", shortened to fit 100 characters), the rule of CORE-COL-7; a
  name taken at the same moment ends at the unique index (`content.collection-name-taken`). A hidden collection comes
  back hidden; `?withImages=true` also restores the images that went to the trash with it.

## Deleting forever (CORE-TRASH-4)

| Endpoint | What |
| --- | --- |
| `POST /api/v1/trash/items/deletion {itemIds}` | The user's images among them that are in the trash (1 to 500); others are ignored. |
| `DELETE /api/v1/trash/collections/{id}` | A collection in the trash; its images are never deleted (their `collection_item` rows go). 404 otherwise. |
| `POST /api/v1/trash/emptying` | Everything of the user in the trash, both tabs, in batches of 500. |

- Rows first, files afterwards (PRD technical note): `deleteTrashedItems` (`TrashRows.kt`) locks the batch
  (`FOR UPDATE OF item`), reads the `file_id`s and deletes the rows (`image_item`, `collection_item` cascade) in one
  short transaction; a restore at the same moment either wins or waits. After the commit `TrashUseCase` calls storage-api
  `FileRelease.releaseIfUnused`: files no item uses any more and that were not saved or reused in the last hour are
  removed at once, with their previews ([storage](../../../modules/storage/docs/index.md#releasing-files)). A copy
  another user saved points to the same stored file and keeps it. A failed release is only logged
  (`releaseQuietly`); storage's daily clean-up removes the file later.
- No disk-space check on this path: deleting works when the disk is full.

## Automatic clean-up (CORE-TRASH-5)

- `ContentCleanupJob` runs `PurgeContentUseCase.purgeTrash` once after every start (`ApplicationReadyEvent`, not for a
  server command), which catches up on what fell due while the server was off, and then every hour
  (`magnest.content.cleanup-cron`, default `0 20 * * * *`).
- Items, then collections, with `purge_at <= now` (indexes `item_purge_idx`, `collection_purge_idx`), in batches of 500,
  each its own transaction; the files of each batch are released like above.
- An account removed for good (`UserPurged`, CORE-USER-10): `ContentUserEventsListener` removes all of its items and
  collections in the same transaction; if that fails, the account stays. Their files go with storage's daily clean-up.

## Web app

`web/src/features/trash` (routes in [web structure](../../../web/docs/structure.md)): the trash page with the tabs
Images and Collections, the image page in the trash, dialogs before deleting forever, messages after restoring. Where
it differs from the PRD mockups, on purpose:

- The image page in the trash has no previous/next buttons; the acceptance criteria do not ask for them, and the
  trash list is short-lived. Back goes to the trash.
- Restoring a collection stays on the trash page and shows a message with "Open" (the mockup links to the
  collection), the same as restoring images, so several things can be restored in a row.
- Restoring one image says where it went: the web app reads `GET /api/v1/items/{id}` after the restore and names its
  collections, or Unsorted. "Was in" on the image page lists only collections outside the trash (those it returns to).

## Shared content (CORE-TRASH-7, later)

Sharing does not exist yet. The rule it must follow is written down in
[sharing](../../../modules/sharing/docs/index.md#trash): only content outside the trash is shared, `share` rows stay
while something is in the trash, and saved copies are independent items.

## Tests

Unit `ContentRulesTest` (2 to 90, dates), `TrashPropertiesTest` (start refused, message), `ContentUseCasesTest`
(batches, release after rows, failing release); component `TrashComponentTest` (TRASH-1 to 4),
`ContentCleanupComponentTest` (TRASH-5, 6); storage `StorageCleanupComponentTest` (release); integration
`TrashIntegrationTest` (contract, file removed from the media folder, 14 days set). Web: Vitest `TrashPage.test.tsx`,
`TrashItemPage.test.tsx` (TRASH-2 to 4), Playwright `web/e2e/trash.spec.ts` (TRASH-1 to 4, desktop and phone).
