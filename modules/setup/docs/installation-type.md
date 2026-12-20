# Installation type

[Back to setup](index.md)

Story: [CORE-START-2](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-2-choose-the-installation-type).

## Rule

The installation type is one required setting, `home` or `public`. There is no default: a public server must
never run unprotected because a line was forgotten.

| Where | Name |
| --- | --- |
| `.env` next to `docker/compose.yaml` | `MAGNEST_INSTALLATION_TYPE=home` |
| Spring property | `magnest.installation-type` |

Values are trimmed and case-insensitive (`" Public "` works).

## What happens when it is missing or wrong

Two layers refuse to start:

1. **Docker Compose** fails before any container starts, with the message
   `Add MAGNEST_INSTALLATION_TYPE=home or MAGNEST_INSTALLATION_TYPE=public to .env next to compose.yaml`.
2. **The server** fails before it creates any bean, so before the database or anything else is used, whatever
   order the other beans would start in (`InvalidInstallationTypeException`). The check is a bean factory
   post-processor (`SetupModuleConfiguration.checkInstallationType`); a normal bean would run only when its turn
   comes, which another context's early bean could change.
   `InvalidInstallationTypeFailureAnalyzer` (registered in `META-INF/spring.factories`) prints what to add.
   This check runs before the database is used.

## Code

- `setup-api`: `InstallationType` (`HOME`, `PUBLIC`, with `settingValue`).
- `setup-impl`: `domain/InstallationSettings.fromSetting(raw)`, `config/SetupProperties`,
  `config/SetupModuleConfiguration.checkInstallationType()` and `installationSettings()`, `config/InvalidInstallationTypeFailureAnalyzer`.
