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
| `MAGNEST_DATA_DIR` | `magnest.data-dir` | `/var/lib/magnest/data` | Small files: the server secret key. See [secret key](../../modules/setup/docs/secret-key.md). |
| `MAGNEST_STORAGE_MEDIA_DIR` | `magnest.storage.media-dir` | `/var/lib/magnest/media` | Media files. Must be writable, or the server does not start. In Docker choose the host folder with `MAGNEST_MEDIA_DIR` instead. |
| `MAGNEST_AUTH_CLEANUP_CRON` | `magnest.auth.cleanup-cron` | `0 30 3 * * *` | When the daily clean-up of old sessions and counts of wrong sign-ins runs (Spring cron, server time). See [signing in](../../modules/auth/docs/signing-in.md#daily-clean-up). |
| `MAGNEST_USERS_CLEANUP_CRON` | `magnest.users.cleanup-cron` | `0 40 3 * * *` | When the daily clean-up of the users context runs (Spring cron, server time): one-time links a week past their expiry, and accounts deleted more than 30 days ago are removed for good. See [reset links](../../modules/users/docs/reset-links.md) and [deleting accounts](../../modules/users/docs/administration.md#deleting-restoring-removing). |
| `MAGNEST_TRUSTED_PROXIES` | `magnest.trusted-proxies` | empty | Reverse proxies whose `X-Forwarded-*` headers are believed (addresses or CIDR, comma-separated). See [HTTPS](../../modules/setup/docs/https.md). |

Fixed choices in `application.yml`:

- Virtual threads on (`spring.threads.virtual.enabled`): blocking code, many concurrent requests.
- Flyway scans `classpath:db/migration`, which holds one folder per context.
- jOOQ dialect `postgres`.
- Only `/actuator/health` is exposed (with liveness and readiness probes); other actuator paths are denied.
- Graceful shutdown.
- `server.forward-headers-strategy: none`: forwarded headers are handled by `TrustedProxyFilter` only.

Profiles for running on a developer machine, `local` and `local-https`, are described in
[running locally](running-locally.md). Never use them on a real server.

When adding a setting: give it a safe default, add it to this table and to `docker/.env.example` if admins
may need it, and bind it with a `@ConfigurationProperties` class in the owning context's `config` package.
