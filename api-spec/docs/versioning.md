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
- Clients must ignore unknown properties and unknown enum values.

## Release steps

1. Raise `info.version` if the API changed.
2. Run `./gradlew :api-spec:updateOpenApiBaseline` and commit the new baseline with the release.
3. Publish `api-spec/build/openapi/magnest-api.yaml` with the release; other repositories generate clients from it.
