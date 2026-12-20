# Users context

[Back to documentation index](../../../docs/index.md)

Status: **first slices built.** Accounts and roles exist; the first admin is created through setup
(CORE-START-3); passwords are checked and changed for the auth context (CORE-AUTH-1, 9); reset links and account
notices work (CORE-AUTH-10, 12). User management (CORE-USER-*) is not built yet.

## Responsibility

Accounts, server roles (Admin, Member), invitations, account notices, profiles and the admin's user management. Admins manage accounts but never see other people's content.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `users-api` | `io.projectmagnest.core.users.api` | `UsersFacade`, `AccountRecoveryFacade` (reset links, notices), `UserId`, `Role`, `NewAccount`, `UserSummary`, `ResetLink`, `AccountNotice`. |
| `users-impl` | `io.projectmagnest.core.users` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `users`. Migrations: `users-impl/src/main/resources/db/migration/users/`.

| Table | Status | Purpose |
| --- | --- | --- |
| `app_user` | Built | An account: username and optional email (each unique ignoring case), display name, Argon2id password hash, image save mode, disabled/deleted state. Second factor columns come with CORE-AUTH-4. |
| `user_role` | Built | Roles per user (`admin`, `member`). Every user is a Member; some are also Admin. |
| `one_time_link` | Built (reset links) | Password reset links, later invitations: hash only, plus the first characters to tell them apart. See [reset links](reset-links.md). |
| `account_notice` | Built | Shown once after the next sign-in: password reset, second factor turned off. See [reset links](reset-links.md#account-notices). |

The second factor is not stored here (the PRD data model has `totp_*` columns on `app_user`): it is the auth
context's, see [auth: second factor](../../../modules/auth/docs/second-factor.md#tables).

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
| Password check (sign in) | `application/usecase/CheckPasswordUseCase`, `domain/StoredCredentials` | Login = username or email address, ignoring case (`lower(...)`, one account at most, because usernames have no @). Unknown login: one Argon2 check against an unused hash (`PasswordHasher.matchesNothing`), so the time is the same. Disabled or deleted: `null` like a wrong password. `findAccountId` also finds disabled and deleted accounts, for auth's count of wrong attempts. |
| Password by id, new password | `CheckPasswordUseCase.verify`, `application/usecase/SetPasswordUseCase` | For auth: `verifyPassword(id, password)` before sensitive changes (one Argon2 check in every case), `changePassword(id, new)` stores a new hash (CORE-AUTH-9; only "not empty", `users.password-invalid`; a disabled user gets `users.user-not-found`, 404). Auth checks the current password, counts wrong answers and signs out the other sessions. |
| Reset links, account notices | `application/usecase/ResetLinksUseCase`, `AccountNoticesUseCase`, `adapter/inbound/facade/AccountRecoveryFacadeAdapter`, `adapter/inbound/schedule/ResetLinkCleanupJob` | [reset-links.md](reset-links.md) |
| Active user lookup | `application/usecase/FindActiveUserUseCase` | Used by auth for every session; disabled or deleted users are not found. |
| Passwords | `adapter/outbound/crypto/Argon2PasswordHasher` | Spring Security `Argon2PasswordEncoder` (Argon2id, Bouncy Castle at runtime). |
| Persistence | `adapter/outbound/persistence/JooqUserRepository` | |
| Facade | `adapter/inbound/facade/UsersFacadeAdapter` | `createFirstAdmin`, `findActiveUser`, `findActiveUserByUsername`, `listActiveAdmins` (admin command), `findAccountId`, `checkPassword`, `verifyPassword`, `changePassword`. `NewAccount.toString()` hides the password. |

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `AccountDetailsTest`, `CreateFirstAdminUseCaseTest`, `CheckPasswordUseCaseTest`, `SetPasswordUseCaseTest`, `ResetLinksUseCaseTest`, `AccountNoticesUseCaseTest`, `LinkTokenTest` (fakes in `Fakes.kt`) | Field rules, first admin, password check, new password, reset links (once, 24 h, newer cancels older, disabled users), notices, token format |
| Component | `UsersFacadeComponentTest`, `AccountRecoveryFacadeComponentTest` | Facade against PostgreSQL: roles, hash, case-insensitive uniqueness, only one admin, sign-in by username or email, disabled and deleted accounts; reset links stored as hashes, used once also in parallel, newer cancels older, notices, admins by username |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |

## Endpoints

None yet: the first admin is created through `POST /api/v1/setup` (setup context). Endpoints are defined first in
`api-spec/src/main/openapi/users/users.yaml` (API-first).
