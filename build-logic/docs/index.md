# build-logic

[Back to documentation index](../../docs/index.md)

Gradle convention plugins (an included build). Module build files only apply a plugin and list extra
dependencies. Versions live in `gradle/libs.versions.toml`.

## Plugins

| Plugin | Applied by | Does |
| --- | --- | --- |
| `magnest.kotlin-conventions` | every Kotlin module | JDK 25 toolchain (downloaded if missing), Kotlin with warnings as errors, Spring Boot BOM, Spotless (ktlint), detekt, Kover, JUnit 5 + Kotest assertions + MockK, passes class dirs to architecture tests. |
| `magnest.module-api` | `<context>-api` | `java-library`, depends on `:platform:common`; fails the build on any other project dependency except `-api` modules. |
| `magnest.module-impl` | `<context>-impl` | Spring, jOOQ, Flyway, PostgreSQL; `componentTest` suite; jOOQ code generation; Kover gate (80% lines of `domain` + `application`); fails the build on a dependency on another `-impl`. |
| `magnest.spring-library` | `platform:web`, `platform:testing` | Kotlin + Spring plugin + `java-library`. |
| `magnest.spring-app` | `:app` | Spring Boot plugin, build info, `integrationTest` suite (with the bundled OpenAPI description). |

## Running docker from tasks (`Docker.kt`)

Tasks that run `docker` (`:app:dockerImage`, `:app:local*`, `:web:e2e*`) use `dockerExecutable()` and set
`PATH` to `dockerSearchPath()`. An IDE started from the macOS Dock gives Gradle a minimal PATH without
`/usr/local/bin`, so a plain `"docker"` fails there with "A problem occurred starting process 'command
'docker''". The helper looks on the PATH, then in the folders of Docker Desktop, Homebrew, OrbStack and Rancher
Desktop. Use both for any new task that runs docker; use the JDK's own tools by absolute path
(`System.getProperty("java.home")`) for the same reason.

## jOOQ code generation (`generateJooq`)

`JooqCodegenTask` starts `postgres:18-alpine` with Testcontainers, applies the module's migrations from
`src/main/resources/db/migration/<context>/` with Flyway and generates Kotlin classes for schema `<context>`
into `build/generated/jooq` (package `io.projectmagnest.core.<context>.adapter.outbound.persistence.jooq`).
It runs only when migrations change (cacheable) and is skipped for modules without migrations.
**Docker must be running.**

## Quality gates (`./gradlew check`)

Spotless (ktlint), detekt (`config/detekt/detekt.yml`), unit and architecture tests, component tests,
integration tests, Kover verification, OpenAPI compatibility, and for `:web` ESLint, Prettier, TypeScript and
Vitest. `.editorconfig` holds the shared formatting settings (max line length 120).

OpenAPI compatibility is `OpenApiCompatibilityTask` (openapi-diff against `api-spec/baseline/magnest-api.yaml`, the
last release's description). openapi-diff's rule `incompatible.response.enum.increased` is turned off: clients must
ignore unknown enum values ([versioning](../../api-spec/docs/versioning.md)), so a new value in an answer is an
addition. Every other rule applies.

| Command | Use |
| --- | --- |
| `./gradlew spotlessApply` | Format all Kotlin code. |
| `./gradlew check` | Everything except E2E. |
| `./gradlew :web:e2eTest` | Playwright against the Docker image. |
| `./gradlew printModules` | List all modules. |
| `./gradlew test --tests '*ArchitectureTest'` | Only the architecture rules, all modules. |
| `python3 scripts/check-doc-links.py` | Every relative Markdown link resolves. |

The `code-quality` skill runs the quality checks plus a review of the change; the `final-gate` skill adds the
full test suite and is the definition of done (`.claude/skills/`).

## Known issue: `clean` and Spotless in one build

`./gradlew clean check` (clean in the same parallel invocation) makes Spotless's ktlint step fail with
`InvocationTargetException` on random files; the saved lint in `<module>/build/spotless-lints/` shows
`NoClassDefFoundError`/`ClassNotFoundException` for Kotlin standard library classes. Neither a single module's
`clean` nor running Spotless tasks one at a time triggers or fixes it. Run `./gradlew clean` and
`./gradlew check` as two commands. Re-test when upgrading Spotless or Gradle, and remove this note once fixed.

## Version notes

- detekt 2.0 (alpha): detekt 1.x cannot read Kotlin 2.4 code.
- Kotlin, jOOQ and Flyway versions are kept equal to the ones the Spring Boot BOM manages.
- Gradle's configuration cache is on: task actions must not capture script objects (use providers and
  task classes, as `ArchUnitClassesArgument` and the web module do).
