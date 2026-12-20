# Invitations and joining

[Back to users](index.md)

Stories: [CORE-USER-1](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-1-invite-someone)
(invite), [CORE-USER-2](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-2-join-with-an-invitation)
(join) and [CORE-USER-3](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-3-manage-open-invitations)
(see and cancel open invitations).

## Rules

`domain/Invitation.kt`, `application/usecase/InvitationsUseCase`, `adapter/outbound/persistence/JooqInvitationRepository`.

| Rule | Value |
| --- | --- |
| Storage | A row of `users.one_time_link` with `kind = 'invitation'` and `user_id` = the admin who made it. Token as for [reset links](reset-links.md#reset-links): 32 random bytes, only the SHA-256 and the first 6 characters are stored. |
| Link | `/join/<token>`, a page of the web app. The server returns the path, not a whole address: the web app puts its own address in front, so a reverse proxy never makes the link wrong. Shown once (`Cache-Control: no-store`); the list never shows it again. |
| Lifetime | 7 days (`Invitation.LIFETIME`). Any number of open invitations; a new one cancels none. |
| Who may | An active admin. Every admin sees and cancels every open invitation, not only their own. |
| Open | Not used, not cancelled, not expired, **and its admin is still an active admin**. A disabled, deleted or demoted admin's invitations stop working at once, without a write (one `EXISTS` in every query); stage 2 also cancels them when an admin is disabled. |
| Joining | One transaction: check the fields (account rules in `domain/AccountDetails.kt`), check that username and email are free, then use the link (`UPDATE … WHERE open RETURNING`), then insert the account with the Member role. A field error or a taken name leaves the link usable. Two people with the same link at the same moment: one account, the other gets `users.invitation-invalid`. |
| Taken | Username and email are compared ignoring case, also against disabled and deleted accounts (their names stay reserved). `users.username-taken`, `users.email-taken` or both at once `users.username-and-email-taken` (409), so the form marks both fields. A race between the check and the insert ends in the unique index and gives the same codes. |
| Invalid | Unknown, used, cancelled, expired, or the admin is no longer an active admin: `users.invitation-invalid` (404), the same answer for all, so a link says nothing about why. |
| Clean-up | The daily `UsersCleanupJob` removes every kind of link a week after it expired. |

## List of open invitations

`GET /api/v1/admin/invitations` is a [paged list](../../../platform/persistence/docs/paging.md): newest first
(`created_at DESC, id DESC`), from the partial index `one_time_link_open_invitation_idx`, which holds only open
invitations, so used and cancelled links cost nothing. The creator's display name is joined from `app_user`.

## Endpoints

Spec: `api-spec/src/main/openapi/users/users.yaml`. `/api/v1/admin/**` is for admins only in the
[HTTP security rules](../../../modules/auth/docs/index.md#built-so-far) (403 for a Member, 401 signed out); the use case
checks again that the admin is still active.

| Method and path | Result |
| --- | --- |
| `POST /api/v1/admin/invitations` | 201 `CreatedLink {path, expiresAt}`, `no-store`. |
| `GET /api/v1/admin/invitations?limit&after` | `InvitationPage {items, nextCursor?}`: `id`, `linkStart`, `createdAt`, `expiresAt`, `createdBy {id, displayName}`. |
| `DELETE /api/v1/admin/invitations/{id}` | 204. `users.invitation-not-found` (404) when it is not open any more. |

Joining is public and starts a session, so its endpoints are the auth context's, as for reset links:
[auth: joining](../../../modules/auth/docs/devices-and-password.md#joining-from-an-invitation). Auth calls
`InvitationsFacade` (`users-api`).

## Who is signed in: `AccountPrincipal`

The admin endpoints live in users-impl, but the signed-in user is set by the auth context, and users-impl may not
use `auth-api` (A12: `auth-api` already uses `users-api`). So `users-api` declares `AccountPrincipal`
(`userId`, `isAdmin`), auth's `MagnestPrincipal` implements it, and `adapter/inbound/rest/CurrentAccount.kt` reads it
from the security context. Any context can have signed-in endpoints this way; only public endpoints
(`PublicEndpoint`, `HttpsRequirement`) still need auth.

## Web app

`web/src/features/user-management`: `AdminInvitationsPage` (`/admin/invitations`: table, Create invitation, Cancel,
loads more while scrolling), `LinkCreatedDialog` (the whole link once, Copy; also for reset links, see [administration](administration.md#sign-in-help)),
`JoinPage` (`/join/:token`: who invited, the form with the server's field errors, "no longer works" page; a browser
that is signed in is told so and signs out first, the link stays unused), `RequireAdmin` (a Member gets "not found").
The Admin section of the side menu is shown to admins only.

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `InvitationsUseCaseTest` | Only active admins invite, 7 days, list, cancel, join as Member, field errors and taken names keep the link, invalid links |
| Component | `InvitationsComponentTest` | Endpoints: hash only, 401/403, paged walk with equal times, paging errors, cancel |
| Component | `InvitationsFacadeComponentTest` | Join once also in parallel, deleted users' names reserved, creator disabled/deleted/demoted, two joins with one username |
| Component (auth) | `JoinComponentTest`, `SecurityConfigurationComponentTest` | Join signs in, replaces another session, HTTPS; `/api/v1/admin/**` for admins only |
| Integration | `UserManagementIntegrationTest` | Invite, check, join, Member session, link used up, taken username, against the contract |
| Web | `AdminInvitationsPage.test.tsx`, `JoinPage.test.tsx` | Table, paging, dialog, admin-only menu; join, field errors, invalid link, signed-in browser |
| E2E | `user-management.spec.ts` (desktop, phone) | Admin invites, second browser joins and is a Member, link works once, taken username, cancel |
