# Profile

Story: [CORE-USER-11](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md#core-user-11-edit-my-profile)
(edit my profile). Screen: Settings › Profile ([mockup](https://github.com/projectmagnest/magnest-prd/blob/main/design/screens/user-management/settings-profile.html)).

Any signed-in user changes their own account here; nobody changes another user's profile.

| Detail | Rule |
| --- | --- |
| Username | Shown read-only. It cannot be changed in the MVP: there is no endpoint, and `PATCH …/profile` ignores a `username` field. |
| Display name | Changed at any time, no password (1 to 100 characters, trimmed; `users.display-name-invalid`). The menu and greeting show it at once. |
| Email address | Adding, changing and removing it all need the current password. It is a second way to sign in. |
| Image save mode | `original` or `compressed`: the save popup starts with the user's last choice (CORE-IMG-3). Column `image_save_mode` (migration `V202612210200`; the first version of the column was never used), default `compressed` since `V202612231000` (new accounts start compressed; existing users keep their choice). Size and quality: [image settings](image-settings.md). |

## Endpoints

| Endpoint | Answer |
| --- | --- |
| `GET /api/v1/users/me/profile` | `{username, displayName, email, imageSaveMode}` |
| `PATCH /api/v1/users/me/profile {displayName}` | The profile as it is now. |
| `PUT /api/v1/users/me/email {email, password}` | The profile as it is now; `email` null or empty removes it. |
| `PUT /api/v1/users/me/image-save-mode {imageSaveMode}` | The profile as it is now. The web app sends it when the user saves images with a changed choice (CORE-IMG-3). |

Errors of the email change, checked in this order:

1. `users.email-invalid` (422): the shape is wrong. Checked first, so a typo costs no password attempt.
2. `auth.too-many-attempts` (429, `Retry-After`): the account has to wait after wrong passwords.
3. `users.wrong-password` (422): counted like a wrong sign-in of the account (CORE-AUTH-2), and kept: the use case
   does not roll back for it (`noRollbackFor`).
4. `users.email-taken` (409): another account has the address, ignoring case, also one deleted in its 30 days
   ([deleting](administration.md#deleting-restoring-removing)). Checked only after the right password, so nobody
   learns which addresses are in use without it. Two requests racing for one address end at the unique index,
   which answers the same code.

## How it is built

- `application/usecase/ProfileUseCase`, `application/port/ProfileRepository` (`JooqProfileRepository`),
  `adapter/inbound/rest/ProfileController`, `domain/Profile.kt` (with `WrongPasswordException`).
- The password check belongs to auth, which counts wrong attempts. users-api `PasswordConfirmation` is implemented by
  auth's `adapter/inbound/facade/PasswordConfirmationAdapter`, which calls the same `ConfirmPasswordUseCase` as the
  password change and the second factor. The users context answers with its own `users.wrong-password`.
- No HTTPS check of its own, like the password change (CORE-AUTH-9): on a public server signing in already needs
  HTTPS, so no signed-in request comes over plain HTTP. users-impl also may not use auth-api's `HttpsRequirement`
  (rule A12).
- Web: `features/user-management/ProfilePage.tsx` (`/settings/profile`, first entry under Settings in the menu). The
  password field appears once the address differs from the saved one, or when there is one to remove. The Magpie
  collection switch of the mockup comes with that feature.

## Tests

- Component: `ProfileComponentTest` (users, with `FakePasswordConfirmation`); `ImageSaveModeComponentTest` (CORE-IMG-3).
- Integration: `UserManagementIntegrationTest` (real counting: five wrong passwords, then 429; signing in with the
  new address); `SavingImagesIntegrationTest` (save mode).
- Web: `ProfilePage.test.tsx`; E2E: `user-management.spec.ts` (CORE-USER-11).
