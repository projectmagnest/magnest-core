---
name: be-implementation
description: Step-by-step workflow for implementing a backend feature or PRD user story (CORE-XXX-N) in magnest-core - OpenAPI first, Flyway migration, jOOQ, domain, use case, ports and adapters, security, errors, events, configuration, coroutines and docs. Use whenever adding or changing server behaviour, endpoints, tables or settings.
---

# Backend implementation

Before writing code, read: the PRD story (https://github.com/projectmagnest/magnest-prd, `features/core/*.md`;
the local clone may be at `../magnest-docs`), the owning context's `modules/<context>/docs/index.md`, and the
`code-organization` skill. Then follow the steps; skip those that do not apply.

## Workflow

1. **Clarify the story.** List its acceptance criteria; each becomes at least one test (`be-testing` skill).
   Ask the user when a criterion is ambiguous rather than guessing.
2. **Contract first** (if HTTP is involved): edit `api-spec/src/main/openapi/<context>/<context>.yaml` and the
   `$ref` in `magnest-api.yaml`, following `api-spec/docs/api-conventions.md`. Only add; never change or remove
   published fields (`api-spec/docs/versioning.md`). Run `./gradlew :api-spec:compileKotlin` and look at the
   generated `<Tag>Api` interface.
3. **Migration** (if data changes): new file in `<context>-impl/src/main/resources/db/migration/<context>/`,
   `V<yyyyMMddHHmm>__<context>_<what>.sql`, schema-qualified names, no cross-schema foreign keys. Use `TIMESTAMPTZ`,
   `UUID` ids, `JSONB` only for document-like data (media metadata, canvas layout). Run
   `./gradlew :modules:<context>:<context>-impl:generateJooq` (Docker must run). All pending migrations of a start run
   in one transaction (`app/docs/database-updates.md`): never use statements that cannot run in a transaction
   (`CREATE INDEX CONCURRENTLY`, `VACUUM`), and never edit a migration that a release may have applied.
4. **Domain**: value objects and entities with their rules and invariants, in plain Kotlin. Business errors are
   subclasses of `NotFoundException` / `ConflictException` / `RuleViolationException` / `ForbiddenException` /
   `TooManyAttemptsException` (429, with `retryAfter`) / `ServerFaultException` (500: the server's own state stops it
   and an admin must act, e.g. `auth.second-factor-unreadable`; never for programming errors) with a code
   `<context>.<error>` (`platform/common/docs/index.md`).
5. **Ports**: interfaces in `application/port` for everything outside (repository, other contexts, clock,
   password hasher, file storage).
6. **Use case**: `application/usecase/<Verb><Noun>UseCase` with `fun execute(command): Result`. Orchestrates
   domain and ports; `@Transactional` when it writes. Inject `java.time.Clock`; never `Instant.now()`.
7. **Adapters**:
   - REST: `adapter/inbound/rest/<Thing>Controller : <Tag>Api`, maps generated DTOs ↔ commands/results.
     Business logic never lives here.
   - Persistence: `adapter/outbound/persistence/Jooq<Thing>Repository` with the generated jOOQ classes and
     `DSLContext`. Map records to domain objects; never return jOOQ records from the adapter.
   - Other contexts: inject their `-api` facade in an outbound adapter that implements your port
     (e.g. setup's `FirstAdminCreator` → `UsersFacade`). The domain never sees another context's types (A2):
     keep their ids as `UUID` in the domain and convert in the use case or adapter.
   - The signed-in user in a controller: `@AuthenticationPrincipal principal: MagnestPrincipal` (`auth-api`); in the
     users context, which may not use `auth-api`, `currentAccount()` (`AccountPrincipal` from `users-api`).
   - Admin-only endpoints go under `/api/v1/admin/`: the security rules let only admins through (403 for a Member).
     The use case still checks that the caller is an active admin (the role can change in the same moment).
     The client's address and HTTPS: `request.remoteAddr` and `request.isSecure` (already corrected for trusted
     proxies by `TrustedProxyFilter`); never read `X-Forwarded-*` yourself.
   - Jobs on a timer: `adapter/inbound/schedule/<Thing>Job` with `@Scheduled(cron = "\${magnest.<context>.<x>-cron:...}")`
     that only calls a use case (example: auth's `SignInCleanupJob`). `:app` switches scheduling on; component tests
     call the job directly. Document the cron setting in `app/docs/configuration.md`. A job that changes many items
     asks a use case for a bounded batch of ids, then handles each in its own transaction, re-checking the condition
     under the lock, and logs a failure instead of stopping (users' `UsersCleanupJob` removing deleted accounts).
     A job that must also catch up after the server was down adds an
     `@EventListener(ApplicationReadyEvent::class, condition = ...)` that skips admin-command mode (content's
     `ContentCleanupJob.afterStart`).
   - Enum query or path parameters: declare the enum in the spec in lowercase; `platform/web` reads it by its API
     value (`ApiEnumConverterFactory`), so the controller receives the generated enum.
   - Starting files or checks on startup: an `ApplicationRunner` or a bean that fails fast, plus a
     `FailureAnalyzer` in `META-INF/spring.factories` that tells the admin what to do (see setup's
     `SecretKeyFailureAnalyzer`, storage's `MediaFolderFailureAnalyzer`). A setting check that must come before
     the database or any other bean is a static `@Bean` `BeanFactoryPostProcessor` reading the `Environment`
     (setup's `checkInstallationType`); never rely on the order in which beans are created, and never use `@Lazy`
     to keep an order.
8. **Wiring**: `config/<Context>ModuleConfiguration`: `@Bean` per use case; `PublicEndpoint` beans for public
   endpoints (everything else needs sign-in; state-changing calls also need the CSRF header, public or not;
   `PublicEndpoint(cookieless = true)` for a public endpoint apps call without cookies: no CSRF token, no cookies
   set, like the token exchange); an `AppTokenEndpoint(path, method, scope)` bean (`auth-api`) for each endpoint
   apps and browser extensions may call with their token (many at once: one `AppTokenEndpoints` bean with a list,
   as content's `ContentAppTokenEndpoints`): tokens are refused everywhere else (`403
   auth.scope-missing`), admin paths never open to them ([app tokens](../../../modules/auth/docs/app-tokens.md));
   each opened operation's description in the spec ends with "Apps: token permission `<scope>`" (several
   declarations of one endpoint = either scope), and the table in `app-tokens.md` gets the row:
   `AndroidAppIntegrationTest` fails when spec and beans differ. A new permission is an `AppScope` entry (and spec
   enum value), listed in the `allowedScopes` of the clients meant to ask for it (`AppClient`), with its text in the
   web app's `connect.scopes`;
   `@ConfigurationProperties` for settings (add them to `app/docs/configuration.md` and, for admins,
   `docker/.env.example`).
9. **Events**: define the event in your `-api`, publish through a use case port implemented with
   `ApplicationEventPublisher` in `adapter/outbound/event` (example: users' `UserEventPublisher` →
   `SpringUserEventPublisher`, events `UserDisabled`/`UserEnabled`); consume in `adapter/inbound/event`. Use
   `@EventListener` when the reaction must happen in the same transaction (auth deletes a disabled user's sessions:
   if that fails, the user is not disabled either), `@TransactionalEventListener` when it must see committed data.
   - **Rules across rows** ("at least one active admin"): take a transaction-scoped advisory lock first
     (`pg_advisory_xact_lock`, one fixed key per rule, behind a repository method like `lockAdministration`), then
     re-check the caller's rights and count. A row lock is not enough when the rows to protect are not known up front.
10. **Tests** at every level that applies (`be-testing` skill), then `./gradlew spotlessApply check`.
11. **Docs**: update `modules/<context>/docs/` (built-so-far table, tables, endpoints, decisions) and any
    affected platform/app docs (`docs` skill).

## Rules of thumb

- **Long lists** are paged with keysets, never with offsets or by returning everything:
  `platform/persistence/docs/paging.md` ("Adding a paged list"): spec parameters from `common/paging.yaml`,
  `<Thing>Page { items, nextCursor }`, an index on exactly the sort keys (id last, no `NULL` keys), one
  `KeysetListing` per list in the repository, `PageRequest`/`Page` in ports and use cases,
  `PageRequest.of(limit, after)` in the controller. Every value the `WHERE` uses goes into the listing's `filters`.

- **Deleting rows that own files** (content's trash): lock the rows (`FOR UPDATE`), read the file ids, delete the
  rows, and only after the commit ask storage-api `FileRelease.releaseIfUnused(ids)`; storage keeps files that are
  still used or were saved in the last hour, and a failed release is only logged (the nightly clean-up catches it).
  A `@Transactional` use case is a CGLIB proxy: its public methods must be `open`, or they run without the
  transaction and see `null` fields.
- **Uploads and files** (content/storage): one request per file, raw body (`application/octet-stream`,
  `format: binary`); the generated method gets an `InputStreamResource` (template override in `api-spec`, see
  `api-spec/docs/index.md`) and streams it on. Never buffer a file in memory. File answers: `ResponseEntity<Resource>`
  with an `InputStreamResource` (exactly that class: Spring then does not read it to count) plus `contentLength`;
  stored files and previews are immutable (`Cache-Control: private, max-age=31536000, immutable`, `nosniff`,
  `Content-Security-Policy: default-src 'none'`). Long processing (libvips) runs outside a transaction; write rows
  after the files and let a clean-up remove files without rows.
- **Native libraries** (libvips via vips-ffm in storage): `--enable-native-access=ALL-UNNAMED` on every JVM (tests,
  bootRun, Docker ENTRYPOINT, `magnest-admin`); load once on start and fail with a `FailureAnalyzer` if missing; native
  calls run on a fixed pool of platform threads, not on virtual threads. Licences of every native package go to
  `docker/docs/third-party-licences.md`. Three libvips versions must work: Homebrew's on a Mac, Alpine's in the image (8.18)
  and Debian 13's on CI (8.16, the `check` job's container in `.github/workflows/checks.yml`). Ubuntu 24.04's 8.15 is
  too old: it does not refuse damaged JPEGs (`fail_on`). Use no operation or option newer than 8.16 without raising
  the CI container.
- **jOOQ free edition**: `QUALIFY` and other SQL transformations need a commercial licence and fail at run time. "Top
  n per group" is a `LATERAL` subquery (`crossJoin(lateral(select….asTable("x")))`, read the columns with
  `x.field(COLUMN)`), as in content's `JooqCollectionRepository.newestImages`.
- **Times** that are sort keys or compared again (cursors, neighbours, "Undo" with an old time) are truncated to
  microseconds before they are stored (PostgreSQL's precision).
- **Security**: passwords with Argon2id; tokens, sessions, links and codes stored only as hashes; the same
  error for "no such user" and "wrong password"; never log secrets or personal data beyond ids.
- **Concurrency**: Spring MVC on virtual threads, write blocking code. Use coroutines only for internal
  parallel work (image processing, backup jobs) on a bounded dispatcher, never `GlobalScope`; bridge with
  `runBlocking` only at the adapter edge.
- **Races named in the PRD** (last admin, setup page submitted twice, one-time links): solve them in the
  database (row locks, unique constraints, `INSERT ... ON CONFLICT`), not with in-memory locks. Example: setup's
  `lockForSetup()` (`SELECT ... FOR UPDATE`, `Propagation.MANDATORY`) in `CompleteSetupUseCase`. Facades of other
  contexts join the caller's transaction, so one use case can write to several schemas atomically.
- **Repeated requests from apps** (a connection broke after the server acted): an `Idempotency-Key` header claimed
  per owner in its own short transaction, completed in the transaction of the result, given up on errors; a repeat
  answers the first result again (content's `UploadRequestRepository`, [uploads](../../../modules/content/docs/uploads.md#repeated-requests)).
  A `ConflictException` with `retryAfter` answers 409 with `Retry-After` while the twin is still running.
- **Throttling** (wrong codes, password guessing): the rule is `platform:common` `FailedAttempts`; count per network
  address with `NetworkAddress.attemptKey()` (IPv6 per /64) and answer with a `TooManyAttemptsException` subclass.
  Check the wait **before** the secret. Counts that must survive a restart go to the database with a row lock
  (auth's `JooqFailedSignInStore`); a failure that is counted and then thrown needs
  `@Transactional(noRollbackFor = [...])` so the count is kept. In auth, wrap any secret check in
  `CountFailedAttemptsUseCase.attempt(key, address) { check }`; asking a signed-in user for the password again goes
  through `ConfirmPasswordUseCase` (counted like sign-in). Another context asks through users-api
  `PasswordConfirmation` (implemented by auth; users' profile email change) and throws its own error code; it also
  needs `noRollbackFor` for that error, and checks the input's shape before the password and anything that reveals
  other accounts (e.g. "email taken") after it.
- **Secrets at rest** (TOTP secrets and similar): encrypt with a key from `auth-api` `ServerKeys.derive("<context>.<purpose>")`
  (HKDF from the server's secret key file, provided by setup), never with the key file itself; add the purpose to
  `modules/setup/docs/secret-key.md`. One-time codes and tokens are stored as hashes instead. The cipher port throws a
  domain exception when a value cannot be decrypted (another key, or changed); the use case turns it into a
  `ServerFaultException` with a code, logs an ERROR with ids only, does not count it as a wrong attempt, and the web
  app tells the user what still works (auth's `SecondFactorSecrets.decryptSecondFactor`). The server refuses to start
  with a key file that does not fit the database (setup's key check), so this is rare.
- **One-time links and tokens** (reset links, later invitations): 32 random bytes, Base64url, only the SHA-256
  stored; use a link with one conditional `UPDATE … WHERE used_at IS NULL … RETURNING`; send tokens in request
  bodies, never in API paths (users' `LinkToken`, `JooqOneTimeLinkRepository`).
- **Admin commands** (things an admin runs on the server, never over the network): a `@Lazy @Component` in
  `:app` `command/`, dispatched by `AdminCommandRunner` from `--magnest.command=<name>`; `magnest-admin <name> ...`
  in the image (`docker/magnest-admin`). Command mode does not start the web server (`server.port=-1`) or the jobs.
  Print only what the admin needs; return an exit code. See `app/docs/admin-command.md`.
- **Texts**: user-facing text belongs to the web app's locale files; the server returns error codes.
- **Logging**: SLF4J (`LoggerFactory.getLogger`), parameterized messages; INFO for lifecycle, WARN for
  recoverable problems, ERROR only when an admin must act.
- Do not add a dependency without adding it to `gradle/libs.versions.toml` and saying why.

## Example

The setup context is the reference: `modules/setup/docs/index.md` lists every file from the spec to the E2E
test. Server info is the smallest slice (public GET); the first admin (`first-admin.md`) shows a write across
contexts with a row lock, a session cookie and throttling.

## Keep in sync

If this workflow changes (new step, new convention), update this skill and the matching docs in the same change.
