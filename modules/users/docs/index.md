# Users context

[Back to documentation index](../../../docs/index.md)

Status: **first slices built.** Accounts and roles exist; the first admin is created through setup
(CORE-START-3); passwords are checked and changed for the auth context (CORE-AUTH-1, 9); reset links and account
notices work (CORE-AUTH-10, 12). User management: invitations and joining (CORE-USER-1, 2, 3), the users list, the Admin
role, the last-admin rule (CORE-USER-4, 5, 6), reset links and turning off a lost second factor by admins
(CORE-USER-7, 8), disabling and enabling (CORE-USER-9), deleting, restoring and removing for good (CORE-USER-10) and
the profile (CORE-USER-11) are built.

## Responsibility

Accounts, server roles (Admin, Member), invitations, account notices, profiles and the admin's user management. Admins manage accounts but never see other people's content.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `users-api` | `io.projectmagnest.core.users.api` | `UsersFacade`, `AccountRecoveryFacade` (reset links, notices), `InvitationsFacade` (joining), `AccountPrincipal` (who is signed in, implemented by auth), `UserEvent` (`UserDisabled`, `UserEnabled`, `UserDeleted`, `UserRestored`, `UserPurged`), `AccountAccess` (second factors for admins, implemented by auth), `PasswordConfirmation` (asking the password again, implemented by auth), `StorageUsage` (implemented by content), `UserId`, `Role`, `NewAccount`, `UserSummary`, `ResetLink`, `AccountNotice`. |
| `users-impl` | `io.projectmagnest.core.users` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `users`. Migrations: `users-impl/src/main/resources/db/migration/users/`.

| Table | Status | Purpose |
| --- | --- | --- |
| `app_user` | Built | An account: username and optional email (each unique ignoring case), display name, Argon2id password hash, image save mode, size and quality of compressed images ([image settings](image-settings.md)), disabled/deleted state with the deleting admin and their name then ([deleting](administration.md#deleting-restoring-removing)), last use ([administration](administration.md#last-use)). Second factor columns come with CORE-AUTH-4. |
| `server_setting` | Built | One row: the image size and quality new accounts start with, and "Always compress images" ([image settings](image-settings.md)). |
| `user_role` | Built | Roles per user (`admin`, `member`). Every user is a Member; some are also Admin. |
| `one_time_link` | Built | Password reset links and invitations (`kind`): hash only, plus the first characters to tell them apart. See [reset links](reset-links.md), [invitations](invitations.md). |
| `account_notice` | Built | Shown once after the next sign-in: password reset, second factor turned off. See [reset links](reset-links.md#account-notices). |

The second factor is not stored here (the PRD data model has `totp_*` columns on `app_user`): it is the auth
context's, see [auth: second factor](../../../modules/auth/docs/second-factor.md#tables).

## Requirements

| Feature | Stories |
| --- | --- |
| [User management](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md) | CORE-USER-1 to CORE-USER-11 |
| [Saving images (image settings)](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md) | CORE-IMG-3, CORE-IMG-14 to CORE-IMG-16 |
| [First start (first admin)](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md) | CORE-START-3, CORE-START-5 |

Based on: [Users and access](https://github.com/projectmagnest/magnest-prd/blob/main/concept/users-and-access.md).

## Notes for the implementation

- The last active admin can never be disabled, deleted or lose the role, also when two admins act at the same moment (CORE-USER-6): every change takes the administration lock first, see [administration](administration.md#rules).
- Deleting a user publishes `UserDeleted` so content and sharing hide the user's data, `UserPurged` 30 days later so they remove it; nothing else references `app_user` by foreign key (no cross-schema keys).

## Built so far

| Topic | Where | Notes |
| --- | --- | --- |
| Account rules | `domain/AccountDetails.kt` | `Username` 1–64 characters, no `@`, no spaces; `DisplayName` 1–100; `EmailAddress` optional; `Password` not empty, at most 1024 (no other rules, PRD). Codes `users.username-invalid`, `users.display-name-invalid`, `users.email-invalid`, `users.password-invalid` (422). |
| First admin | `application/usecase/CreateFirstAdminUseCase` | Roles Admin and Member. Refuses when an admin exists (`users.admin-exists`, 409). Called by setup inside its transaction. |
| Password check (sign in) | `application/usecase/CheckPasswordUseCase`, `domain/StoredCredentials` | Login = username or email address, ignoring case (`lower(...)`, one account at most, because usernames have no @). Unknown login: one Argon2 check against an unused hash (`PasswordHasher.matchesNothing`), so the time is the same. Disabled or deleted: `null` like a wrong password. `findAccountId` also finds disabled and deleted accounts, for auth's count of wrong attempts. |
| Password by id, new password | `CheckPasswordUseCase.verify`, `application/usecase/SetPasswordUseCase` | For auth: `verifyPassword(id, password)` before sensitive changes (one Argon2 check in every case), `changePassword(id, new)` stores a new hash (CORE-AUTH-9; only "not empty", `users.password-invalid`; a disabled user gets `users.user-not-found`, 404). Auth checks the current password, counts wrong answers and signs out the other sessions. |
| Reset links, account notices | `application/usecase/ResetLinksUseCase`, `AccountNoticesUseCase`, `adapter/inbound/facade/AccountRecoveryFacadeAdapter`, `adapter/inbound/schedule/UsersCleanupJob` | [reset-links.md](reset-links.md) |
| Invitations, joining | `application/usecase/InvitationsUseCase`, `adapter/inbound/rest/InvitationsController`, `adapter/inbound/facade/InvitationsFacadeAdapter` | [invitations.md](invitations.md) |
| Users lists, Admin role, last admin, disable/enable, reset links and second factors for admins, delete/restore/remove | `application/usecase/UserAdministrationUseCase`, `SignInHelpUseCase`, `UserDeletionUseCase`, `adapter/inbound/rest/UsersController`, `adapter/inbound/schedule/UsersCleanupJob` | [administration.md](administration.md) |
| Image settings (own size and quality, the default for new accounts, always compress) | `application/usecase/ImageSettingsUseCase`, `adapter/inbound/rest/ProfileController`, `ServerSettingsController` | [image-settings.md](image-settings.md) |
| Profile (display name, email address with the password) | `application/usecase/ProfileUseCase`, `adapter/inbound/rest/ProfileController`, `adapter/outbound/persistence/JooqProfileRepository` | [profile.md](profile.md) |
| Active user lookup | `application/usecase/FindActiveUserUseCase` | Used by auth for every session; disabled or deleted users are not found. |
| Passwords | `adapter/outbound/crypto/Argon2PasswordHasher` | Spring Security `Argon2PasswordEncoder` (Argon2id, Bouncy Castle at runtime). |
| Persistence | `adapter/outbound/persistence/JooqUserRepository` | |
| Facade | `adapter/inbound/facade/UsersFacadeAdapter` | `createFirstAdmin`, `findActiveUser`, `findActiveUserByUsername`, `listActiveAdmins` (admin command), `findAccountId`, `checkPassword`, `verifyPassword`, `changePassword`, `imageSaveSettings` (content, when an image arrives). `NewAccount.toString()` hides the password. |

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `AccountDetailsTest`, `CreateFirstAdminUseCaseTest`, `CheckPasswordUseCaseTest`, `SetPasswordUseCaseTest`, `ResetLinksUseCaseTest`, `AccountNoticesUseCaseTest`, `LinkTokenTest` (fakes in `Fakes.kt`) | Field rules, first admin, password check, new password, reset links (once, 24 h, newer cancels older, disabled users), notices, token format |
| Component | `UsersFacadeComponentTest`, `AccountRecoveryFacadeComponentTest` | Facade against PostgreSQL: roles, hash, case-insensitive uniqueness, only one admin, sign-in by username or email, disabled and deleted accounts; reset links stored as hashes, used once also in parallel, newer cancels older, notices, admins by username |
| Unit, component | `InvitationsUseCaseTest`, `InvitationsComponentTest`, `InvitationsFacadeComponentTest` | [invitations.md](invitations.md#tests) |
| Unit, component | `UserAdministrationUseCaseTest`, `SignInHelpUseCaseTest`, `UserDeletionUseCaseTest`, `UsersComponentTest`, `SignInHelpAndDeletionComponentTest` | [administration.md](administration.md#tests) |
| Component (profile) | `ProfileComponentTest` | [profile.md](profile.md#tests) |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A13 |

## Endpoints

Defined first in `api-spec/src/main/openapi/users/users.yaml` (API-first). Admin endpoints are under
`/api/v1/admin/`, which only admins reach (auth's security rules).

| Method and path | Details |
| --- | --- |
| `POST`/`GET /api/v1/admin/invitations`, `DELETE …/{id}` | [Invitations](invitations.md#endpoints) |
| `GET /api/v1/admin/users`, `…/counts`, `…/{id}`, `PUT`/`DELETE …/{id}/roles/admin`, `POST …/{id}/disable`, `…/enable`, `…/reset-link`, `…/second-factor/turn-off`, `…/delete`, `…/restore` | [Administration](administration.md#endpoints) |
| `GET`/`PATCH /api/v1/users/me/profile`, `PUT /api/v1/users/me/email` | [Profile](profile.md#endpoints) |

The first admin is created through `POST /api/v1/setup` (setup context); joining and reset links are public, so their
endpoints are auth's.
