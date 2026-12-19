# platform:testing

[Back to documentation index](../../../docs/index.md)

Shared test infrastructure for the `componentTest` and `integrationTest` suites. The test strategy is in
[test-levels.md](test-levels.md).

| Class | Purpose |
| --- | --- |
| `@ComponentTest` | Meta-annotation: `@SpringBootTest` of one module, MockMvc, profile `test`, PostgreSQL in Docker, component-test security, `magnest.installation-type=home`. |
| `PostgresTestcontainerConfiguration` | `postgres:18-alpine` container connected through `@ServiceConnection`. One container per cached Spring context. |
| `ComponentTestSecurityConfiguration` | Same contract as the real security (auth-impl): `PublicEndpoint` beans are open, everything else needs a user (401 otherwise). Use `@WithMockUser` for protected endpoints. |

Docker must be running for component and integration tests.
