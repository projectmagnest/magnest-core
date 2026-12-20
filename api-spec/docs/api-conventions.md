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
- JSON property names in camelCase. Enums in lowercase (`home`, `public`), also in query parameters
  (`?status=deleted`; the server reads them by that value, see `platform/web`).
- Times are `string`, `format: date-time`, always UTC. Ids are `string`, `format: uuid`.
- Every operation has a `default` response pointing to `common/problem.yaml#/components/responses/Problem`.
  Errors are RFC 9457 problem details with a stable `code` (see `platform/common/docs/index.md`).
  Spring's own errors (malformed request, missing field) use the code `request.http-<status>`, e.g.
  `request.http-400`. A 429 also has the `Retry-After` header and `retryAfterSeconds`.
- Public operations say `security: []` and explain why in `description`.
- Signed-in calls from the web app use the `magnest_session` cookie. State-changing calls (POST, PUT, PATCH,
  DELETE) also need the `X-XSRF-TOKEN` header with the value of the `XSRF-TOKEN` cookie, public ones included
  (see [web session](../../modules/auth/docs/web-session.md#csrf)). A 201 that signs someone in sets the cookie
  with `Set-Cookie`.
- Describe every property; descriptions end up in the clients of other repositories.
- Lists that can grow are loaded in parts: see [paged lists](#paged-lists).
- A file upload is one request per file with the file as the raw body (`application/octet-stream`,
  `type: string, format: binary`), metadata in query parameters; no multipart. The controller gets an
  `InputStreamResource` and streams it (see [template override](index.md#what-the-build-does)).
- A file download returns `Resource`; previews and stored files that never change are sent with
  `Cache-Control: private, max-age=31536000, immutable`.

## Paged lists

PRD `architecture/backend.md` ("Loading long lists"): about 50 items at a time, each request continues after the
last item received, no page numbers. Implementation and guarantees:
[paging](../../platform/persistence/docs/paging.md).

- Request: `GET …?limit=&after=&<filters>`, with `$ref: '../common/paging.yaml#/components/parameters/PageLimit'`
  and `…/PageAfter`. `limit` 1–100, default 50. No range or length constraints in the schema: the server answers wrong values
  with its own codes, `paging.limit-invalid` and `paging.cursor-invalid` (400), not with `request.http-400`.
- Response: an object named `<Thing>Page` with exactly `items` (array, required) and `nextCursor`
  (`$ref: '../common/paging.yaml#/components/schemas/NextCursor'`, not required: the server leaves `null` fields
  out, so it is absent on the last page).
- Forward only: no page numbers, no previous page, no total in the page. A list that needs numbers (tab badges)
  gets its own small count operation.
- The order is fixed per list and documented in the operation's description, always ending with the id, so it is
  total. A different order is a different list (another value of a `sort` parameter), never a client-side sort.
- Clients send the cursor back unchanged, with the same filters. On `paging.cursor-invalid` they load the list from
  the start. An item can repeat only when its sort value changed while scrolling: clients drop repeats by id.
