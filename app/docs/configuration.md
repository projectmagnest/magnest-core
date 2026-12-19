# Configuration

[Back to app](index.md)

All settings have a safe default except the installation type
([PRD: settings](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md#settings)).
In Docker they come from `docker/.env` (see `docker/.env.example`).

| Environment variable | Spring property | Default | Meaning |
| --- | --- | --- | --- |
| `MAGNEST_INSTALLATION_TYPE` | `magnest.installation-type` | none, required | `home` or `public`. See [installation type](../../modules/setup/docs/installation-type.md). |
| `MAGNEST_DB_URL` | `spring.datasource.url` | `jdbc:postgresql://localhost:5432/magnest` | Database. |
| `MAGNEST_DB_USER` | `spring.datasource.username` | `magnest` | |
| `MAGNEST_DB_PASSWORD` | `spring.datasource.password` | `magnest` | The database is reachable only by Magnest. |

Fixed choices in `application.yml`:

- Virtual threads on (`spring.threads.virtual.enabled`): blocking code, many concurrent requests.
- Flyway scans `classpath:db/migration`, which holds one folder per context.
- jOOQ dialect `postgres`.
- Only `/actuator/health` is exposed (with liveness and readiness probes); other actuator paths are denied.
- Graceful shutdown.

When adding a setting: give it a safe default, add it to this table and to `docker/.env.example` if admins
may need it, and bind it with a `@ConfigurationProperties` class in the owning context's `config` package.
