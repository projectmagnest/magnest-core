# platform:web

[Back to documentation index](../../../docs/index.md)

Shared Spring infrastructure for all `-impl` modules, registered as a Spring Boot auto-configuration
(`MagnestWebAutoConfiguration`, listed in `META-INF/spring/...AutoConfiguration.imports`). Because it is an
auto-configuration, it is active in component tests too, without importing anything.

| Bean | Purpose |
| --- | --- |
| `ProblemDetailsAdvice` | Turns `MagnestException`s into RFC 9457 problem details with the `code` property (see the `Problem` schema in `api-spec/src/main/openapi/common/problem.yaml`). |
| `Clock` | `Clock.systemUTC()`, unless a test or module provides another. Inject `Clock`; never call `Instant.now()` in domain or application code. |
