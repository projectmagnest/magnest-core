# app

[Back to documentation index](../../docs/index.md)

The runnable Magnest server. It wires all contexts, owns `application.yml`, packages the web app and builds
the Docker image. It holds no business logic.

| Path | Content |
| --- | --- |
| `MagnestApplication.kt` | `@SpringBootApplication(scanBasePackages = ["io.projectmagnest.core"])`; with `--magnest.command` it runs an [admin command](admin-command.md) instead of the server. |
| `command/` | `AdminCommandLine`, `AdminCommandRunner`, `ResetAdminCommand`, `CopyBeforeUpdateCommand`: see [admin command](admin-command.md). |
| `database/` | How the database is updated on start: all or nothing, older versions refuse a newer database, a requested copy is restored first. See [database updates](database-updates.md). |
| `SchedulingConfiguration.kt` | Switches on the contexts' daily jobs (not in command mode). |
| `web/WebAppConfiguration.kt` | Serves the web app from `classpath:/static`; unknown paths outside `/api` and `/actuator` without a file extension return `index.html`, so the web app handles its own routes; missing files answer 404. See [serving the web app](web-app.md). |
| `src/main/resources/application.yml` | Configuration, see [configuration.md](configuration.md). |
| `src/test/.../ArchitectureTest.kt` | Architecture rule A12 over all contexts. |
| `src/main/resources/application-local*.yml` | Profiles for running on a developer machine, see [running-locally.md](running-locally.md). |
| `src/integrationTest/` | Integration and contract tests over real HTTP. `ApiClient.kt`: HTTP client that keeps cookies and sends the CSRF header, contract check, database reset. `Totp.kt`: authenticator codes for tests. |

## Build

- `processResources` copies the production bundle of `:web` (`webDist` configuration) to `static/`.
- `bootJar` produces `build/libs/magnest.jar`.
- The version is `dev` unless the build gets `-Pmagnest.version=0.1.0-alpha.1` (only the Release workflow does). It
  goes into `build-info.properties`, which the server reports as `serverVersion`. See
  [releasing](../../docker/docs/releasing.md).
- `dockerImage` builds `ghcr.io/projectmagnest/magnest:<version>` with `docker/Dockerfile` for this machine;
  `dockerImageMultiArch` checks the build for `linux/amd64` and `linux/arm64`. See [docker](../../docker/docs/index.md).
- `releaseFiles` writes the files of a release (`compose.yaml`, `default.env.example` from `docker/.env.example` with the version, `magnest-api.yaml`)
  to `build/release/`.

## Running locally

To act as the Android app against a real server, see [the Android app's flow](android-app-flow.md).

See [running locally](running-locally.md): PostgreSQL from `docker/compose.dev.yaml`, profiles `local` and
`local-https`, Gradle tasks and IntelliJ run configurations.
