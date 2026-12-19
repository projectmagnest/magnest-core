# Content context

[Back to documentation index](../../../docs/index.md)

Status: **not built yet.** Gradle modules, packages and the architecture test exist.

## Responsibility

The library: items (the root entity) with their media types (image, text: snippet or note), collections, tags, the trash and search.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `content-api` | `io.projectmagnest.core.content.api` | Facades, DTOs and events other contexts may use. |
| `content-impl` | `io.projectmagnest.core.content` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `content`. Migrations: `content-impl/src/main/resources/db/migration/content/`. Planned tables from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
| `item` | The root entity: owner, media type, title, description, source URL, metadata (JSONB), timestamps, `deleted_at` for the trash. |
| `image_item` | Connects an image item to its stored file (file id from the storage context). |
| `text_item` | Snippet or note text; `source_html` and `comment` for snippets. |
| `collection` | Flat collections with trash support. |
| `collection_item` | Puts an item into a collection. |
| `tag` | A tag, scoped by an audience (private to one user in the MVP). |
| `item_tag` | Puts a tag on an item. |

## Requirements

Based on: [Content model](https://github.com/projectmagnest/magnest-prd/blob/main/concept/content-model.md), [Web app](https://github.com/projectmagnest/magnest-prd/blob/main/concept/web-app.md), [Data model](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/data-model.md#items-and-files).

## Notes for the implementation

- Search: PostgreSQL full-text search over titles, descriptions, text and tag names, language independent (`simple` configuration).
- `owner_id` and `file_id` refer to other contexts by id only, without foreign keys.
- Before deleting an item, ask canvas (and later sharing) where it is used, through their -api facades.

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/content/content.yaml` (API-first).
