# User administration

[Back to users](index.md)

Stories: [CORE-USER-4](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-4-see-all-users)
(see all users), [CORE-USER-5](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-5-give-or-remove-the-admin-role)
(Admin role), [CORE-USER-6](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-6-always-keep-one-admin)
(always keep one admin), [CORE-USER-7](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-7-create-a-reset-link)
(reset link), [CORE-USER-8](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-8-turn-off-a-lost-second-factor)
(lost second factor), [CORE-USER-9](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-9-disable-and-enable-an-account)
(disable and enable) and [CORE-USER-10](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-10-delete-and-restore-an-account)
(delete and restore).

## Rules

`domain/UserAdministration.kt`, `application/usecase/UserAdministrationUseCase` (lists, role, disable/enable),
`SignInHelpUseCase` (reset link, second factor), `UserDeletionUseCase` (delete, restore, remove),
`AdministrationChanges.kt` (the steps every change starts with), `adapter/outbound/persistence/JooqUserAdministrationRepository`,
`JooqUserDeletionRepository`, `adapter/inbound/rest/UsersController`.

| Rule | Value |
| --- | --- |
| What admins see | Display name, username, roles, status (active, disabled, deleted), joined, last use, storage, since when the second factor is on, and for deleted accounts when, by whom and until when. **Never** anything a user keeps: the `AdminUser` schema has no field for it, and `UsersComponentTest` checks the exact field set. |
| Admin role | Any active admin gives it to an active user or takes it from an admin, also from themselves. It works at once: auth loads the user's roles on every request. Doing it again changes nothing. A disabled user cannot get it (`users.user-disabled`, 422). |
| Last admin | The last **active** admin cannot be disabled, deleted or lose the role (`users.last-admin`, 409). A disabled admin keeps the role but does not count. |
| Two admins at once | Every change first takes a transaction-scoped PostgreSQL advisory lock (`lockAdministration`, `pg_advisory_xact_lock`), then checks that the caller is still an active admin (`users.admin-required`, 403) and counts the active admins. So two admins removing each other at the same moment cannot both succeed; `UsersComponentTest` races them 20 times. |
| Disable | Not yourself (`users.not-yourself`, 422). Sets `disabled_at`; roles stay, so enabling brings the account back as before. Publishes `UserDisabled`: auth deletes every session and open code step of the user in the same transaction. The user's requests fail at once anyway (auth only accepts active users). |
| Enable | Clears `disabled_at`, publishes `UserEnabled`. The user signs in with the same password. |
| Invitations | Losing the Admin role or being disabled cancels the admin's open invitations for good (decision Q5); enabling or a new role does not bring them back. |
| Deleted users | Only in the Deleted list; every action but restore answers `users.user-not-found` for them. |
| Who may act | Every change first takes the lock and checks that the caller is still an active admin (`startChange` in `AdministrationChanges.kt`). Nobody disables or deletes themselves, so only another active admin can remove an admin: the last-admin check on delete and disable is a safeguard. |

## Sign-in help

| Rule | Value |
| --- | --- |
| Reset link (CORE-USER-7) | `POST …/{id}/reset-link`: for an active user only (`users.user-disabled` for a disabled one); the same link as the server command makes ([reset links](reset-links.md)), with the admin as `created_by`; a new one cancels older open ones. The answer has `Cache-Control: no-store`; the web app shows it once in `ResetLinkCreated` (`LinkCreatedDialog`). Not offered for yourself: Settings › Security changes your own password. |
| Second factor (CORE-USER-8) | `AdminUser.secondFactorSince` comes from auth through `AccountAccess.secondFactorSince` (asked once per page; a factor still being added counts as off). `POST …/{id}/second-factor/turn-off` calls `AccountAccess.turnOffSecondFactor`: auth removes the app and the recovery codes and adds the `second-factor-off` notice in the same transaction; the password stays. Off already → `users.second-factor-off` (409; the web app then shows it as off). The web app asks first. |

## Deleting, restoring, removing

| Rule | Value |
| --- | --- |
| Delete | `POST …/{id}/delete {confirmUsername}`: the typed username must match, ignoring case and surrounding spaces (`users.confirmation-mismatch`, 422; checked on the server, not only in the dialog). Not yourself. Sets `deleted_at`, `deleted_by` and `deleted_by_name` (the admin's display name then), cancels the user's open invitations and reset links, publishes `UserDeleted`: auth deletes every session. Content and shares will follow the event when they exist. |
| Reserved | The row stays, so the username and email address stay taken (unique indexes) until it is removed. |
| Restore | `POST …/{id}/restore` within 30 days (`Deletion.RESTORE_PERIOD`): the account comes back as it was, active or disabled, with its roles; invitations cancelled by the deletion stay cancelled. Publishes `UserRestored`. Later than 30 days: `users.user-not-found`. |
| Remove for good | `UsersCleanupJob` (daily, `magnest.users.cleanup-cron`) asks `UserDeletionUseCase.dueForRemoval` (at most 500 a run, oldest first) and removes each account in its own transaction: under the lock, it checks the 30 days again (a restore a moment earlier wins), publishes `UserPurged` (auth removes second factor, recovery codes, sessions and counts of wrong attempts) and deletes the row (roles, links and notices cascade). One that fails is logged and tried the next day. |
| Who deleted | The Deleted list shows the deleting admin's current display name; once that admin is removed for good, the stored `deleted_by_name`. |
| Deleted list | `GET /api/v1/admin/users?status=deleted`: accounts deleted in the last 30 days, newest deletion first, then `id` ([paged list](../../../platform/persistence/docs/paging.md) "admin-users-deleted", index `app_user_deleted_idx`; `deleted_at` is nullable, so the key says `nullsExcludedByFilter`). The 30-day limit moves with the clock and is not part of the cursor. Counts: `deleted` counts the same accounts. |

## Events (`users-api`)

`UserEvent` with `UserDisabled`, `UserEnabled`, `UserDeleted`, `UserRestored` and `UserPurged`: published with Spring's `ApplicationEventPublisher`
(`adapter/outbound/event/SpringUserEventPublisher`) inside the change's transaction, handled synchronously
(`@EventListener`). A listener that fails rolls the change back. Listeners: auth's `UserEventsListener` (signs out on `UserDisabled` and `UserDeleted`, forgets the account on `UserPurged`).

## Last use

Column `app_user.last_used_at` (deviation from the PRD data model, which keeps last use only per session; decision Q3):
it must survive signing out and disabling, so the list can show "3 weeks ago" for a disabled user. Auth calls
`UsersFacade.recordUse` when a session starts and when it records a session's use (at most once a minute); an older
time never overwrites a newer one.

## Storage

`users-api` `StorageUsage.bytesByUser(ids)`: implemented by content (`ContentStorageUsage`, see
[content](../../../modules/content/docs/index.md)); without it, the users context counts 0 (`UsersModuleConfiguration`,
`ObjectProvider.getIfAvailable`). The rule (CORE-IMG-13): the real size of every file the user has saved. A file
several users have counts in full for each of them, even though it is stored once; a file in several of one user's
items counts once; items in the trash count; previews and the Magpie artworks do not. Asked once per page, for the
users of that page.

## List

`GET /api/v1/admin/users` (`status=current`, the default) is a [paged list](../../../platform/persistence/docs/paging.md) "admin-users": by
`lower(display_name)`, then `id`, from the partial index `app_user_current_by_name_idx` (not deleted). Search `q`:
trimmed, at most 100 characters (`users.search-invalid`, 400), part of the display name or username ignoring case,
`%`, `_` and `\` matched literally. The search is part of the cursor's fingerprint. No index for the search: the
list of users of one server is small enough for a filter.

## Endpoints

Spec: `api-spec/src/main/openapi/users/users.yaml`. Admins only (`/api/v1/admin/**`).

| Method and path | Result |
| --- | --- |
| `GET /api/v1/admin/users?status&q&limit&after` | `AdminUserPage {items: AdminUser[], nextCursor?}`; `status` `current` or `deleted` |
| `GET /api/v1/admin/users/counts` | `{current, deleted}` |
| `GET /api/v1/admin/users/{id}` | `AdminUser` |
| `PUT`/`DELETE /api/v1/admin/users/{id}/roles/admin` | `AdminUser` as it is now |
| `POST /api/v1/admin/users/{id}/disable`, `…/enable` | `AdminUser` as it is now |
| `POST /api/v1/admin/users/{id}/reset-link` | 201 `CreatedLink {path, expiresAt}`, `no-store` |
| `POST /api/v1/admin/users/{id}/second-factor/turn-off` | `AdminUser` as it is now |
| `POST /api/v1/admin/users/{id}/delete {confirmUsername}`, `…/restore` | `AdminUser` as it is now (with `deletion` when deleted) |

## Web app

`AdminUsersPage` (`/admin/users`): HTTP banner when the page is served over `http:`, count, search (asks the server
300 ms after typing stops), table (scrolls sideways on phones), "Invite someone" (the invitation dialog), "Manage"
opens `UserPanel` (`SidePanel`: Admin `Toggle`; Sign-in help with Create link and Turn off for active users other than
you; Disable or Enable, Delete) and `LastAdminDialog` for `users.last-admin`. Turning off and deleting ask first
(`UserDialogs.tsx`: `TurnOffSecondFactorDialog`, `DeleteUserDialog` with the typed username). `Tabs` switch between
Users and Deleted (date and admin, removal date, storage, Restore). Admin › Users is the first link of the Admin menu.

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `UserAdministrationUseCaseTest` | Storage and second factor per user, search, roles, last admin also for yourself, disabled admins do not count, disable/enable with events and cancelled invitations, not yourself, last use only forward |
| Unit | `SignInHelpUseCaseTest`, `UserDeletionUseCaseTest` | Reset link only for active users, as the admin; second factor off once; delete needs the username, events, cancelled links and invitations, not yourself, disabled admins may not act; restore at 30 days minus a second keeps the disabled state; at 30 days plus a second no restore, removal once; a restored account is not removed |
| Component | `UsersComponentTest` | Exact fields, 120 users walked in parts with equal names, search, cursor bound to the search, 401/403, roles, last admin, disable/enable with the event, the race of two admins |
| Component | `SignInHelpAndDeletionComponentTest` | Reset link works, `no-store`, newer cancels older, 403, disabled 422; second factor since and off once (409); delete with mismatch, not yourself, event, username reserved, lists and counts, cursor bound to the status, restore with event; 31 days: not listed, no restore, the clean-up job removes it with `UserPurged`, the name of a removed admin stays; 23 deleted accounts walked in parts |
| Component (auth) | `UserEventsListenerComponentTest`, `WebSessionUseCasesTest` | Disabling or deleting ends every session of the user only; removal leaves no second factor, codes or counts, others keep theirs; `AccountAccess` reports working second factors only and turns one off once, with the notice; last use at sign-in and once a minute |
| Integration | `UserManagementIntegrationTest` | List, counts, role at once, last admin, disable signs out at once, enable; second factor off and reset link, then the new password alone signs in with both notices; delete signs out, Deleted list, restore — against the contract |
| Web | `AdminUsersPage.test.tsx`, `formatting.test.tsx` | Table, search, paging, panel actions, disabled user, yourself, last-admin dialog and Escape, invite, reset link, second factor off after confirming, delete after typing the username, Deleted tab and restore, tabs by keyboard; bytes |
| E2E | `user-management.spec.ts` (desktop, phone) | Find a user, make admin at once and back, disable signs out at once and enable, last admin, second factor off and reset link in another browser with the notices, delete signs out and restore, pages fit the screen |
