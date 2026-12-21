# platform:web

[Back to documentation index](../../../docs/index.md)

Shared Spring infrastructure for all `-impl` modules, registered as a Spring Boot auto-configuration
(`MagnestWebAutoConfiguration`, listed in `META-INF/spring/...AutoConfiguration.imports`). Because it is an
auto-configuration, it is active in component tests too, without importing anything.

| Bean | Purpose |
| --- | --- |
| `ProblemDetailsAdvice` | Turns `MagnestException`s into RFC 9457 problem details with the `code` property (see the `Problem` schema in `api-spec/src/main/openapi/common/problem.yaml`). Extends Spring's `ResponseEntityExceptionHandler`, so Spring's own errors (missing body field, wrong method, ...) get `type` and the code `request.http-<status>` too. `BadRequestException` → 400. A 429 (`TooManyAttemptsException`), and a 409 (`ConflictException`) with a `retryAfter`, add the `Retry-After` header and `retryAfterSeconds`, rounded up. `ServerFaultException` → 500 with its code. |
| `TrustedProxyFilter` | First filter of every request. Believes `X-Forwarded-Proto` and `X-Forwarded-For` only from the addresses in `magnest.trusted-proxies` (`MAGNEST_TRUSTED_PROXIES`, CIDR list, empty by default); then `request.isSecure` and `request.remoteAddr` describe the real client. See [HTTPS and reverse proxies](../../../modules/setup/docs/https.md). |
| `apiEnumParameters` (`ApiEnumConverterFactory`) | Query and path parameters of enum type are read by their API value (`?status=deleted`), as JSON is: generated enums keep it in a `@JsonValue` getter. Enums without one are read by name. An unknown value answers 400 (`request.http-400`). |
| `Clock` | `Clock.systemUTC()`, unless a test or module provides another. Inject `Clock`; never call `Instant.now()` in domain or application code. |
