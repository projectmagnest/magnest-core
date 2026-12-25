---
name: be-testing
description: How to write and run backend tests in magnest-core - unit (no Spring, fakes), component (@ComponentTest, one module, MockMvc, PostgreSQL in Testcontainers), integration (full app over HTTP with OpenAPI contract validation), architecture (ArchUnit) and the Kover coverage gate, with naming and story-id tagging. Use when adding or changing Kotlin code, when a test fails, or when asked about test coverage.
---

# Backend testing

Strategy and table of levels: `platform/testing/docs/test-levels.md`. Test infrastructure:
`platform/testing/docs/index.md`. Docker must run for component and integration tests; the backup tests also need the `docker` command line (they use `docker exec`).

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
- Time: `Clock.fixed(Instant.parse("..."), ZoneOffset.UTC)` or the users fakes' `MutableClock` to step across a
  limit (`RESTORE_PERIOD` minus and plus a second). Ids: pass a generator lambda. Component tests use the real clock:
  move a stored time instead (`UPDATE … SET deleted_at = now() - 31 days`), then run the job or use case.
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
- App tokens: `ComponentTestSecurityConfiguration` (other modules) does not check them; test what a token may call
  in auth's `AppTokenComponentTest` (test endpoints in `AppTokenTestEndpoints`: one per scope, one undeclared, one
  under `/api/v1/admin`; `AndroidAppTokenComponentTest` for the Android client) and the whole journey in `:app`
  `BrowserExtensionIntegrationTest` (an extension-like `RestClient`: no cookies, `Authorization: Bearer`,
  `Origin: chrome-extension://…`, asserts no `Set-Cookie`) and `AndroidAppIntegrationTest` (the Android app's
  journey; one member's token against another member's content, which must answer 404 and stay unchanged; and the
  guard that the spec's "Apps: token permission" lines equal the declared `AppTokenEndpoint` beans).
- Several `Set-Cookie` headers: `header { string(...) }` checks only the first; read
  `response.getHeaders("Set-Cookie")` and assert with kotest.
- A module whose own security chain is under test (auth) uses its own annotation without the component-test
  security (`@AuthComponentTest`).
- Data and media folders point to the temp folder (`application-test.yml` in `platform:testing`).
- Other contexts are not on the classpath: provide fakes of their `-api` facades as `@TestConfiguration`
  beans (preferred) or `@MockkBean` (springmockk).
- The database is shared by tests in the same Spring context: create your own data with unique values and
  do not assume an empty table, or clean up what you create.
- A module whose component-test classpath needs another context's `-api` types (fakes, principals) adds them as
  `"componentTestImplementation"(project(":modules:<other>:<other>-api"))`: `implementation` dependencies of the
  module are not visible there (content's build file).
- Time-dependent behaviour (orders, 30 days in the trash): a `@Component` `TestClock : Clock` in the componentTest
  source set replaces the server's clock (`@ConditionalOnMissingBean`); move it forward in the test (content).
- A test that compares an order "by id" with equal times sorts the expected UUIDs as PostgreSQL does: by their hex
  text (`sortedByDescending { it.toString() }`), not with `UUID.compareTo` (signed).
- Images: storage's component tests use the real libvips with fixtures from `scripts/make-image-fixtures.py` (in
  `storage-impl/src/componentTest/resources/images/`; regenerate rather than edit). Other modules fake storage-api
  (content's `FakeStorage`: any bytes are an image, `GIF…` is animated, `reject:<REASON>` is refused; it also
  implements `FileRelease` and records `releaseRequests`). libvips must
  be installed for storage's tests and for every `:app` test (the server refuses to start without it).
- Behaviour that depends on the machine (free disk space) is tested with settings no machine meets
  (`@TestPropertySource(properties = ["magnest.storage.full-space=1000000TB"])`, one small class per setting, since
  each starts its own context) and with a rule in the domain tested by unit tests (`DiskThresholdsTest`). Fakes of
  other contexts expose the state to set (`FakeStorage.disk`); `signedInAs(user, admin = true)` for what admins see.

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
- Files: `ApiClient.upload(path, bytes)` sends a raw body like the web app; `Reply.bytes` holds binary answers. Make
  test images in the test (`BufferedImage` + `ImageIO`, PNG/JPEG); check WebP by its `RIFF` header (ImageIO cannot
  read it). Add new tables with users' data to `resetToFreshInstallation()` (content, storage done).
- Validate every new endpoint's responses with the OpenAPI validator (see `ServerInfoIntegrationTest`,
  `contractValidator.validateResponse(...)`; `report.messages shouldBe emptyList()`).

## Paged lists

The generic guarantees (no repeats or gaps, end detection, index use, strict cursors) are proven once in
`platform:persistence` `KeysetListingTest`. Per list, a component test walks the whole list over HTTP with a small
`limit` and several rows with equal sort values (assert the ids equal the expected order, no repeats, last
`nextCursor` null) and checks a foreign or broken cursor (400 `paging.cursor-invalid`) and a wrong `limit` (400
`paging.limit-invalid`). A list that is ordered by an expression also gets a query-plan look if it is expected to
grow large.

## Races and events

- A rule that must hold when two requests come at once (last admin, a link used once) gets a component test that
  runs both through the real use case and database at the same moment: `CyclicBarrier` + a 2-thread pool, both
  outcomes collected with `runCatching`, then the invariant checked; repeat it (users' `UsersComponentTest` races two
  admins 20 times). Prove the invariant, not which thread won.
- Shared test data helpers live next to the module's test helpers (users: `TestAccounts.kt` `DSLContext.insertUser`,
  unit fakes in `Fakes.kt`), not copied into each test class.
- Published events: `@RecordApplicationEvents` on the class and an `ApplicationEvents` test parameter
  (`events.stream(UserDisabled::class.java)`). The listener of another context gets its own component test that
  publishes the event in a transaction (`TransactionTemplate`) and checks the effect (auth's
  `UserEventsListenerComponentTest`).
- Component tests do not use the app's Jackson settings: optional fields come back as JSON `null`
  (`node["nextCursor"]?.takeUnless { it.isNull }`).
- MockMvc Kotlin DSL: pass a prepared request block by name (`mockMvc.put(url, dsl = setup)`); positionally it is
  taken as a URI variable and the request goes out without sign-in or CSRF (403).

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
