# platform:testing

[Back to documentation index](../../../docs/index.md)

Shared test infrastructure for the `componentTest` and `integrationTest` suites. The test strategy is in
[test-levels.md](test-levels.md).

| Class | Purpose |
| --- | --- |
| `@ComponentTest` | Meta-annotation: `@SpringBootTest` of one module, MockMvc, profile `test`, PostgreSQL in Docker, component-test security, `magnest.installation-type=home`. |
| `PostgresTestcontainerConfiguration` | `postgres:18-alpine` container connected through `@ServiceConnection`. One container per cached Spring context. |
| `ComponentTestSecurityConfiguration` | Same contract as the real security (auth-impl): `PublicEndpoint` beans are open (cookieless ones without a CSRF token), everything else needs a user (401 otherwise); Spring Security's password check refused, no generated user. Use `@WithMockUser` for protected endpoints. App tokens (`AppTokenEndpoint`) are not checked here: auth's `AppTokenComponentTest` and the `:app` integration tests cover them. |

| `application-test.yml` | Profile `test`: data and media folders under `${java.io.tmpdir}/magnest-component-test/`, so modules that create files on start (secret key, media folder) work in component tests. |

Docker must be running for component and integration tests.

## Testing behind the real security

`ComponentTestSecurityConfiguration` uses the same CSRF setup as production (`csrf.spa()`). For POST, PUT, PATCH
and DELETE, either do a GET first and send the `XSRF-TOKEN` cookie back as cookie and `X-XSRF-TOKEN` header, or
use spring-security-test's `csrf()`, but never in a module whose tests also check the CSRF cookie: `csrf()`
replaces the token repository in the cached Spring context for all later tests.

A context that tests its own security chain (auth) declares its own annotation without
`ComponentTestSecurityConfiguration`, e.g. `@AuthComponentTest` in `auth-impl`.
