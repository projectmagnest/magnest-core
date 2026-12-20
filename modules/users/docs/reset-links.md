# Reset links and account notices

[Back to users](index.md)

Story: [CORE-AUTH-10](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-10-set-a-new-password-with-a-reset-link)
(set a new password with a reset link). Links are made by the [admin command](../../../app/docs/admin-command.md)
(CORE-AUTH-12) and by admins in Admin › Users (CORE-USER-7, [administration](administration.md#sign-in-help)).

## Reset links

`domain/ResetLink.kt` (`LinkToken`, `OneTimeLink`), `application/usecase/ResetLinksUseCase`,
`adapter/outbound/persistence/JooqOneTimeLinkRepository`, facade `AccountRecoveryFacade` (`users-api`).

| Rule | Value |
| --- | --- |
| Token | 32 random bytes, Base64url (43 characters). Only its SHA-256 is stored (`token_hash`), plus the first 6 characters (`token_start`) so admins can tell links apart later. |
| Link | `/reset-password/<token>`, a page of the web app. The web app sends the token to the API only in request bodies, so it does not end up in access logs of API paths. |
| Lifetime | 24 hours (`OneTimeLink.RESET_LIFETIME`). |
| Once | Using a link is one `UPDATE … WHERE used_at IS NULL AND cancelled_at IS NULL AND expires_at > now RETURNING user_id`: two requests at the same moment cannot both use it (`AccountRecoveryFacadeComponentTest`). |
| One open link per user | A new link cancels the user's older open ones (`cancelled_at`). |
| Invalid | Unknown, used, cancelled, expired, or the user is disabled or deleted: all answer `users.link-invalid` (404). |
| New password | Only "not empty" (`users.password-invalid`). It is checked before the link is used, so a typing mistake does not waste the link. |
| Clean-up | `adapter/inbound/schedule/UsersCleanupJob`, cron `magnest.users.cleanup-cron` (default 03:40): links a week after they expired; also deleted accounts after 30 days ([administration](administration.md#deleting-restoring-removing)). Deleting an account cancels its open reset links, so they do not work again after a restore. |

Signing out everywhere, forgetting the count of wrong passwords and the HTTP endpoints are the auth context's part:
see [auth: reset links](../../../modules/auth/docs/devices-and-password.md#setting-a-new-password-with-a-reset-link). The users
context cannot have those public endpoints itself: it would need `auth-api` (`PublicEndpoint`, `HttpsRequirement`),
and `auth-api` already uses `users-api`, which rule A12 forbids. Signed-in endpoints are fine in users-impl, see
[`AccountPrincipal`](invitations.md#who-is-signed-in-accountprincipal).

## Account notices

`application/usecase/AccountNoticesUseCase`, `adapter/outbound/persistence/JooqAccountNoticeRepository`.

| Kind | Added by |
| --- | --- |
| `password-reset` | `ResetLinksUseCase.resetPassword`, in the same transaction as the new password. |
| `second-factor-off` | The auth context when someone else turns the second factor off (`SecondFactorFacade.turnOffForUser` for the admin command, `AccountAccess.turnOffSecondFactor` for Admin › Users, CORE-USER-8). |

Open notices (`seen_at` empty) are delivered with "who am I" (`SignedInUser.notices`) and shown by the web app once,
right after signing in, never on the sign-in page (CORE-AUTH-10). The web app marks them seen as soon as it shows
them. Marking someone else's notice does nothing.

## Tables

| Table | Columns |
| --- | --- |
| `users.one_time_link` | `id`, `kind` (`invitation`, `reset`), `token_hash` (unique), `token_start`, `user_id`, `created_by` (empty for the command), `created_at`, `expires_at`, `used_at`, `cancelled_at` |
| `users.account_notice` | `id`, `user_id`, `kind` (`password-reset`, `second-factor-off`), `created_at`, `seen_at` |

Both refer to `users.app_user` by foreign key (same schema).
