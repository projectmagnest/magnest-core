# Setup context

[Back to documentation index](../../../docs/index.md)

Status: **walking slice built.** Installation type, the installation record and the server-info endpoint work
end to end. Creating the first admin (CORE-START-3 to 5) and HTTPS rules (CORE-START-6) are not built yet.

## Responsibility

Everything about the installation itself: the installation type (`home` or `public`), the first start, the
setup page for the first admin, the setup code on public servers, the server's secret key and the HTTPS and
reverse-proxy rules. It also answers public questions about the server, such as its version.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `setup-api` | `io.projectmagnest.core.setup.api` | `InstallationType`, `SetupFacade` |
| `setup-impl` | `io.projectmagnest.core.setup` | Everything below |

## Built so far

| Topic | Where | Details |
| --- | --- | --- |
| Installation type | `domain/InstallationSettings`, `config/SetupModuleConfiguration` | [installation-type.md](installation-type.md) |
| Installation record | `application/usecase/RecordFirstStartUseCase`, `adapter/inbound/startup/FirstStartRecorder`, `adapter/outbound/persistence/JooqInstallationRepository` | Written once on the first start; later starts keep it. |
| Server info | `application/usecase/GetServerInfoUseCase`, `adapter/inbound/rest/ServerInfoController` | `GET /api/v1/server/info`, public. |
| Server version | `adapter/outbound/buildinfo/BuildInfoServerVersionProvider` | From `META-INF/build-info.properties` of the `:app` build; `dev` in tests. |
| Facade | `adapter/inbound/facade/SetupFacadeAdapter` | Other contexts ask for the installation type here. |

## Owned database schema

Postgres schema `setup`. Migrations in `setup-impl/src/main/resources/db/migration/setup/`.

| Table | Columns | Purpose |
| --- | --- | --- |
| `installation` | `singleton` (PK, always true), `id`, `first_started_at` | Exactly one row describing this installation. |

## Endpoints

| Method and path | Access | Spec |
| --- | --- | --- |
| `GET /api/v1/server/info` | Public (`PublicEndpoint` bean) | `api-spec/src/main/openapi/setup/setup.yaml` |

Apps and extensions call it when they connect, to check the address and the API version. A version difference
never blocks the user (see [versioning](../../../api-spec/docs/versioning.md)).

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `InstallationSettingsTest`, `RecordFirstStartUseCaseTest`, `GetServerInfoUseCaseTest`, `InvalidInstallationTypeFailureAnalyzerTest` | Domain rules, use cases with fakes |
| Component | `ServerInfoControllerComponentTest`, `JooqInstallationRepositoryComponentTest` | REST adapter with security, jOOQ against PostgreSQL |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |
| Integration | `app`: `ServerInfoIntegrationTest`, `StartupIntegrationTest` | Real HTTP, contract check, refusing to start |
| E2E | `web/e2e/server-info.spec.ts` | Start page against the Docker image |

## Requirements

[First start](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md):
CORE-START-1 to CORE-START-6. Based on
[installation and updates](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md).

## Next

- CORE-START-3/5: setup page for the first admin (needs `users-api` to create the account; only one admin even
  when two people submit at once).
- CORE-START-4: one-time setup code in the log on public servers, new on every restart, slowed down when wrong.
- Server secret key created on the first start, stored in `/var/lib/magnest/data`, never in the database.
- CORE-START-6: HTTPS required on public servers; trusted reverse proxy setting.
