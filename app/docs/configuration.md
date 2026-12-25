# Configuration

[Back to app](index.md)

All settings have a safe default except the installation type (and, for Docker Compose, `MAGNEST_VERSION`, which names
the image to run: see [docker](../../docker/docs/index.md#installing-a-release))
([PRD: settings](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md#settings)).
In Docker they come from `docker/.env` (see `docker/.env.example`).

| Environment variable | Spring property | Default | Meaning |
| --- | --- | --- | --- |
| `MAGNEST_INSTALLATION_TYPE` | `magnest.installation-type` | none, required | `home` or `public`. See [installation type](../../modules/setup/docs/installation-type.md). |
| `MAGNEST_DB_URL` | `spring.datasource.url` | `jdbc:postgresql://localhost:5432/magnest` | Database. |
| `MAGNEST_DB_USER` | `spring.datasource.username` | `magnest` | |
| `MAGNEST_DB_PASSWORD` | `spring.datasource.password` | `magnest` | The database is reachable only by Magnest. |
| `MAGNEST_DATA_DIR` | `magnest.data-dir` | `/var/lib/magnest/data` | Small files: the server secret key. See [secret key](../../modules/setup/docs/secret-key.md). |
| `MAGNEST_REPLACE_LOST_SECRET_KEY` | `magnest.replace-lost-secret-key` | `false` | Only for a secret key that is lost for good: lets the server start once with a new key although the database belongs to the old one. Remove it afterwards. See [secret key](../../modules/setup/docs/secret-key.md#a-key-lost-for-good). |
| `MAGNEST_REPLACE_LOST_IDENTITY` | `magnest.replace-lost-identity` | `false` | Only for an identity key that is lost for good: lets the server start once with a new identity; every app and extension is signed out. Remove it afterwards. See [server identity](../../modules/setup/docs/server-identity.md#an-identity-lost-for-good). |
| `MAGNEST_STORAGE_MEDIA_DIR` | `magnest.storage.media-dir` | `/var/lib/magnest/media` | Media files. Must be writable, or the server does not start. In Docker choose the host folder with `MAGNEST_MEDIA_DIR` instead. |
| `MAGNEST_STORAGE_DATABASE_DIR` | `magnest.storage.database-dir` | (none) | A folder on the database's disk, so that its free space is watched too. Compose sets `/var/lib/magnest/db-disk` and mounts the database's volume there read-only. Missing: only the media disk is watched (logged once at start). See [disk space](../../modules/storage/docs/disk-space.md). |
| `MAGNEST_STORAGE_LOW_SPACE`, `MAGNEST_STORAGE_LOW_SPACE_PERCENT` | `magnest.storage.low-space`, `…-percent` | `10GB`, `10` | Every signed-in user sees a warning when a disk has less free space than either, whichever is smaller (CORE-IMG-11). |
| `MAGNEST_STORAGE_FULL_SPACE` | `magnest.storage.full-space` | `1GB` | Below this much free space new images are refused (`storage.disk-full`, CORE-IMG-12). |
| `MAGNEST_IMAGES_MAX_FILE_SIZE` | `magnest.images.max-file-size` | `35MB` | The largest image file, measured before compression (CORE-IMG-4). A reverse proxy may have its own, lower limit: see [Docker](../../docker/docs/index.md#reverse-proxy-upload-limit). |
| `MAGNEST_IMAGES_MAX_PIXELS` | `magnest.images.max-pixels` | `100000000` | The most pixels of one image (frame), checked from the header before it is unpacked (CORE-IMG-4). |
| `MAGNEST_IMAGES_PROCESSING_THREADS` | `magnest.images.processing-threads` | half of the processors, at least 1 | How many images are processed at the same time. See [image processing](../../modules/storage/docs/image-processing.md). |
| `MAGNEST_STORAGE_CLEANUP_CRON` | `magnest.storage.cleanup-cron` | `0 50 3 * * *` | When the daily clean-up of the media folder runs: temporary uploads, files without a row and files no item uses any more. See [storage](../../modules/storage/docs/index.md#daily-clean-up). |
| `MAGNEST_TRASH_DAYS` | `magnest.trash.days` | `30` | How many days the trash keeps images and collections, for all users: 2 to 90 (CORE-TRASH-6). Outside this range the server does not start and the log says what to correct (`TrashDaysFailureAnalyzer`). A change applies to what is moved to the trash from then on. See [content trash](../../modules/content/docs/trash.md). |
| `MAGNEST_CONTENT_CLEANUP_CRON` | `magnest.content.cleanup-cron` | `0 20 * * * *` (every hour) | When items and collections whose time in the trash is over are deleted for good, with their files (CORE-TRASH-5). It also runs once after every start, to catch up. See [content trash](../../modules/content/docs/trash.md). |
| `MAGNEST_AUTH_CLEANUP_CRON` | `magnest.auth.cleanup-cron` | `0 30 3 * * *` | When the daily clean-up of old sessions and counts of wrong sign-ins runs (Spring cron, server time). See [signing in](../../modules/auth/docs/signing-in.md#daily-clean-up). |
| `MAGNEST_USERS_CLEANUP_CRON` | `magnest.users.cleanup-cron` | `0 40 3 * * *` | When the daily clean-up of the users context runs (Spring cron, server time): one-time links a week past their expiry, and accounts deleted more than 30 days ago are removed for good. See [reset links](../../modules/users/docs/reset-links.md) and [deleting accounts](../../modules/users/docs/administration.md#deleting-restoring-removing). |
| `MAGNEST_BACKUP_COPIES_DIR` | `magnest.backup.copies-dir` | `/var/lib/magnest/backups` | Where the copies before updates go (volume `magnest-backups`). See [update copies](../../modules/backup/docs/update-copies.md). |
| `MAGNEST_UPDATER_URL` | `magnest.updates.updater-url` | empty; Compose sets `http://updater:8081` | The [updater](../../updater/docs/index.md). Empty: Admin › Updates shows how to update by hand (CORE-UPD-7). |
| `MAGNEST_UPDATER_KEY_FILE` | `magnest.updates.updater-key-file` | `/var/lib/magnest/updater/key` | The updater's key, read-only from its volume. |
| `MAGNEST_UPDATES_CHECK_CRON` | `magnest.updates.check-cron` | `0 7 * * * *` (every hour) | When Magnest asks whether 24 hours passed since the last check for new versions (CORE-UPD-1). Turned off on Admin › Updates, not here. See [updates](../../modules/updates/docs/index.md). |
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
