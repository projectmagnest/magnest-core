# app

[Back to documentation index](../../docs/index.md)

The runnable Magnest server. It wires all contexts, owns `application.yml`, packages the web app and builds
the Docker image. It holds no business logic.

| Path | Content |
| --- | --- |
| `MagnestApplication.kt` | `@SpringBootApplication(scanBasePackages = ["io.projectmagnest.core"])` |
| `web/WebAppConfiguration.kt` | Serves the web app from `classpath:/static`; unknown paths outside `/api` and `/actuator` return `index.html`, so the web app handles its own routes. |
| `src/main/resources/application.yml` | Configuration, see [configuration.md](configuration.md). |
| `src/test/.../ArchitectureTest.kt` | Architecture rule A12 over all contexts. |
| `src/integrationTest/` | Integration and contract tests over real HTTP. |

## Build

- `processResources` copies the production bundle of `:web` (`webDist` configuration) to `static/`.
- `bootJar` produces `build/libs/magnest.jar`.
- `dockerImage` builds `projectmagnest/magnest:dev` with `docker/Dockerfile`. See [docker](../../docker/docs/index.md).

## Running locally

```bash
docker compose -f docker/compose.yaml up -d postgres   # or any PostgreSQL 18
MAGNEST_INSTALLATION_TYPE=home ./gradlew :app:bootRun
```

The compose database has no published port; for `bootRun` against it, temporarily add `ports: ["5432:5432"]`
to the `postgres` service or run a separate container (`docker run -p 5432:5432 -e POSTGRES_USER=magnest
-e POSTGRES_PASSWORD=magnest -e POSTGRES_DB=magnest postgres:18-alpine`).
For web development run `pnpm dev` in `web/` as well (see [web](../../web/docs/index.md)).
