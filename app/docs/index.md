# app

[Back to documentation index](../../docs/index.md)

The runnable Magnest server. It wires all contexts, owns `application.yml`, packages the web app and builds
the Docker image. It holds no business logic.

| Path | Content |
| --- | --- |
| `MagnestApplication.kt` | `@SpringBootApplication(scanBasePackages = ["io.projectmagnest.core"])`; with `--magnest.command` it runs an [admin command](admin-command.md) instead of the server. |
| `command/` | `AdminCommandLine`, `AdminCommandRunner`, `ResetAdminCommand`: see [admin command](admin-command.md). |
| `SchedulingConfiguration.kt` | Switches on the contexts' daily jobs (not in command mode). |
| `web/WebAppConfiguration.kt` | Serves the web app from `classpath:/static`; unknown paths outside `/api` and `/actuator` return `index.html`, so the web app handles its own routes. |
| `src/main/resources/application.yml` | Configuration, see [configuration.md](configuration.md). |
| `src/test/.../ArchitectureTest.kt` | Architecture rule A12 over all contexts. |
| `src/main/resources/application-local*.yml` | Profiles for running on a developer machine, see [running-locally.md](running-locally.md). |
| `src/integrationTest/` | Integration and contract tests over real HTTP. `ApiClient.kt`: HTTP client that keeps cookies and sends the CSRF header, contract check, database reset. `Totp.kt`: authenticator codes for tests. |

## Build

- `processResources` copies the production bundle of `:web` (`webDist` configuration) to `static/`.
- `bootJar` produces `build/libs/magnest.jar`.
- `dockerImage` builds `projectmagnest/magnest:dev` with `docker/Dockerfile`. See [docker](../../docker/docs/index.md).

## Running locally

See [running locally](running-locally.md): PostgreSQL from `docker/compose.dev.yaml`, profiles `local` and
`local-https`, Gradle tasks and IntelliJ run configurations.
