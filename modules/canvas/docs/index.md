# Canvas context

[Back to documentation index](../../../docs/index.md)

Status: **not built yet.** Gradle modules, packages and the architecture test exist.

## Responsibility

Free-form canvases: positions, sizes, layers and text labels of items, with optimistic locking so two people never silently overwrite each other.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `canvas-api` | `io.projectmagnest.core.canvas.api` | Facades, DTOs and events other contexts may use. |
| `canvas-impl` | `io.projectmagnest.core.canvas` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `canvas`. Migrations: `canvas-impl/src/main/resources/db/migration/canvas/`. Planned tables from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
| `canvas` | Owner, name, `layout` (JSONB), `version` for optimistic locking, trash support. |
| `canvas_item` | Which items a canvas uses; saved together with `layout` so the database can answer where an item is used. |

## Requirements

Based on: [Web app: canvas](https://github.com/projectmagnest/magnest-prd/blob/main/concept/web-app.md#canvas-in-the-first-mvp), [Data model](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/data-model.md#collections-canvases-and-tags).

## Notes for the implementation

- While an item is in the trash, the canvas keeps an empty placeholder in its spot.
- Roadmap step 3.

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/canvas/canvas.yaml` (API-first).
