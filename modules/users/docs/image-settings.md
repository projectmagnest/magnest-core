# Image settings

[Back to users](index.md)

Stories: [CORE-IMG-14 to 16](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md#core-img-14-set-how-much-images-are-compressed).
Screens: Settings › Images ([mockup](https://github.com/projectmagnest/magnest-prd/blob/main/design/screens/saving-images/settings-images.html)),
Admin › Images ([mockup](https://github.com/projectmagnest/magnest-prd/blob/main/design/screens/saving-images/admin-images.html)).

Users keeps how a user's compressed images are made; [content](../../../modules/content/docs/compression.md) reads it
when an image arrives, and [storage](../../../modules/storage/docs/image-processing.md#target-size) makes the pixels.

| Setting | Choices | Where |
| --- | --- | --- |
| Longest side | 1024, 1080 or 1280 px; default 1024 | Per user: `app_user.image_max_side` |
| Quality | 90, 95 or 100 %; default 95 | Per user: `app_user.image_quality` |
| Default for new accounts | the same choices | `server_setting.default_image_max_side`, `default_image_quality` |
| Always compress images | on or off; default off | `server_setting.always_compress`, for everyone, admins included |

Migration `V202612231000__users_image_settings.sql`. `server_setting` has exactly one row (`id = 1`, check). Check
constraints allow only the values offered; `domain/ImageSettings.of` refuses others with
`users.image-settings-invalid` (422).

- A new account copies the default in the same `INSERT` (`JooqUserRepository.insert` selects it from
  `server_setting`), so an admin's change applies to accounts created from then on, existing users keep theirs
  (CORE-IMG-15). Accounts that existed before the migration got 1024 px / 95 % (decision Q9).
- New accounts start with the save mode `compressed` (`app_user.image_save_mode` default, decision Q8). Each user's
  last choice stays theirs.
- "Always compress images" changes nothing stored; while it is on, content stores every image compressed and the
  popups have no switch. After it is turned off, each user's last choice is back (CORE-IMG-16).

## Endpoints

| Endpoint | Who | Answer |
| --- | --- | --- |
| `GET /api/v1/users/me/image-settings` | Any signed-in user | `{maxSide, quality, alwaysCompress}` |
| `PUT /api/v1/users/me/image-settings {maxSide, quality}` | Any signed-in user | The settings as they are now. |
| `GET /api/v1/admin/image-settings` | Admins (`/api/v1/admin/**`) | `{defaultMaxSide, defaultQuality, alwaysCompress}` |
| `PUT /api/v1/admin/image-settings {defaultMaxSide, defaultQuality, alwaysCompress}` | Admins | The settings as they are now. |

The use case checks the admin role again (`AdminRequiredException`). users-api `UsersFacade.imageSaveSettings(id)`
gives content the last choice, size, quality and the switch in one call (`ImageSaveSettings`).

## How it is built

`domain/ImageSettings.kt` (`ImageSettings`, `ServerImageSettings`, `UserImageSettings`, the exception),
`application/usecase/ImageSettingsUseCase`, `application/port/ImageSettingsRepository`
(`adapter/outbound/persistence/JooqImageSettingsRepository`), `adapter/inbound/rest/ProfileController`
(the user's own) and `ServerSettingsController` (admins), `UsersFacadeAdapter.imageSaveSettings`.

Tests: unit `ImageSettingsTest`; component `ImageSettingsComponentTest` (choices, refused values, admins only, the
default for new accounts, the switch for everyone); integration `app/…/CompressionIntegrationTest`.
