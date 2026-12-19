# Sharing context

[Back to documentation index](../../../docs/index.md)

Status: **not built yet.** Gradle modules, packages and the architecture test exist.

## Responsibility

Read-only sharing inside one server: audiences (a user, everyone, later groups), shares of items, collections and canvases, and the rule who may see what.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `sharing-api` | `io.projectmagnest.core.sharing.api` | Facades, DTOs and events other contexts may use. |
| `sharing-impl` | `io.projectmagnest.core.sharing` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `sharing`. Migrations: `sharing-impl/src/main/resources/db/migration/sharing/`. Planned tables from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
| `audience` | Who something is meant for: one user or everyone; later also a group. |
| `share` | Gives an audience access to exactly one item, collection or canvas, with a permission (always `view` in the first iteration). |

## Requirements

Based on: [Sharing inside a server](https://github.com/projectmagnest/magnest-prd/blob/main/concept/sharing.md), [Data model](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/data-model.md#sharing).

## Notes for the implementation

- Design for groups from the start: a share points to an audience, never directly to a user.
- A user can see an item if they own it, if it is shared with them directly, or if it is in a collection or on a canvas shared with them. Other contexts ask this through the sharing facade.
- Roadmap step 3.

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/sharing/sharing.yaml` (API-first).
