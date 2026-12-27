# Sections

[Back to content](index.md)

Stories: CORE-SEC-1 to 10 (server side; sharing and "Save a copy" in CORE-SEC-10 come with sharing). Requirements:
[sections](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/sections.md).

## Data

| Table / column | Purpose |
| --- | --- |
| `section` | id, `collection_id` (cascade with the collection), name (1 to 100, unique per collection ignoring case: `section_name_idx`), `created_at`, `sort_at`. No `deleted_at`: sections are never in the trash and stay with their collection while it is. |
| `collection_item.section_id` | The image's section in this collection, `NULL` for none. An image is in at most one section per collection by construction (one row per collection and image). |
| `deleted_section`, `deleted_section_item` | What a deleted section was and which images were in it, for "Undo" during one hour. |

Guarantees kept by the database itself (`SectionTablesComponentTest`):

- `collection_item (collection_id, section_id)` is a foreign key to `section (collection_id, id)`: a row can only
  name a section of its own collection.
- `ON DELETE SET NULL (section_id)` (PostgreSQL 15+): deleting a section clears only `section_id`; a membership row
  is never deleted with it.
- Deleting a collection for good removes its sections, rows and kept deletions.

Indexes: `section_list_idx (collection_id, sort_at DESC, id DESC)` for the cards; `collection_item_section_idx
(collection_id, section_id, added_at DESC, item_id DESC)` for a section's grid, "Not in a section", counts, newest
images, `sort_at` and the foreign key's lookups.

## Order of the sections (decision Q1 A, 2026-12-27)

`sort_at = greatest(created_at, max(added_at of its rows))`: the newest of its creation and of the times its images
were added to the collection (rows of images in the trash count, as they do for collections). It is recomputed for
every touched section in the same transaction (`SectionRepository.refreshOrder`, one index probe each) after a move,
an addition, a removal, a save into a section and a restored section. Consequences:

- Moving images between sections never reshuffles the cards; a new section starts first; saving a new image into a
  section brings it first.
- "Undo" of any action gives the old order back exactly, because the order follows from what is in the section.
- Sorting into sections never changes `collection.sort_at`, so the collections list keeps its order. Saving a new
  image into a section is an addition to the collection and moves it, as before.

Images inside a section and under "Not in a section" are ordered like the collection: `added_at DESC, item_id DESC`.

## Endpoints (tag `sections`, `SectionsController`, `SectionsUseCase`)

| Endpoint | What | Story |
| --- | --- | --- |
| `GET /api/v1/collections/{id}/sections` | The cards, paged: name, image count (not in the trash), newest image, created | CORE-SEC-1 |
| `POST /api/v1/collections/{id}/sections {name}` | A new, empty section | CORE-SEC-4 |
| `GET`, `PUT {name}` `/api/v1/collections/{id}/sections/{sectionId}` | One section; rename | CORE-SEC-3, 7 |
| `DELETE /api/v1/collections/{id}/sections/{sectionId}` | Delete, answers `imagesMovedBack` | CORE-SEC-8 |
| `POST …/sections/{sectionId}/restore` | "Undo" of the deletion, within one hour | CORE-SEC-8 |
| `GET …/sections/{sectionId}/items` | The section's images, paged | CORE-SEC-3 |
| `GET /api/v1/collections/{id}/items?outsideSections=true` | Images in no section, paged | CORE-SEC-2 |
| `POST /api/v1/collections/{id}/item-sections {items: [{itemId, sectionId?}]}` | Move ≤ 500 images; answers where the moved ones were | CORE-SEC-5, 6 |
| `POST /api/v1/images?collectionId=&sectionId=` | Save into a section | CORE-SEC-9 |
| `GET /api/v1/items/{id}?in=section&collectionId=&sectionId=`, `?in=outside-sections&collectionId=` | Neighbours in those grids | CORE-SEC-3, 2 |

`Collection` has `sectionCount` and `imagesOutsideSections`; the item view's `collections[].section` names the
image's section there (CORE-SEC-6). Cards are completed for a whole page with one grouped count query and one
`LATERAL` query for the newest image of each, never a query per card (`JooqSectionRepository.complete`).

Every endpoint first checks the collection (`content.collection-not-found` for someone else's or one in the trash),
then the section (`content.section-not-found` for one of another collection). A user's section id never works with
another user's collection, also not for saving or the item view.

## "Undo"

| Action | "Undo" | Changed in the meantime |
| --- | --- | --- |
| Move (CORE-SEC-5, 6) | The answer lists each moved image's previous section; the web app sends that back to the same endpoint | Images no longer in the collection are skipped; a previous section that was deleted meanwhile answers `content.section-not-found` and nothing changes. |
| Remove from the collection (CORE-COL-6) | The removal answers `addedAt` and `sectionId`; `POST …/items` with both | A section that is gone: back in no section (`sectionOf`, resolved inside the insert, so a race cannot break it). Already re-added: stays as it is. |
| Delete a section (CORE-SEC-8) | `POST …/restore` within one hour (`SectionUndo.KEPT`) | Back with the same id and creation time, a number added if its name was taken meanwhile ("Dunes 2"). Only its images still in the collection and in no section return: one moved to another section stays there, one removed stays out, one in the trash gets its section back. |

A deleted section's record is removed by the hourly clean-up (`PurgeContentUseCase.forgetDeletedSections`) or
when restored. If the page is closed or reloaded, the message with "Undo" is gone; nothing is lost, the images are
in the collection under "Not in a section".

## Trash (CORE-SEC-10)

Rows keep their `section_id` while the image or the collection is in the trash, so restoring brings every image back
into its section. A section deleted meanwhile has cleared the rows (foreign key), so the image comes back in no
section. A collection in the trash answers its sections like the collection, `content.collection-not-found`.

## Older clients

`GET /collections/{id}/items` keeps answering every image of the collection, so the released extension and the
current Android app see a collection with sections as before. Saving without `sectionId` saves into no section; an
"Undo" of a removal without `sectionId` puts the image back into no section.
