# API conventions

[Back to api-spec](index.md)

## Adding an endpoint

1. Add the path and schemas to `src/main/openapi/<context>/<context>.yaml` (create the folder for a new context;
   the build picks it up). Reference shared schemas with `../common/problem.yaml#/...`.
2. Add the path to `magnest-api.yaml` with a `$ref` (escape `/` as `~1`).
3. `./gradlew :api-spec:compileKotlin` generates `<Tag>Api` in `io.projectmagnest.core.openapi.<context>.api`.
4. Implement it in the context's `adapter/inbound/rest/<Thing>Controller` (`@RestController`, `: <Tag>Api`).
5. If anyone may call it without signing in, declare a `PublicEndpoint` bean in the context's `config`.

## Rules

- OpenAPI 3.0.3. Paths start with `/api/v1/`. Plural nouns for collections: `/api/v1/collections/{id}`.
- `operationId` in camelCase (`getServerInfo`); it becomes the Kotlin method name.
- `tags`: exactly one per operation; it becomes the interface name (`server` → `ServerApi`). A tag belongs to one context.
- JSON property names in camelCase. Enums in lowercase (`home`, `public`).
- Times are `string`, `format: date-time`, always UTC. Ids are `string`, `format: uuid`.
- Every operation has a `default` response pointing to `common/problem.yaml#/components/responses/Problem`.
  Errors are RFC 9457 problem details with a stable `code` (see `platform/common/docs/index.md`).
- Public operations say `security: []` and explain why in `description`.
- Describe every property; descriptions end up in the clients of other repositories.
- Lists that can grow are paginated (decided with the first list endpoint; document it here).
