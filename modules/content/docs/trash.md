# Trash

[Back to content](index.md)

Moving to the trash (CORE-ITEM-7, CORE-LIB-3, 4, CORE-COL-7) and its "Undo" (CORE-TRASH-1) are built; the trash
page and restoring from it come with the
[trash feature](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/trash.md) (decisions
2026-12-20: saving-images rounds 2 and 3).

## Moving to the trash

- Images: `POST /api/v1/items/trash {itemIds}` (1 to 500) sets `item.deleted_at`. They disappear from every grid,
  count, cover and the item view at once; images that are someone else's or already in the trash are ignored.
  `POST /api/v1/items/collection-count {itemIds}` says how many of them are in collections, for the message.
- A collection: `DELETE /api/v1/collections/{id}` sets `collection.deleted_at`; its images stay.
- `collection_item` rows stay in both cases, so a later restore brings everything back where it was. Its name is free
  for a new collection at once (the unique index ignores the trash).
- Items in the trash still point to their files: storage keeps them, and they still count as the user's storage.

## Undo

- Images: `POST /api/v1/items/restore {itemIds}` clears `deleted_at` of the user's images among them that are in the
  trash; they are back in the library and in their collections at their old places (the rows were kept).
- A collection: `POST /api/v1/collections/{id}/restore` answers the collection. If the user gave its name to another
  collection meanwhile, it gets the first free number (`CollectionName.firstFree`: "Autumn palette 2", shortened to
  fit 100 characters), the rule of CORE-COL-7; a name taken at the same moment ends at the unique index
  (`content.collection-name-taken`).
- The trash page will use the same endpoints.

## Removing for good

- `ContentCleanupJob` (`magnest.content.cleanup-cron`, default `0 20 3 * * *`, before storage's clean-up at 03:50)
  runs `PurgeContentUseCase.purgeTrash`: items, then collections, moved to the trash more than 30 days ago, in batches
  of 500 statements without a long transaction. `image_item` and `collection_item` rows go with them (cascade).
- Files: storage's daily clean-up asks `FileUsage` (content's `ContentFileUsage`) which files items still point to
  and removes the others a day later at the earliest.
- An account removed for good (`UserPurged`, CORE-USER-10): `ContentUserEventsListener` removes all of its items and
  collections in the same transaction; if that fails, the account stays.
