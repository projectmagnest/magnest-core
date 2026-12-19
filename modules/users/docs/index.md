# Users context

[Back to documentation index](../../../docs/index.md)

Status: **first slice built.** Accounts and roles exist; the first admin is created through setup
(CORE-START-3). User management (CORE-USER-*) is not built yet.

## Responsibility

Accounts, server roles (Admin, Member), invitations, account notices, profiles and the admin's user management. Admins manage accounts but never see other people's content.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `users-api` | `io.projectmagnest.core.users.api` | `UsersFacade`, `UserId`, `Role`, `NewAccount`, `UserSummary`. |
| `users-impl` | `io.projectmagnest.core.users` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `users`. Migrations: `users-impl/src/main/resources/db/migration/users/`.

| Table | Status | Purpose |
| --- | --- | --- |
| `app_user` | Built | An account: username and optional email (each unique ignoring case), display name, Argon2id password hash, image save mode, disabled/deleted state. Second factor columns come with CORE-AUTH-4. |
| `user_role` | Built | Roles per user (`admin`, `member`). Every user is a Member; some are also Admin. |

Planned from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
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

## Built so far

| Topic | Where | Notes |
| --- | --- | --- |
| Account rules | `domain/AccountDetails.kt` | `Username` 1–64 characters, no `@`, no spaces; `DisplayName` 1–100; `EmailAddress` optional; `Password` not empty, at most 1024 (no other rules, PRD). Codes `users.username-invalid`, `users.display-name-invalid`, `users.email-invalid`, `users.password-invalid` (422). |
| First admin | `application/usecase/CreateFirstAdminUseCase` | Roles Admin and Member. Refuses when an admin exists (`users.admin-exists`, 409). Called by setup inside its transaction. |
| Active user lookup | `application/usecase/FindActiveUserUseCase` | Used by auth for every session; disabled or deleted users are not found. |
| Passwords | `adapter/outbound/crypto/Argon2PasswordHasher` | Spring Security `Argon2PasswordEncoder` (Argon2id, Bouncy Castle at runtime). |
| Persistence | `adapter/outbound/persistence/JooqUserRepository` | |
| Facade | `adapter/inbound/facade/UsersFacadeAdapter` | `createFirstAdmin`, `findActiveUser`. `NewAccount.toString()` hides the password. |

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `AccountDetailsTest`, `CreateFirstAdminUseCaseTest` | Field rules, first admin with fakes |
| Component | `UsersFacadeComponentTest` | Facade against PostgreSQL: roles, hash, case-insensitive uniqueness, only one admin |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |

## Endpoints

None yet: the first admin is created through `POST /api/v1/setup` (setup context). Endpoints are defined first in
`api-spec/src/main/openapi/users/users.yaml` (API-first).
