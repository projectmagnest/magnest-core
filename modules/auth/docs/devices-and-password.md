# Devices and password

[Back to auth](index.md)

Stories: [CORE-AUTH-8](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-8-see-and-sign-out-devices)
(see and sign out devices), [CORE-AUTH-9](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-9-change-my-password)
(change the password), [CORE-AUTH-10](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-10-set-a-new-password-with-a-reset-link)
(reset link) and [CORE-AUTH-12](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-12-restore-access-for-a-locked-out-admin)
(locked-out admin).

## Devices

`ManageDevicesUseCase`, `DevicesController`. A device is a signed-in browser (a row of `auth.web_session`, `kind`
`browser`) or a connected app or browser extension (a row of `auth.access_token`, `kind` `extension` or `app`, with
its `appName`, e.g. "Magnest for Chrome"; see [app tokens](app-tokens.md)).

| Endpoint | |
| --- | --- |
| `GET /api/v1/auth/devices` | This browser first (`current`), then by last use. `browserName` and `osName` come from the User-Agent (`domain/BrowserName`: Chrome, Edge, Firefox, Safari, Opera, Samsung Internet on Windows, macOS, Linux, Android, iOS, iPadOS, ChromeOS; anything else is left out and the web app says "Unknown browser"). No location. |
| `DELETE /api/v1/auth/devices/{id}` | Deletes that session or token: its next request is signed out (`401 auth.token-invalid` for an app). Another user's id answers `404 auth.device-not-found`, like a missing one. |
| `POST /api/v1/auth/devices/sign-out-others` | Deletes every other session and every app token of the user. |

## Changing the password

`ChangePasswordUseCase` (auth), `PasswordController`, `POST /api/v1/auth/password {currentPassword, newPassword}`:

1. The current password is checked by `ConfirmPasswordUseCase` (`UsersFacade.verifyPassword`); wrong answers count
   like wrong sign-ins of the account and answer `422 auth.wrong-password`.
2. The users context stores the new one (`UsersFacade.changePassword`, `SetPasswordUseCase`): any password that is
   not empty (`users.password-invalid` otherwise), no other rules.
3. In the same transaction every other session of the user, their open code steps and every app token are deleted
   (CORE-AUTH-9). This browser stays signed in.

## Setting a new password with a reset link

`ResetPasswordWithLinkUseCase`, `PasswordController`. The links themselves (24 hours, once, hash only) belong to the
users context: [reset links](../../../modules/users/docs/reset-links.md).

| Endpoint | |
| --- | --- |
| `POST /api/v1/auth/password-reset/check {token}` | Public. `{username, secondFactorEnabled}` for the page, `Cache-Control: no-store`; `404 users.link-invalid`. |
| `POST /api/v1/auth/password-reset {token, newPassword}` | Public. 204. In one transaction: the users context uses the link up, stores the password and adds the `password-reset` notice; auth deletes every session of the user (also this browser's, if it was the user's), their open code steps and every app token, and forgets the count of wrong passwords for the account from every address, so a locked-out admin can sign in at once. The second factor stays on (CORE-AUTH-10). |

Both need the CSRF token like every state-changing request; the 256-bit token is the proof, so they are not slowed
down. A public server takes them only over HTTPS (`403 auth.https-required`). The token goes in the body, never in an
API path.


## Joining from an invitation

`JoinUseCase`, `JoinController` (CORE-USER-2). Invitations themselves (7 days, once, hash only, the field rules) belong
to the users context: [invitations](../../../modules/users/docs/invitations.md).

| Endpoint | Behaviour |
| --- | --- |
| `POST /api/v1/auth/join/check {token}` | Public. `{invitedBy}` (the admin's display name) for the page, `Cache-Control: no-store`; `404 users.invitation-invalid`. |
| `POST /api/v1/auth/join {token, username, displayName, password, email?}` | Public. 201 and the session cookie: the new Member is signed in at once. A session of someone else in this browser is ended (the web app asks them to sign out before, so this happens only from another tab). Field errors 422, taken names 409, see [invitations](../../../modules/users/docs/invitations.md#rules). |

On a public server both need HTTPS (`403 auth.https-required`), checked before the token is looked at, like signing
in. Wrong tokens are not counted: a token has 256 random bits.

## Turning the second factor off for someone

`auth-api` `SecondFactorFacade.turnOffForUser(id)` (`TurnOffSecondFactorForUserUseCase`, adapter
`adapter/inbound/facade/SecondFactorFacadeAdapter`): deletes the secret and the recovery codes without password or
code, adds the `second-factor-off` notice if it was on, and signs the user out of every browser, app and extension
(someone else changed how the account is protected, so every way in starts over). Used by the [admin command](../../../app/docs/admin-command.md)
(CORE-AUTH-12), and by admins in Admin › Users through `AccountAccess` (CORE-USER-8).

## Notices

`GET /api/v1/auth/session` includes `notices` (open account notices from the users context, `SeeAccountNoticesUseCase`);
`POST /api/v1/auth/session/notices/{id}/seen` marks one seen. Because they come only with a signed-in session, they
are never shown on the sign-in page.

The web app's `/notice` page marks them seen as soon as it shows them. Until the server has answered, it still sends
them, so `RequireSignedIn` does not lead back to `/notice` while that is going on (`markNoticesSeenMutationKey`): a
button clicked at once ("Turn on the second factor", "Continue to Magnest") goes where it says. If marking fails, the
notices come again.

## Web app

`/settings/devices` (`DevicesPage`, in the side menu under Settings) and the Password card of `/settings/security`
(`SecuritySettingsPage`). `/reset-password/:token` (`ResetPasswordPage`: check on open, new password twice, then to
sign in with "Your new password is saved"; a used or expired link shows "This link no longer works") and `/notice`
(`AccountNoticePage`: `RequireSignedIn` sends a signed-in user with open notices there first, keeping the address they
asked for; the page marks them seen as soon as it shows them and offers to turn the second factor on again).
