# Versioning and compatibility

[Back to api-spec](index.md)

From the PRD ([backend: API compatibility](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backend.md#api-compatibility)):
home servers, apps and extensions are updated at different times, so different versions must keep working together.

## Rules

- **Add, never change or remove.** New fields, endpoints and enum values are added; existing ones keep their
  meaning. The build enforces this with `checkOpenApiCompatibility` against `baseline/magnest-api.yaml`.
- `info.version` in `magnest-api.yaml` follows semantic versioning: minor for additions, major only for the
  rare breaking change. The server reports it in `GET /api/v1/server/info` (`apiVersion`).
- Clients check `apiVersion` when they connect. A version difference never blocks the user: if the server is too
  old for a feature, only that feature is unavailable, with a short explanation.
- A breaking change needs a new path version (`/api/v2/...`) next to the old one, and a clear message in the
  apps ("Please update your server"). Queued saves are never lost.
- Clients must ignore unknown properties and unknown enum values. This is why `checkOpenApiCompatibility` accepts
  a new value of an enum that appears in answers (openapi-diff's `incompatible.response.enum.increased` is turned
  off in `build-logic` `OpenApiCompatibilityTask`); every other openapi-diff rule applies.

## What each version added

Clients decide by `apiVersion` which features they can offer (compare as semantic versions).

| Version | Added |
| --- | --- |
| 1.0.0 | First published API. |
| 1.1.0 | Apps and browser extensions: connecting with a code and PKCE, app tokens (`/api/v1/auth/connect/check`, `/connect`, `/token`), `Device.kind` and `appName`; server info `setupOpen`, `httpsRequired`, `identity`, and `POST /api/v1/server/identity-proof`; uploads with `sourceUrl`, `screenshot` and `Idempotency-Key`; `ItemDetail.screenshot`; `GET /api/v1/collection-names`. |
| 1.2.0 | Compression: `GET, PUT /api/v1/users/me/image-settings`, `GET, PUT /api/v1/admin/image-settings`, `GET /api/v1/images/save-options` (also for app tokens), `ImageUploadResult.storedAs`, `ItemDetail.storage`, `PUT /api/v1/items/{id}/keep-original`, `POST /api/v1/items/{id}/compression`, `POST /api/v1/items/compression-estimate`, `/api/v1/compression-runs`. Compressed images follow the user's size and quality instead of a fixed 2560 px. |
| 1.3.0 | Updating from the web app (CORE-UPD): `GET /api/v1/admin/updates`, `PUT …/settings`, `POST …/checks`, `POST …/dismissals`, `POST …/runs`, and `GET /api/v1/updates/state` for every signed-in user. While the copy before an update is made, changes are answered with 503 `updates.update-in-progress`. |
| 1.4.0 | The Android app (CORE-AUTH-13): client `magnest-android` on platform `android`, the permissions `library:read` and `library:write` (new `AppScope` values), and with them the library, collections, item view, files, previews, downloads, compression and trash endpoints for app tokens (each operation's description names its permission). Uploads with `screenshotApp`, `ItemDetail.screenshotApp`; `ItemDetail.position` and `count` with `in`. |
| 1.5.0 | Sections (CORE-SEC): `/api/v1/collections/{id}/sections` (list, create), `…/sections/{sectionId}` (get, rename, delete), `…/restore`, `…/items`, `POST /api/v1/collections/{id}/item-sections`; `listCollectionItems?outsideSections=true`; uploads with `sectionId`; `GridContext` `section` and `outside-sections` with `sectionId`; `Collection.sectionCount`, `imagesOutsideSections`; `CollectionRef.section`; `CollectionAddition.sectionId`. The sections list is open for `collections:read` and `library:read`, the rest for `library:read` / `library:write`. Hidden collections (CORE-HID): `PUT`/`DELETE /api/v1/collections/{id}/hidden`, `GET …/trash-check`, `withImages` on `trashCollection` and `restoreCollection`; `Collection.hidden`, `CollectionName.hidden`, `TrashedCollection.hidden`, `imagesTrashedWithIt`, `DuplicateOf.collectionId`; the library and its count leave hidden images out. Open for `library:read` / `library:write` (MOB-LIB-15). |

Add a row whenever `info.version` changes.

## Release steps

1. Raise `info.version` if the API changed.
2. Run `./gradlew :api-spec:updateOpenApiBaseline` and commit the new baseline with the release.
3. Publish `api-spec/build/openapi/magnest-api.yaml` with the release; other repositories generate clients from it.
