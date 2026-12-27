# Library, collections and the item view

[Back to content](index.md)

Stories: CORE-LIB-1 to 4, CORE-COL-1 to 8, CORE-ITEM-1 to 7 (server side).

## Grids and their order

All grids are [paged lists](../../../api-spec/docs/api-conventions.md#paged-lists) (`KeysetListing`, about 50 per
part); the owner or the collection is part of each cursor's filters.

| Grid | Endpoint | Order | Index |
| --- | --- | --- | --- |
| Library (CORE-LIB-1) | `GET /api/v1/library/items` | `created_at DESC, id DESC`, without hidden images ([the rule](hidden-collections.md#the-rule-adapteroutboundpersistencelibraryrule)) | `item_library_idx` (partial, outside the trash) |
| Unsorted (CORE-COL-8) | `GET /api/v1/library/unsorted/items` | the same, only items in no collection outside the trash | the same + `collection_item_item_idx` |
| A collection (CORE-COL-4) | `GET /api/v1/collections/{id}/items` | `added_at DESC, item_id DESC` | `collection_item_order_idx` |
| A section, "Not in a section" (CORE-SEC-3, 2) | `GET …/sections/{sectionId}/items`, `…/items?outsideSections=true` | the same | `collection_item_section_idx` |
| Sections (CORE-SEC-1) | `GET /api/v1/collections/{id}/sections` | `sort_at DESC, id DESC` ([sections](sections.md#order-of-the-sections-decision-q1-a-2026-12-27)) | `section_list_idx` |
| Collections (CORE-COL-1) | `GET /api/v1/collections` | `sort_at DESC, id DESC` | `collection_list_idx` |

Counts are their own small calls: `GET /api/v1/library/counts` (`images` without hidden images, `unsorted`), `imageCount` per collection.
Items in the trash count nowhere. Each collection also brings up to six of its newest images (covers and entries);
they are read for a whole page at once with one `LATERAL` query (jOOQ's `QUALIFY` is not in the free edition).
Unsorted is not a row: the web app shows it first, with the counts.

`sort_at` is the creation time, raised to each addition's time (`greatest`), never lowered: removing images or an
"Undo" with an older time keeps the place.

## Collections

- Names (CORE-COL-3): `CollectionName`: trimmed, 1 to 100 characters, not "Unsorted" or "Magpie" (any case). Unique per
  owner ignoring case among collections outside the trash: partial unique index `collection_name_idx`; a clash, also
  a racing one, becomes `content.collection-name-taken`. Changing only the case is allowed (CORE-COL-5).
- Adding (`POST …/items {items: [{itemId, addedAt?}]}`, CORE-LIB-4, CORE-ITEM-4): 1 to 500 of the user's images
  outside the trash, else `content.item-not-found` and nothing is added. Images already in it keep their place
  (`ON CONFLICT DO NOTHING`). Never touches other collections.
- Removing (`POST …/items/removal {itemIds}`, CORE-COL-6) answers the removed images with their `addedAt` and
  `sectionId`; the web app's "Undo" sends them back with both, so they return to their place and section (none if
  the section is gone). Times in the future become now. Removing also takes the image out of its section there.
- Trash (`DELETE /api/v1/collections/{id}`, CORE-COL-7): see [trash](trash.md). Its images stay; those in no other
  collection appear in Unsorted at once, because Unsorted ignores collections in the trash.

## Item view

- `GET /api/v1/items/{id}` (CORE-ITEM-1, 5): the image, description, file size, uploaded file name, source URL,
  whether it was saved as a screenshot (`screenshot`, by the extension or a phone) and the app it was taken in
  (`screenshotApp`, MOB-IMG-4; the web app shows a "Screenshot" or "Screenshot from Instagram" tag next to the format) and the collections outside the trash that hold it, by name, each with the image's section there
  (CORE-SEC-6).
- Neighbours (CORE-ITEM-2): with `in=library|unsorted|collection|section|outside-sections` (+ `collectionId`,
  `sectionId`), `previousId` (the next newer
  one) and `nextId` (the next older one) in exactly the grid's order, by a row comparison on the same keys, and
  `position` (from 1) and `count` of that grid for "12 of 48" (MOB-LIB-7; one more query counting the newer images
  and the grid's size on the same keys). An item that is not in that grid has none of them.
- Title and description (CORE-ITEM-3): `PUT …/details {title, description}`, both optional, trimmed, empty is none,
  limits 200 and 2000 characters (counted in Unicode code points, like PostgreSQL's `char_length`).

## Files

Content checks the owner, storage reads the file (`StoredFiles`):

| Endpoint | Answer |
| --- | --- |
| `GET …/file` | The stored file with its type. |
| `GET …/preview/small`, `medium` | WebP previews 400 and 1200 px wide (CORE-IMG-8). |
| `GET …/preview/animated` | The moving 400 px preview of an animated GIF or WebP (CORE-IMG-9); `content.preview-not-found` otherwise. |
| `GET …/download?format=original|jpeg|png` | An attachment (CORE-ITEM-6). |

Files and previews never change: `Cache-Control: private, max-age=31536000, immutable`; every file answer also has
`X-Content-Type-Options: nosniff` and `Content-Security-Policy: default-src 'none'`, so a file opened directly can
never run anything. Spring Security's own cache headers step aside when `Cache-Control` is set.

Download names (`DownloadName`): the title, else the uploaded name without its extension, else
`Image yyyy-MM-dd HH.mm.ss` (UTC), plus the extension of the format sent; `\ / : * ? " < > |` and control characters
become `_`; at most 150 characters before the extension; sent as `filename` and UTF-8 `filename*`. A converted
download is written to a temporary file first, so a failure is an error answer and not a broken file; the file is
deleted once sent. Animated images convert to their first frame, which is why the web app offers only the stored
file for them.
