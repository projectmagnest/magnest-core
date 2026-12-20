# platform:persistence

[Back to documentation index](../../../docs/index.md)

Shared jOOQ helpers for the persistence adapters of all contexts. jOOQ library only: no generated classes, no
Spring, no schema of its own. Every `-impl` module has it on the classpath (`magnest.module-impl` convention), and
rule A13 keeps it inside `adapter.outbound.persistence`: use cases and controllers see only `platform:common`'s
`PageRequest`, `Page` and `PageCursor`.

| Class | Purpose |
| --- | --- |
| `KeysetListing` | A long list read in parts with keyset paging. See [paging](paging.md). |
| `SortKey` | One sort key of a listing: expression, direction, how it is written into a cursor (text, timestamp in microseconds, UUID, long). Refuses nullable generated columns. |

## Tests

`componentTest` (PostgreSQL in Docker through Testcontainers, no Spring): `KeysetListingTest` proves the paging
guarantees, see [paging: proof](paging.md#proof). The cursor format is unit tested in `platform:common`
(`CursorCodecTest`, `PageRequestTest`).
