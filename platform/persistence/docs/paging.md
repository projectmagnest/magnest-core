# Paging: lists loaded in parts

[Back to platform:persistence](index.md)

PRD `architecture/backend.md`, "Loading long lists": about 50 items at a time; each request continues after the
last item received instead of asking for a page number, so new items cause no repeats or gaps and the last part
loads as fast as the first; the id decides between equal sort values. This page is the contract for every paged
list of the server. HTTP side: [API conventions: paged lists](../../../api-spec/docs/api-conventions.md#paged-lists).

## The approach: keyset paging with opaque cursors

Every list is sorted by its keys and then by the id, and a page is "the next `limit` rows after the last row
received": `WHERE (k1, …, id) > (last values) ORDER BY k1, …, id LIMIT limit + 1`.

| Rejected | Why |
| --- | --- |
| Page numbers (`OFFSET`) | Rows added or removed before the position shift the pages: repeats and gaps. Cost grows with the offset. |
| State on the server (database cursors, snapshots) | Held per client, lost on restart, does not work across instances or long scrolling. |

## Guarantees

1. **Total order.** The last key is the unique id, so no two rows tie.
2. **No repeats, no gaps** for rows that exist during the whole scroll and whose sort values do not change.
3. A row added or changed **behind** the position appears only after reloading; one **ahead** appears when the
   scroll gets there. A row removed ahead is not returned. None of this is an error.
4. A row whose sort value changes while someone scrolls may come twice or not at all (true for every stateless
   approach). Clients drop repeats by id.
5. **The end is known without counting**: `limit + 1` rows are read; `nextCursor` is set only when the extra row
   exists, from the last returned row. There is never a trailing empty page, and no `count(*)`.
6. **Every page costs the same**: an index on exactly the sort keys answers it (checked by a test, see
   [proof](#proof)).
7. **Stateless and lasting**: a cursor works after a restart and on any instance, until the listing's sort or the
   cursor format changes; then it is refused with `paging.cursor-invalid` and clients start over. Never wrong data.

## Cursor

`platform:common` `CursorCodec`: `v1.<fingerprint>.<value 1>.<value 2>…`, each value the Base64url (no padding)
of its UTF-8 text.

| Part | Rule |
| --- | --- |
| Version | `v1`. Another format gets `v2`; old cursors are then refused, never misread. |
| Fingerprint | First 9 bytes of SHA-256 (12 characters) over the listing name, its keys with direction and type, and every filter value. A cursor used with another list, sort or filter is refused. |
| Values | One per sort key, written by the key's type: text as is, `timestamptz` as epoch **microseconds** (PostgreSQL's precision; Java's nanoseconds would make equal values differ), UUID canonical, long decimal. |
| Reading | Strict: only exactly what the codec writes. Anything else, also a value that does not parse as its type, is `paging.cursor-invalid` (400), never another error (fuzz tested). |
| Length | At most 1024 characters, checked before decoding. Writing a longer one is a programming error (keys must be short; a 100-character display name fits). |
| Not signed | A cursor holds only sort values of a row the caller already received, and every filter and permission is applied again on each request: a forged cursor can only move the start within what the caller may see. So nothing secret or permission-related may ever be put into a cursor. |

`PageRequest.of(limit, after)` checks the HTTP parameters: `limit` 1–100 (default 50, else `paging.limit-invalid`),
`after` length, prefix and characters (else `paging.cursor-invalid`). The listing checks the rest when it reads it.

## Adding a paged list (backend)

1. **Spec**: [API conventions: paged lists](../../../api-spec/docs/api-conventions.md#paged-lists).
2. **Order**: choose the keys from the PRD (e.g. newest first: `created_at DESC, id DESC`). The id is always last.
3. **Index**: a migration with an index on exactly these expressions, in this order and direction, with the list's
   fixed filter as `WHERE` of a partial index when it has one. Example:
   `CREATE INDEX … ON users.app_user (lower(display_name), id) WHERE deleted_at IS NULL`.
4. **No `NULL` keys**: use `NOT NULL` columns or `coalesce(...)`. A nullable generated column is refused when the
   listing is declared, unless `nullsExcludedByFilter = true` because every query filters `NULL` out (e.g.
   `deleted_at` of deleted accounts). A `NULL` met on any row read fails loudly (`IllegalStateException`).
5. **Repository** (`adapter/outbound/persistence`): one `KeysetListing` per list, as a field:

   ```kotlin
   private val users = KeysetListing("admin-users",
       SortKey.string("display-name", lower(APP_USER.DISPLAY_NAME)), SortKey.uuid("id", APP_USER.ID))

   override fun list(request: PageRequest, query: String?): Page<UserRow> =
       users.fetch(request, filters = mapOf("q" to query)) { keyColumns ->
           dsl.select(listOf(APP_USER.ID, APP_USER.USERNAME) + keyColumns).from(APP_USER).where(condition(query))
       }.map { record -> record.toRow() }
   ```

   `keyColumns` must be selected (the next cursor is read from them). Every value the `WHERE` depends on goes into
   `filters`, normalized the same way as in the query.
6. **Port and use case** use `PageRequest` and `Page<T>` from `platform:common`; the controller builds the request
   with `PageRequest.of(limit, after)` and answers `items` + `nextCursor = page.next?.value`.
7. **Tests**: a component test that walks the whole list over HTTP with a small `limit` and equal sort values, and
   one with a wrong cursor (400). The generic guarantees are already proven here.

Search filters (`q`): trim, cut to the documented length, lower-case, escape `%`, `_` and `\` and match with
`LIKE … ESCAPE '\'`. Fine for lists of hundreds or thousands of rows; lists that grow larger (the library) get a
`pg_trgm` index in their own story.

## Web app

`web/src/shared/api/paging.ts` `usePagedQuery` (TanStack `useInfiniteQuery`): joins the pages, drops repeats by id,
starts over on `paging.cursor-invalid`, and a new filter starts from the first page. `shared/ui/LoadMore` loads the
next page when its sentinel scrolls into view and always offers a "Show more" button for keyboards, screen readers
and browsers without `IntersectionObserver`. After a change the list query is invalidated and TanStack reloads the
loaded pages in order with fresh cursors. See [web structure](../../../web/docs/structure.md).

## Proof

| Test | Proves |
| --- | --- |
| `PageRequestTest` (common) | Defaults and bounds of `limit`; text that cannot be a cursor; cursors never shown in logs. |
| `CursorCodecTest` (common) | Round trip with any characters; fingerprint; other list or filter; other number of values; only its own Base64 form; not UTF-8; 10 000 random and mutated inputs fail only with `paging.cursor-invalid`. |
| `KeysetListingTest` (persistence, PostgreSQL) | Pages add up to exactly the unpaged list for four sorts (text, timestamp with equal microseconds, mixed directions, three keys) with and without a filter, limits 1 to 100 and at the list size; every page non-empty; changes between pages (insert, delete, re-sort) never repeat or skip an unchanged row; refuses cursors of another filter or list and forged values; refuses nullable keys and fails on `NULL` rows; later pages use the index without a sort node or sequential scan; cursors stay under the length limit and do not show their values. |
