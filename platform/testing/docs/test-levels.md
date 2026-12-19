# Test levels

[Back to platform:testing](index.md)

Every behaviour is tested at the lowest level that can prove it. The `be-testing` and `ui-testing` skills
describe how to write each kind.

| Level | Source set / location | What runs | Tools | Command |
| --- | --- | --- | --- | --- |
| Unit | `<module>/src/test/kotlin` | Domain and use cases, no Spring. Ports are replaced by hand-written fakes. | JUnit 5, Kotest assertions, MockK (only when a fake is impractical) | `./gradlew test` |
| Architecture | `<module>/src/test/kotlin/.../ArchitectureTest.kt` | ArchUnit rules A1 to A12 | ArchUnit | `./gradlew test` |
| Component | `<context>-impl/src/componentTest/kotlin` | One module's Spring context: REST through MockMvc, jOOQ against real PostgreSQL. Other contexts are faked. | `@ComponentTest`, Testcontainers, springmockk | `./gradlew componentTest` |
| Integration | `app/src/integrationTest/kotlin` | The whole server over real HTTP, PostgreSQL in Docker. Story-level acceptance criteria. | `@SpringBootTest(RANDOM_PORT)`, RestClient | `./gradlew integrationTest` |
| Contract | inside integration tests | Responses validated against the bundled OpenAPI description | swagger-request-validator | `./gradlew integrationTest` |
| API compatibility | `:api-spec` | Bundled description vs. `api-spec/baseline/magnest-api.yaml` | openapi-diff | `./gradlew :api-spec:checkOpenApiCompatibility` |
| Web unit/component | `web/src/**/*.test.tsx` | Components and hooks with a fake server | Vitest, Testing Library, MSW | `./gradlew :web:webTest` |
| E2E | `web/e2e/*.spec.ts` | Browser against the Docker image | Playwright (desktop and phone) | `./gradlew :web:e2eTest` |

`./gradlew check` runs everything except E2E. Before a feature or pull request is done, the `final-gate` skill
runs the whole suite from a clean build, E2E included (`.claude/skills/final-gate/SKILL.md`).

## Conventions

- Test names are sentences in backticks: ``fun `refuses a missing installation type`()``.
- Structure with `// given`, `// when`, `// then` comments when a test has more than one step.
- Tag tests that prove a PRD story with its id: `@Tag("CORE-START-2")`. Playwright titles start with the id:
  `test('CORE-START-1: ...')`. This makes `grep -r CORE-START-2` find the proof of a story.
- Prefer fakes (an in-memory implementation of the port) over mocks. Use MockK for things that are hard to
  fake, and `@MockkBean` in component tests for another context's facade only when a fake bean is impractical.
- Never use `Instant.now()` in tests of time-dependent code; use `Clock.fixed(...)`.
- Coverage gate: Kover requires 80% line coverage of `domain` and `application` packages per `-impl` module
  (`./gradlew koverVerify`, part of `check`). Adapters are covered by component tests but not gated.
