# magnest-core

The Magnest server and web app. Magnest is a self-hosted system for collecting, organizing and sharing media
([product documentation](https://github.com/projectmagnest/magnest-prd)).

- Documentation: [docs/index.md](docs/index.md)
- Architecture: [docs/architecture-overview.md](docs/architecture-overview.md)

## Requirements

- JDK 17 or newer to start Gradle (the build downloads JDK 25, Node and pnpm itself)
- Docker, running (database for tests and jOOQ code generation)

## Commands

```bash
./gradlew check            # format, static analysis, all tests except E2E
./gradlew :web:e2eTest     # Playwright against the Docker image
./gradlew :app:dockerImage # Docker image ghcr.io/projectmagnest/magnest:dev
./gradlew spotlessApply    # format Kotlin code
```

Installing a published version: download `compose.yaml` and `default.env.example` from a
[release](https://github.com/projectmagnest/magnest-core/releases), see [docker](docker/docs/index.md#installing-a-release).
Making a release: [releasing](docker/docs/releasing.md).

Running the server: [running locally](app/docs/running-locally.md) (IDE, Gradle, Docker for PostgreSQL),
[app](app/docs/index.md) and [docker](docker/docs/index.md).

## License

[GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0), as decided in the PRD
([licensing](https://github.com/projectmagnest/magnest-prd/blob/main/project/licensing.md)).
The planned exception for plugins is not part of the license yet.
