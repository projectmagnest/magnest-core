---
name: be-testing
description: How to write and run backend tests in magnest-core - unit (no Spring, fakes), component (@ComponentTest, one module, MockMvc, PostgreSQL in Testcontainers), integration (full app over HTTP with OpenAPI contract validation), architecture (ArchUnit) and the Kover coverage gate, with naming and story-id tagging. Use when adding or changing Kotlin code, when a test fails, or when asked about test coverage.
---

# Backend testing

Strategy and table of levels: `platform/testing/docs/test-levels.md`. Test infrastructure:
`platform/testing/docs/index.md`. Docker must run for component and integration tests.

## Choose the level

| What you test | Level | Where |
| --- | --- | --- |
| A domain rule, a value object, a use case | Unit | `<context>-impl/src/test/kotlin/<same package>` |
| A controller (status, JSON, security), a jOOQ repository, a migration, Spring wiring of one context | Component | `<context>-impl/src/componentTest/kotlin/<same package>` |
| A story across contexts, startup behaviour, the HTTP contract | Integration | `app/src/integrationTest/kotlin/io/projectmagnest/core/app` |
| Layering, dependencies, naming | Architecture | already present: `ArchitectureTest` per module |

Test each acceptance criterion at the lowest level that can prove it; add one integration test per story for
the happy path across contexts.

## Unit tests

- JUnit 5 + Kotest assertions (`shouldBe`, `shouldThrow<...>`), no Spring.
- Replace ports with hand-written fakes (`private class InMemoryXRepository : XRepository`), see
  `RecordFirstStartUseCaseTest`. Use MockK only when a fake is impractical; never mock domain classes.
- Time: `Clock.fixed(Instant.parse("..."), ZoneOffset.UTC)`. Ids: pass a generator lambda.
- `@ParameterizedTest` for value lists (`InstallationSettingsTest`).

## Component tests

- Annotate with `@ComponentTest`. The module needs one
  `src/componentTest/kotlin/io/projectmagnest/core/<context>/<Context>ComponentTestApplication.kt` with
  `@SpringBootApplication` (copy from setup).
- Constructor injection: `class XComponentTest(@Autowired private val mockMvc: MockMvc)`.
- HTTP via MockMvc Kotlin DSL (`mockMvc.get("/api/v1/...").andExpect { status { isOk() } ... }`). Protected
  endpoints: `@WithMockUser`. Public ones must be declared as `PublicEndpoint` beans, otherwise expect 401.
- POST/PUT/PATCH/DELETE need CSRF (403 otherwise). Prefer the real flow: GET once, send the `XSRF-TOKEN` cookie
  back as cookie and `X-XSRF-TOKEN` header. spring-security-test's `csrf()` works too, but it replaces the token
  repository in the cached context, so never use it in a module that also tests the CSRF cookie (auth). In auth,
  `AuthTestClient` (componentTest root) is such a browser: it keeps cookies, does the CSRF flow and has `appCode()`
  for TOTP codes.
- Several `Set-Cookie` headers: `header { string(...) }` checks only the first; read
  `response.getHeaders("Set-Cookie")` and assert with kotest.
- A module whose own security chain is under test (auth) uses its own annotation without the component-test
  security (`@AuthComponentTest`).
- Data and media folders point to the temp folder (`application-test.yml` in `platform:testing`).
- Other contexts are not on the classpath: provide fakes of their `-api` facades as `@TestConfiguration`
  beans (preferred) or `@MockkBean` (springmockk).
- The database is shared by tests in the same Spring context: create your own data with unique values and
  do not assume an empty table, or clean up what you create.

## Integration tests

- `@SpringBootTest(webEnvironment = RANDOM_PORT, properties = ["magnest.installation-type=..."])` +
  `@Import(PostgresTestcontainerConfiguration::class)`; call with `ApiClient` (`app/src/integrationTest/.../ApiClient.kt`:
  keeps cookies, sends the CSRF header, `Reply.shouldMatchContract`) on `@LocalServerPort`.
- The whole app shares one database per Spring context: start tests that need a fresh installation with
  `dataSource.resetToFreshInstallation()` (add every new table that holds users' data to it).
- Integration tests see only the `-api` modules at compile time (the `-impl` modules are runtime only): compute
  what you need yourself (`totpCode()` in `Totp.kt`).
- Start order: a check that must run before the database is proven with a bean registered first by an
  initializer that opens a connection (`StartupIntegrationTest`).
- Admin commands: call the command bean with a `PrintStream` to check output and exit code, and start command mode
  once with `AdminCommandLine.start(args)` plus the Testcontainers database settings to check that no web server and
  no jobs run (`AdminCommandIntegrationTest`).
- A use case of auth that calls a users facade gets `FakeAccountRecoveryFacade`-style fakes in both unit tests and
  component tests (the users context is not on auth's component-test classpath).
- Two requests at the same moment: run them on two threads with a `CountDownLatch` and assert the set of
  statuses (`FirstStartIntegrationTest`).
- A restart: start a second application with `SpringApplicationBuilder(...).run("--prop=value", ...)` (command line
  args; default properties lose against `application.yml`) on the same database and data folder.
- Log output (e.g. the setup code): `@ExtendWith(OutputCaptureExtension::class)` and `CapturedOutput`.
- Validate every new endpoint's responses with the OpenAPI validator (see `ServerInfoIntegrationTest`,
  `contractValidator.validateResponse(...)`; `report.messages shouldBe emptyList()`).

## Conventions (all levels)

- Names: ``fun `refuses a missing installation type`()`` — a sentence about behaviour.
- `// given` / `// when` / `// then` comments when there is more than one step.
- `@Tag("CORE-XXX-N")` on tests (class or method) that prove a PRD story's acceptance criteria.
- One behaviour per test; assertions on results, not on interactions, unless the interaction is the behaviour.

## Run

```bash
./gradlew :modules:<ctx>:<ctx>-impl:test            # unit + architecture
./gradlew :modules:<ctx>:<ctx>-impl:componentTest
./gradlew :app:integrationTest
./gradlew check                                      # everything + Kover gate (80% domain/application)
```

Reports: `<module>/build/reports/tests/<suite>/index.html`, failures in `build/test-results/<suite>/*.xml`.
Coverage: `./gradlew :modules:<ctx>:<ctx>-impl:koverHtmlReport`.

Never delete or weaken a failing test to make the build pass; fix the code or ask the user.

## Keep in sync

When test infrastructure or conventions change, update `platform/testing/docs/*.md` and this skill together.
