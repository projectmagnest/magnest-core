# Architecture overview

[Back to documentation index](index.md)

magnest-core holds the Magnest server and its web app
([PRD: repositories](https://github.com/projectmagnest/magnest-prd/blob/main/project/repositories.md)).
The server is **one application with clearly separated modules**, which can be split out later if there is a
real need ([PRD: backend](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backend.md)).

## Stack

| Area | Choice |
| --- | --- |
| Language and runtime | Kotlin 2.4, Java 25 |
| Framework | Spring Boot 4.2, Spring MVC on virtual threads; coroutines only for internal parallel work (image processing, backups) |
| Database | PostgreSQL 18, Flyway migrations, jOOQ (classes generated from the migrations) |
| API | REST, OpenAPI 3.0 written first; Kotlin interfaces and TypeScript types generated from it |
| Web | React 19, TypeScript, Vite, React Router, TanStack Query, react-i18next, CSS Modules on the UI kit tokens |
| Tests | JUnit 5, Kotest assertions, MockK, Testcontainers, ArchUnit, Vitest, Testing Library, MSW, Playwright |
| Quality | ktlint (Spotless), detekt, Kover, ESLint, Prettier, OpenAPI compatibility check |
| Packaging | Docker image from the boot jar; Docker Compose with PostgreSQL |

## Modules

```mermaid
flowchart TB
    app[":app"] --> impl
    subgraph impl["contexts: -impl"]
        setupI[setup-impl]
        usersI[users-impl]
        authI[auth-impl]
        contentI[content-impl]
        canvasI[canvas-impl]
        sharingI[sharing-impl]
        storageI[storage-impl]
        backupI[backup-impl]
        updatesI[updates-impl]
    end
    subgraph api["contexts: -api"]
        setupA[setup-api]
        usersA[users-api]
        authA[auth-api]
        contentA[content-api]
        canvasA[canvas-api]
        sharingA[sharing-api]
        storageA[storage-api]
        backupA[backup-api]
        updatesA[updates-api]
    end
    impl --> api
    impl --> spec[":api-spec (generated interfaces)"]
    impl --> pweb[":platform:web"]
    api --> common[":platform:common"]
    pweb --> common
    app --> webapp[":web (static bundle)"]
    updatesI -. "HTTP, internal network" .-> updater[":updater (own image, Docker access)"]
```

`:updater` is a separate program in its own image, the only container with Docker access; it shares no code with
the server ([updater](updater/index.md)).

| Context | Owns | PRD |
| --- | --- | --- |
| setup | Installation type, first start, setup page, secret key, HTTPS rules, server info | [first start](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md) |
| users | Accounts, roles, invitations, notices, profiles, admin user management | [user management](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/user-management.md) |
| auth | Sign-in, sessions, access tokens, second factor, rate limiting, HTTP security | [signing in](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md) |
| content | Items, images and text, collections, tags, trash, search | [content model](https://github.com/projectmagnest/magnest-prd/blob/main/concept/content-model.md) |
| canvas | Canvases and their layout | [web app](https://github.com/projectmagnest/magnest-prd/blob/main/concept/web-app.md) |
| sharing | Audiences, shares, visibility | [sharing](https://github.com/projectmagnest/magnest-prd/blob/main/concept/sharing.md) |
| storage | Stored files, storage layer (disk, later S3), image processing | [backend](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backend.md#image-files) |
| backup | The copy of the database and keys before every update, putting it back (nightly backups later) | [backup](https://github.com/projectmagnest/magnest-prd/blob/main/architecture/backup.md) |
| updates | The daily check for new versions, the Update button, the run of an update with the updater | [updating](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/updating.md) |

Calls between contexts so far (always through `-api` facades):

| From | To | Why |
| --- | --- | --- |
| `setup-impl` | `users-api` `UsersFacade` | Create the first admin. |
| `setup-impl` | `auth-api` `WebSessionFacade` | Sign the first admin in. |
| `auth-impl` | `users-api` `UsersFacade` | Find the user of a session. |
| `auth-api` | `users-api` | `MagnestPrincipal` carries a `UserSummary`. |
| `updates-impl` | `backup-api` `UpdateCopies` | Make the copy before an update. |
| `updates-impl` | `users-api` `UsersFacade`, `AccountPrincipal` | Only admins; the admins for the run. |
| `app` | `backup-api` `RestoreBeforeStart`, `UpdateCopies` | Restore before the database update; `copy-before-update`. |

Facade calls run in the caller's transaction: setup creates the admin, closes setup and starts the session in one
transaction, although the tables live in three schemas.

## Main decisions

1. **Modular monolith, enforced.** Each context has an `-api` module (facades, DTOs, events) and an `-impl`
   module. An `-impl` never depends on another `-impl`; the build fails otherwise. See
   [architecture rules](platform/architecture-rules/rules.md).
2. **Hexagonal inside a context.** `domain` (plain Kotlin) ← `application` (use cases, ports) ← `adapter`
   (REST, persistence, ...) ← `config` (Spring wiring). Checked by ArchUnit.
3. **One Postgres schema per context, no foreign keys across schemas.** Contexts refer to each other by id;
   consistency through events.
4. **API-first.** The OpenAPI description in `api-spec` is the contract for the web app, the extension and
   the mobile apps. Backward compatibility is checked in every build.
5. **Security by declaration.** All `/api` endpoints need a signed-in user, except those a context declares as
   `PublicEndpoint`.
6. **Texts out of code.** English only for now, but all user-visible text is in translation files (web) or
   message bundles (server); errors carry stable codes that clients translate.
7. **Documentation next to the code**, browsable through the symlinks in `docs/`.

## Request flow (example: server info)

```mermaid
sequenceDiagram
    participant B as Browser (web app)
    participant S as Spring Security
    participant C as ServerInfoController (setup, adapter.inbound.rest)
    participant U as GetServerInfoUseCase (setup, application)
    participant P as ServerVersionProvider (port, build info adapter)
    B->>S: GET /api/v1/server/info
    S->>S: PublicEndpoint? yes
    S->>C: getServerInfo()
    C->>U: execute()
    U->>P: serverVersion()
    U-->>C: ServerInfoResult
    C-->>B: 200 ServerInfo (generated DTO)
```

## Open items

- License: AGPL-3.0 ([LICENSE](../LICENSE)), as the PRD decides. The PRD's plugin exception is left out for
  now; its wording needs a lawyer's check before it is added.
- CI pipeline: not set up yet. Until then the `final-gate` skill is the definition of done; CI should run the
  same commands (`./gradlew clean`, then `./gradlew check --no-build-cache` and `./gradlew :web:e2eTest`).
