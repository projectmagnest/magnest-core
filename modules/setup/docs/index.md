# Setup context

[Back to documentation index](../../../docs/index.md)

Status: **built** (CORE-START-1 to 6). The first start, the setup page for the first admin, the setup code on
public servers, the server secret key and the HTTPS rules work end to end, and the server's identity for apps and
browser extensions (EXT-CONN-4).

## Responsibility

Everything about the installation itself: the installation type (`home` or `public`), the first start, the
setup page for the first admin, the setup code on public servers, the server's secret key, the server's identity
(the key pair apps pin) and the HTTPS and reverse-proxy rules. It also answers public questions about the server, such as its version.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `setup-api` | `io.projectmagnest.core.setup.api` | `InstallationType`, `SetupFacade` |
| `setup-impl` | `io.projectmagnest.core.setup` | Everything below |

## Built so far

| Topic | Where | Details |
| --- | --- | --- |
| Installation type | `domain/InstallationSettings`, `config/SetupModuleConfiguration` | [installation-type.md](installation-type.md) |
| Installation record | `application/usecase/RecordFirstStartUseCase`, `adapter/inbound/startup/FirstStartRecorder`, `adapter/outbound/persistence/JooqInstallationRepository` | Written once on the first start; later starts keep it (CORE-START-1). |
| Server secret key | `domain/ServerSecretKey`, `domain/SecretKeyCheck`, `application/usecase/EnsureSecretKeyUseCase`, `adapter/outbound/file/FileSecretKeyStore`, `config/SecretKeyFailureAnalyzer`; column `setup.installation.secret_key_check` | [secret-key.md](secret-key.md) |
| Server identity | `domain/ServerIdentityKeyPair`, `IdentityProof`, `application/usecase/EnsureServerIdentityUseCase`, `ProveServerIdentityUseCase`, `adapter/outbound/file/FileServerIdentityStore`, `config/ServerIdentityConfiguration`, `ServerIdentityFailureAnalyzer`; column `setup.installation.identity_public_key` | [server-identity.md](server-identity.md) |
| Derived keys for auth | `ServerSecretKey.derive`, `adapter/inbound/facade/SecretKeyServerKeys` (`auth-api` `ServerKeys`) | [secret-key.md](secret-key.md#derived-keys) |
| First admin | `application/usecase/CompleteSetupUseCase`, `CheckSetupAccessUseCase`, `adapter/inbound/rest/SetupController` | [first-admin.md](first-admin.md) |
| Setup code | `domain/SetupCode`, `platform:common` `throttle/FailedAttempts`, `CheckSetupAccessUseCase`, `adapter/outbound/memory/*` | [setup-code.md](setup-code.md) |
| HTTPS and reverse proxies | `domain/InstallationSettings.refusesConnection`, `platform:web` `TrustedProxyFilter` | [https.md](https.md) |
| Startup message | `application/usecase/AnnounceSetupUseCase`, `FirstStartRecorder` | Logs whether setup is open, and the setup code on public servers. |
| Server info | `application/usecase/GetServerInfoUseCase`, `adapter/inbound/rest/ServerInfoController` | `GET /api/v1/server/info`, public: versions, installation type, `setupOpen`, `httpsRequired` (a public server reached over plain HTTP: apps tell the user instead of sending a password or token), `identity`. |
| Public endpoints | `config/SetupPublicEndpoints` | The four `PublicEndpoint` beans below (the identity proof is cookieless). |
| Server version | `adapter/outbound/buildinfo/BuildInfoServerVersionProvider` | From `META-INF/build-info.properties` of the `:app` build; `dev` in tests. |
| Facade | `adapter/inbound/facade/SetupFacadeAdapter` | Installation type and `requiresHttps()` for other contexts. |

Setup uses other contexts only through their `-api` facades, behind its own ports: `FirstAdminCreator`
(`users-api` `UsersFacade`), `SessionStarter` (`auth-api` `WebSessionFacade`) and `AppAccess` (`auth-api`
`AccessFacade`). It provides `auth-api` `ServerKeys` and `ServerIdentity` to auth.

## Owned database schema

Postgres schema `setup`. Migrations in `setup-impl/src/main/resources/db/migration/setup/`.

| Table | Columns | Purpose |
| --- | --- | --- |
| `installation` | `singleton` (PK, always true), `id`, `first_started_at`, `setup_completed_at`, `secret_key_check`, `identity_public_key` | Exactly one row describing this installation. `setup_completed_at` set closes setup for good. `secret_key_check` recognises the server secret key ([secret key](secret-key.md#behaviour)), `identity_public_key` the identity file ([server identity](server-identity.md#behaviour)). |

## Endpoints

| Method and path | Access | Spec |
| --- | --- | --- |
| `GET /api/v1/server/info` | Public (`PublicEndpoint` bean) | `api-spec/src/main/openapi/setup/setup.yaml` |
| `GET /api/v1/setup` | Public | Setup status: open, code required, HTTPS required, secure connection |
| `POST /api/v1/setup` | Public, CSRF token | Creates the first admin and signs them in (201 + `magnest_session` cookie) |
| `POST /api/v1/server/identity-proof` | Public, no cookies, also over HTTP | [Proving the identity](server-identity.md#proving-the-identity) |

Apps and extensions call the server info when they connect, to check the address and the API version. A version
difference never blocks the user (see [versioning](../../../api-spec/docs/versioning.md)).

## Error codes

| Code | Status | When |
| --- | --- | --- |
| `setup.already-completed` | 409 | The admin exists (also: someone else submitted a moment earlier). |
| `setup.https-required` | 403 | Public server reached over plain HTTP. |
| `setup.wrong-code` | 422 | Setup code missing or wrong (public servers). |
| `setup.too-many-attempts` | 429 | Too many wrong codes; `Retry-After` and `retryAfterSeconds` say how long to wait. |
| `setup.nonce-invalid` | 400 | Identity proof: the nonce is not 16 to 64 bytes of base64url. |
| `setup.too-many-requests` | 429 | More than 60 identity proofs a minute from one address. |
| `users.*-invalid` | 422 | From the users context: username, display name, password or email not allowed. |

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `InstallationSettingsTest`, `RecordFirstStartUseCaseTest`, `GetServerInfoUseCaseTest`, `InvalidInstallationTypeFailureAnalyzerTest`, `SetupCodeTest`, `ServerSecretKeyTest`, `FileSecretKeyStoreTest`, `SecretKeyFailureAnalyzerTest`, `CompleteSetupUseCaseTest`, `SetupStatusAndAnnouncementTest`, `ServerIdentityKeyPairTest`, `EnsureServerIdentityUseCaseTest`, `FileServerIdentityStoreTest`, `ServerIdentityFailureAnalyzerTest` | Domain rules, use cases with fakes (`Fakes.kt`) |
| Component | `ServerInfoControllerComponentTest`, `JooqInstallationRepositoryComponentTest`, `SetupControllerComponentTest`, `PublicSetupControllerComponentTest` | REST adapter with security and CSRF, jOOQ against PostgreSQL; other contexts faked (`FakeOtherContexts.kt`) |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |
| Unit (`app`) | `DockerComposeTest` | Compose file: database not reachable from the network, data in volumes, media folder setting, only the installation type required |
| Integration | `app`: `FirstStartIntegrationTest`, `PublicFirstStartIntegrationTest`, `ServerInfoIntegrationTest`, `StartupIntegrationTest` | Real HTTP and contract check: whole first start, two submits at once, restart keeps setup closed and the key, setup code from the log and new on restart, refusing to start |
| E2E | `web/e2e/setup-open.spec.ts`, `first-start.spec.ts`, `after-setup.spec.ts` | Setup page on desktop and phone, the whole first start in a browser, container recreated |

## Requirements

[First start](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md):
CORE-START-1 to CORE-START-6. Based on
[installation and updates](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/installation.md).

## Next

- "Add a second factor" on the recommendation page links to the security settings placeholder until CORE-AUTH-4.
