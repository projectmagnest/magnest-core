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
   `./gradlew :modules:<context>:<context>-impl:generateJooq` (Docker must run).
4. **Domain**: value objects and entities with their rules and invariants, in plain Kotlin. Business errors are
   subclasses of `NotFoundException` / `ConflictException` / `RuleViolationException` / `ForbiddenException`
   with a code `<context>.<error>` (`platform/common/docs/index.md`).
5. **Ports**: interfaces in `application/port` for everything outside (repository, other contexts, clock,
   password hasher, file storage).
6. **Use case**: `application/usecase/<Verb><Noun>UseCase` with `fun execute(command): Result`. Orchestrates
   domain and ports; `@Transactional` when it writes. Inject `java.time.Clock`; never `Instant.now()`.
7. **Adapters**:
   - REST: `adapter/inbound/rest/<Thing>Controller : <Tag>Api`, maps generated DTOs ↔ commands/results.
     Business logic never lives here.
   - Persistence: `adapter/outbound/persistence/Jooq<Thing>Repository` with the generated jOOQ classes and
     `DSLContext`. Map records to domain objects; never return jOOQ records from the adapter.
   - Other contexts: inject their `-api` facade in an outbound adapter that implements your port.
8. **Wiring**: `config/<Context>ModuleConfiguration`: `@Bean` per use case; `PublicEndpoint` beans for public
   endpoints (everything else needs sign-in); `@ConfigurationProperties` for settings (add them to
   `app/docs/configuration.md` and, for admins, `docker/.env.example`).
9. **Events**: define the event in your `-api`, publish with `ApplicationEventPublisher` from the use case's
   adapter or use case port; consume in `adapter/inbound/event` with `@TransactionalEventListener` when the
   reaction must see committed data.
10. **Tests** at every level that applies (`be-testing` skill), then `./gradlew spotlessApply check`.
11. **Docs**: update `modules/<context>/docs/` (built-so-far table, tables, endpoints, decisions) and any
    affected platform/app docs (`docs` skill).

## Rules of thumb

- **Security**: passwords with Argon2id; tokens, sessions, links and codes stored only as hashes; the same
  error for "no such user" and "wrong password"; never log secrets or personal data beyond ids.
- **Concurrency**: Spring MVC on virtual threads, write blocking code. Use coroutines only for internal
  parallel work (image processing, backup jobs) on a bounded dispatcher, never `GlobalScope`; bridge with
  `runBlocking` only at the adapter edge.
- **Races named in the PRD** (last admin, setup page submitted twice, one-time links): solve them in the
  database (row locks, unique constraints, `INSERT ... ON CONFLICT`), not with in-memory locks.
- **Texts**: user-facing text belongs to the web app's locale files; the server returns error codes.
- **Logging**: SLF4J (`LoggerFactory.getLogger`), parameterized messages; INFO for lifecycle, WARN for
  recoverable problems, ERROR only when an admin must act.
- Do not add a dependency without adding it to `gradle/libs.versions.toml` and saying why.

## Example

The setup context's server info is the reference slice: `modules/setup/docs/index.md` lists every file from
the spec to the E2E test.

## Keep in sync

If this workflow changes (new step, new convention), update this skill and the matching docs in the same change.
