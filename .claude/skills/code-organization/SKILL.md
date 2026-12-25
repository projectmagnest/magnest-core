---
name: code-organization
description: Where code goes in magnest-core and which dependencies are allowed - bounded-context modules (-api/-impl), hexagonal packages, naming, database schema ownership and the ArchUnit rules A1-A13. Use before creating or moving any Kotlin class, package, module dependency or migration, and when an ArchitectureTest or a Gradle dependency check fails.
---

# Code organization

The rules are documented in `platform/architecture-rules/docs/rules.md` (source of truth) and enforced by the
Gradle convention plugins and ArchUnit (`platform/architecture-rules/src/main/kotlin/.../MagnestRules.kt`).
Read that file when in doubt. This skill is the decision guide.

## 1. Which context owns it?

Pick the context from `docs/architecture-overview.md` (table "Modules"). If the code serves a PRD story, the
story's feature file names the area (CORE-START → setup, CORE-AUTH → auth, CORE-USER → users). If two contexts
seem to own it, the one that owns the **data** owns the code; the other calls its `-api` facade or reacts to its
event. Never create a "shared" or "utils" context.

## 2. Which module?

| You are writing | Module | Package |
| --- | --- | --- |
| Something another context needs to call or receive (facade interface, DTO, event, id type) | `<context>-api` | `io.projectmagnest.core.<context>.api` |
| Anything else of the context | `<context>-impl` | `io.projectmagnest.core.<context>.<layer>` |
| Spring wiring of all contexts, application.yml, static web hosting | `:app` | `io.projectmagnest.core.app` |
| Error base classes, paging types (`PageRequest`, `Page`), used by every context, no business meaning | `:platform:common` (ask first) | `io.projectmagnest.core.common` |
| Spring web infrastructure for every module | `:platform:web` | `io.projectmagnest.core.web` |
| jOOQ helpers for persistence adapters (keyset paging `KeysetListing`) | `:platform:persistence` | `io.projectmagnest.core.persistence` (only from `adapter.outbound.persistence`, A13) |
| Test infrastructure | `:platform:testing` | `io.projectmagnest.core.testing` |
| The updater (the only program with Docker access): its own image, JDK only, no Spring, no Magnest modules | `:updater` | `io.projectmagnest.updater` (see `updater/docs/security.md` before adding anything) |

`-api` modules: plain Kotlin only (A10). Keep them small: an `-api` is a promise to other contexts.

## 3. Which package inside `-impl`?

```
domain/                    entities, value objects, rules, domain exceptions — no Spring, no jOOQ (A2)
application/usecase/       <Verb><Noun>UseCase (+ <..>Command / Query / Result) — no web/jOOQ/Jackson (A3, A9)
application/port/          interfaces the use cases need — interfaces only (A9)
adapter/inbound/rest/      <Thing>Controller : generated <Tag>Api (A6, A7, A9)
adapter/inbound/facade/    implements the context's -api facade
adapter/inbound/event/     @EventListener / @TransactionalEventListener for other contexts' events
adapter/inbound/startup/   ApplicationRunner
adapter/inbound/schedule/  @Scheduled jobs (scheduling is switched on in :app), which only call a use case
adapter/outbound/persistence/  Jooq<Thing>Repository : port (A5); generated classes in .jooq
adapter/outbound/<name>/   other outbound adapters: other contexts' facades, build info, files, clock...
config/                    @Configuration: @Bean for every use case, @ConfigurationProperties, PublicEndpoint and
                           AppTokenEndpoint beans
```

Dependencies point inwards: config → adapter → application → domain (A1). Use cases are plain classes created
in `config` (no `@Service`); `@Transactional` on a use case method or repository is the only Spring annotation
allowed in `application`.

## 4. Talking to another context

- Call its `-api` facade interface (inject it). Never import its `domain`, `application`, `adapter` or `config` (A4).
- Or publish/consume an event class defined in the publisher's `-api` (Spring `ApplicationEventPublisher`).
  Prefer events when the publisher should not know who reacts (e.g. `UserDeleted`).
- No dependency cycles between contexts, also not through `-api` (A12). A cycle means: use an event instead, or
  turn the dependency around: the context that needs something declares an interface in its own `-api`, and the
  context that knows the answer provides the bean (e.g. `auth-api` `HttpsRequirement` and `ServerKeys`, implemented
  by setup, because setup already depends on auth; like `PublicEndpoint`).
- The users context cannot use `auth-api` (`auth-api` uses `users-api`, so that would be a cycle). A **public**
  endpoint about users' accounts (needs `PublicEndpoint` or `HttpsRequirement`) lives in auth and calls a users facade
  (reset links: auth's `PasswordController` → `AccountRecoveryFacade`; joining: `JoinController` →
  `InvitationsFacade`). A **signed-in** endpoint can live in users-impl: it reads the signed-in user as `users-api`
  `AccountPrincipal` (implemented by auth's `MagnestPrincipal`; users' `adapter/inbound/rest/CurrentAccount.kt`),
  `AccountAccess` (second factors for Admin › Users, implemented by auth's `adapter/inbound/facade/AccountAccessAdapter`)
  and `PasswordConfirmation` (asking the password again, auth's `PasswordConfirmationAdapter`).
- Steps shared by several use cases of a context (e.g. users' "lock, then check the caller is still an active admin")
  are internal top-level functions in `application/usecase/<Topic>.kt` (a Kotlin file facade, allowed by A9), not a
  helper class. When detekt's `TooManyFunctions` hits a use case, split it by topic (users: `UserAdministrationUseCase`,
  `SignInHelpUseCase`, `UserDeletionUseCase`) rather than raising the limit.
- Files belong to storage, items to content (CORE-IMG): content-impl uses storage-api's `ImageUploads` and
  `StoredFiles` directly in its use cases (they are already narrow interfaces made for content) and implements
  storage-api's `FileUsage` (`ContentFileUsage`), so storage's clean-up can ask which files are still used without
  knowing items. Content checks the owner, then asks storage for the bytes; storage has no HTTP endpoints for files.
- Bean names come from class names across **all** modules: two `@Component`s named `UserEventsListener` in two
  contexts stop the app (integration tests fail, component tests do not notice). Prefix listeners and jobs with the
  context when the plain name is generic (`ContentUserEventsListener`).
- Code that drives several contexts at once without belonging to any (e.g. the admin command) lives in `:app` and
  uses only `-api` facades.
- A context may read or replace other contexts' schemas **only as a whole** with the PostgreSQL tools, never their
  tables: backup's copy before an update (`pg_dump`/`pg_restore`). Anything finer goes through a facade.
- Work that must stop all changes (an update's copy) asks the owning context for a filter or flag in its `-api`
  (`updates-api` `UpdateInProgress`); other contexts do not check it themselves.
- Gradle: `implementation(project(":modules:<other>:<other>-api"))` in your `-impl` build file. Never another `-impl`.
  When your own `-api` types expose another context's `-api` types, the `-api` build file uses
  `api(project(...))` (e.g. `auth-api` → `users-api` for `MagnestPrincipal.user: UserSummary`).
- `domain` uses only Kotlin, `java.*`, its own `-api` and `platform:common` (A2): `javax.crypto` is not allowed there;
  use `platform:common` `crypto/Hmac` or put the crypto in an outbound adapter behind a port (auth's `SecretCipher`).
- Your `domain` may not use the other context's types (A2): keep their ids as `UUID` (or your own value class)
  and convert in the use case or adapter. The facade call goes through a port in `application/port` with an
  outbound adapter (e.g. setup's `FirstAdminCreator` → `UsersFacadeFirstAdminCreator`).

## 5. Database

- Your context owns the Postgres schema named like the context; migrations in
  `<context>-impl/src/main/resources/db/migration/<context>/V<yyyyMMddHHmm>__<context>_<what>.sql`.
- Never touch another context's schema. **No foreign keys across schemas**; store the other context's id.
- `CREATE SCHEMA IF NOT EXISTS <context>;` in the context's first migration.
- Never edit a migration that may have run anywhere; add a new one.

## 6. Naming

Use cases `<Verb><Noun>UseCase` with `fun execute(...)`; controllers `<Thing>Controller`; jOOQ repositories
`Jooq<Thing>Repository`; facades `<Context>Facade` (api) / `<Context>FacadeAdapter` (impl); fakes in tests
`InMemory<Port>`. Files are named after their single class (ktlint).

## When a check fails

- `... must not depend on :modules:x:x-impl` → depend on `x-api`, add a facade method or event there.
- `A1`/`A3` → move the class to the right layer, or introduce a port in `application/port` with an adapter.
- `A4` → you imported another context's internals; go through its `-api`.
- `A9` → rename (or move data classes next to the use case as `...Result`/`Command`/`Query`).
Do not weaken a rule to make code pass. If a rule is wrong, change it in `MagnestRules.kt`, `rules.md` and
this skill together, and say so to the user.

## Keep in sync

When the module layout, packages or rules change, update `platform/architecture-rules/docs/rules.md`,
`MagnestRules.kt`/`ArchitectureTests.kt`, this skill and the `new-module` skill in the same change.
