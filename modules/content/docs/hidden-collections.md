# Hidden collections

[Back to content](index.md)

Stories: CORE-HID-1 to 6 (server side), MOB-LIB-15 (the Android app's endpoints). CORE-HID-7 (sharing) comes with
sharing: the mark is the owner's only and is never copied. Requirements:
[hidden collections](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/hidden-collections.md).

## Data

`collection.hidden_at` (`V202612271100__content_hidden_collections.sql`): the time the owner hid the collection,
`NULL` while it is shown. Hiding is tidiness, not a permission: nothing else changes, the collection and its images
are read and changed as before. A collection keeps the mark in the trash and comes back hidden (CORE-HID-6). Index
`collection_hidden_idx (owner_id) WHERE hidden_at IS NOT NULL AND deleted_at IS NULL`: owners without a hidden
collection (most of them) skip the rule with one probe.

## The rule (`adapter/outbound/persistence/LibraryRule`)

An image is **hidden** when it is in at least one collection outside the trash and every such collection is hidden.
Collections in the trash count neither way: an image in a hidden collection and in a collection in the trash is
hidden; an image whose only collection is a hidden one in the trash is in Unsorted and the library.

It is one jOOQ condition, `LibraryRule.shownInLibrary(owner)`, used by:

| Where | What |
| --- | --- |
| `JooqItemListings.library` | The library's grid (CORE-HID-4). |
| `JooqItemListings.counts` | The library's number of images; `unsorted` needs no rule (hidden images are in a collection). |
| `JooqItemListings.neighbours(Grid.Library)` | Previous/next and position in the library; a collection's grid is not filtered, so a hidden collection moves through its own images. |
| `LibraryRule.hiddenIn` → `JooqItemRepository.findDuplicate` | `DuplicateOf.collectionId`: the hidden collection the duplicate was added to last, so the link opens it there (CORE-HID-5). |

Search and similar images, when they come, must use the same condition (the PRD says so), and so must any new list
that means "the library". Collection grids, sections, the item view, the trash, storage and the duplicate check itself
do not filter: hidden images are still the user's own.

How it runs: `NOT EXISTS (hidden collection of the owner) OR NOT EXISTS (row in a hidden collection) OR EXISTS (row in
a shown collection)`, each subquery limited to the owner's collections outside the trash. Postgres either probes
`collection_item_item_idx` per image or hashes the owner's rows once, whichever its statistics say is cheaper; the
library page itself is still read in order from `item_library_idx` and stops after one page.
`LibraryAtScaleComponentTest` (10,000 images, half of them only in a hidden collection, another member's 10,000 images,
200 sections) checks the plan and logs the times: on a laptop the library's first page 12 ms, its count 43 ms
(through HTTP), the plan 3 ms; 200 section cards 33 ms, a section's grid 5 ms.

## Hiding and showing (`HidingUseCase`, `JooqCollectionVisibility`)

- `PUT /api/v1/collections/{id}/hidden` sets `hidden_at` and answers `{images}`: how many images left the library,
  that is the images of the collection (not in the trash) that no other collection that is shown holds. Images also in
  a shown collection are not counted (CORE-HID-1). The row is locked (`FOR UPDATE`) while it changes.
- `DELETE /api/v1/collections/{id}/hidden` clears it and answers how many came back: the same set, counted while the
  collection is still hidden. The web app's "Undo" after hiding is this call.
- Both answer 0 and change nothing when the collection already is in that state; someone else's collection or one in
  the trash is `content.collection-not-found`. Unsorted is not a collection; Magpie does not exist yet (it leaves the
  list instead, CORE-MAGPIE-5).

## Moving a hidden collection to the trash (CORE-HID-6)

- `GET /api/v1/collections/{id}/trash-check` answers `{imageCount, imagesInNoOtherCollection}` for the question
  ("Also move these 23 images to the trash"). Any collection may be asked; the web app asks only for hidden ones.
- `DELETE /api/v1/collections/{id}?withImages=true` first moves those images to the trash with the collection's own
  `deleted_at` and `purge_at`, then the collection. Without the parameter the images stay; those in no other
  collection go to Unsorted and the library.
- `POST /api/v1/collections/{id}/restore?withImages=true` brings back the images that went with it: images of the
  collection whose `deleted_at` equals the collection's (no extra column: both are set in one transaction at the same
  microsecond). Images trashed before, or restored meanwhile, are left alone; images deleted forever are gone. The
  web app's "Undo" and the trash page use it for a hidden collection (decision Q2 A, 2026-12-27).
- `GET /api/v1/trash/collections` gives `hidden` and `imagesTrashedWithIt` per collection, for the trash page.
- An image restored on its own whose collections are all hidden is hidden again: the rule decides at read time.

## Fields

`Collection.hidden` (lists, pages, restore), `CollectionName.hidden` (save popups of the extension and the Android
app, left out when shown), `TrashedCollection.hidden`, `imagesTrashedWithIt`, `DuplicateOf.collectionId`. Older
apps ignore them (API 1.5.0, only additions).

## Web app

See [web structure](../../../web/docs/structure.md#routes): `HiddenTag` (library), `useCollectionHiding`,
`useCollectionTrash` and `HiddenTrashDialog` (collections), the "Hidden" rows of the save popup and "Saved to Memes,
hidden from the library" with a link to the collection (saving-images), the label and restore with images on the trash
page. In the list of collections the "…" menu is on the large entries only (the mockup draws no menu there; the tiles
are links).

## Tests

Web: `collections/HiddenCollections.test.tsx`, two CORE-HID-5 tests in `SavingImages.test.tsx`, Playwright
`e2e/hidden.spec.ts` (desktop and phone). Server: `HiddenCollectionsComponentTest` (rule, counts, neighbours, duplicate link, trash with and without images, members
kept apart), `LibraryAtScaleComponentTest` (plan and times), `AndroidAppIntegrationTest` (MOB-LIB-15 through a
token, contract checked), `ContentUseCasesTest`.
