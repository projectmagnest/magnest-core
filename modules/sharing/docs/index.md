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

## Trash

Rules from the [trash feature](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/trash.md#core-trash-7-shared-content-in-the-trash)
(CORE-TRASH-7), deferred until sharing is built (decision 2026-12-20); its tests come with sharing:

- Other users stop seeing an item or collection as soon as its owner moves it to the trash (content's `deleted_at` is
  set): whatever answers "who may see what" counts only content outside the trash, also items reached through a shared
  collection.
- `share` rows are kept while something is in the trash and removed only when it is deleted for good (content's
  [trash](../../../modules/content/docs/trash.md)), so that a restore shows it to the same people again.
- Copies that others saved are independent items of theirs and stay in their libraries.

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/sharing/sharing.yaml` (API-first).
