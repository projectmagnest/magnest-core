# api-spec

[Back to documentation index](../../docs/index.md)

The HTTP API contract, written first (API-first). Code is generated from it; it is never generated from code.

## Files

| Path | Content |
| --- | --- |
| `src/main/openapi/magnest-api.yaml` | Root: `info.version`, tags, and a `$ref` per path into the context files. |
| `src/main/openapi/<context>/<context>.yaml` | The context's paths and schemas. A valid OpenAPI document on its own. |
| `src/main/openapi/common/problem.yaml` | The shared `Problem` schema and response. |
| `baseline/magnest-api.yaml` | The description of the last release, for the compatibility check. |

## What the build does

| Task | Result |
| --- | --- |
| `generateOpenApi<Context>` | Kotlin Spring interfaces and DTOs in `io.projectmagnest.core.openapi.<context>.{api,model}` (openapi-generator `kotlin-spring`, Spring Boot 4, Jackson 3, interface only). |
| `generateApiVersion` | `io.projectmagnest.core.openapi.ApiVersion.CURRENT` from `info.version`. |
| `bundleOpenApi` | One self-contained file, `build/openapi/magnest-api.yaml`, published for other repositories (`openApiElements` configuration). |
| `checkOpenApiCompatibility` (part of `check`) | Fails on breaking changes against the baseline (the description of the last release); report in `build/reports/openapi/changes.md`. A new value of an enum in answers counts as an addition ([versioning](versioning.md)). |
| `updateOpenApiBaseline` | Release step: the current description becomes the baseline. |

The web app generates its TypeScript types from the same source (`web`: `pnpm generate`).

**Template override.** `src/main/openapi-templates/kotlin-spring/optionalDataType.mustache` replaces one generator
template: a binary request body (`application/octet-stream`, `type: string, format: binary`, used for image uploads)
becomes `org.springframework.core.io.InputStreamResource`, which Spring hands to the controller unread, so large
files stream to disk. The stock template makes it a `MultipartFile`, which cannot read a raw body. Everything else
is the stock template; binary responses stay `Resource`. Check the override when the generator version changes.

More: [API conventions](api-conventions.md), [versioning and compatibility](versioning.md).
