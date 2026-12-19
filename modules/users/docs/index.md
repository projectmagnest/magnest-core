# Users context

[Back to documentation index](../../../docs/index.md)

Status: **not built yet.** Gradle modules, packages and the architecture test exist.

## Responsibility

Accounts, server roles (Admin, Member), invitations, account notices, profiles and the admin's user management. Admins manage accounts but never see other people's content.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `users-api` | `io.projectmagnest.core.users.api` | Facades, DTOs and events other contexts may use. |
| `users-impl` | `io.projectmagnest.core.users` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `users`. Migrations: `users-impl/src/main/resources/db/migration/users/`. Planned tables from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
| `app_user` | An account: username, optional email, display name, password hash, image save mode, second factor state, disabled/deleted state. |
| `user_role` | Roles per user. Every user is a Member; some are also Admin. |
| `one_time_link` | Invitation and password reset links (hash only, plus the first characters to tell them apart). |
| `account_notice` | Shown once after the next sign-in: password reset, second factor turned off. |

## Requirements

| Feature | Stories |
| --- | --- |
| [User management](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md) | CORE-USER-1 to CORE-USER-11 |
| [First start (first admin)](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md) | CORE-START-3, CORE-START-5 |

Based on: [Users and access](https://github.com/projectmagnest/magnest-prd/blob/main/concept/users-and-access.md).

## Notes for the implementation

- The last active admin can never be disabled, deleted or lose the role, also when two admins act at the same moment (CORE-USER-6): enforce it in one transaction with a row lock.
- Deleting a user publishes an event (planned: `UserDeleted`) so content and sharing hide the user's data; nothing else references `app_user` by foreign key (no cross-schema keys).

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/users/users.yaml` (API-first).
