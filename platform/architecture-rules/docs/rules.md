# Architecture rules

[Back to architecture rules](index.md)

The rules that keep magnest-core a clean modular monolith. Enforced by the Gradle convention plugins (module
dependencies) and by ArchUnit (`MagnestRules.kt`, ids A1 to A13). The `code-organization` skill explains how to
follow them.

## Module dependencies (Gradle, build fails)

| Module | May depend on | Enforced in |
| --- | --- | --- |
| `<context>-api` | `:platform:common`, other `-api` modules | `magnest.module-api` |
| `<context>-impl` | own `-api`, other contexts' `-api`, `:platform:*`, `:api-spec` | `magnest.module-impl`: never another `-impl` |
| `:app` | everything | only module that wires `-impl` modules |
| `:platform:common` | nothing | |
| `:platform:testing` | `-api` modules (test infrastructure only) | |

## Packages inside `<context>-impl`

```
io.projectmagnest.core.<context>
├── domain/                     entities, value objects, rules; plain Kotlin
├── application/
│   ├── usecase/                <Verb><Noun>UseCase + its <..>Command / <..>Query / <..>Result
│   └── port/                   interfaces the use cases need (repositories, clocks, other systems)
├── adapter/
│   ├── inbound/rest/           <Thing>Controller implementing generated OpenAPI interfaces
│   ├── inbound/facade/         implementation of the context's -api facade
│   ├── inbound/event/          listeners for other contexts' events
│   ├── inbound/startup/        ApplicationRunners
│   ├── inbound/schedule/       @Scheduled jobs that call a use case
│   └── outbound/persistence/   jOOQ repositories implementing ports (+ generated jooq/ package)
│       outbound/<other>/       other outbound adapters (build info, other contexts' facades, files)
└── config/                     Spring @Configuration: creates use cases, declares PublicEndpoints, properties
```

`in` is a Kotlin keyword, hence `inbound` / `outbound`.

## ArchUnit rules

| Id | Rule | Why |
| --- | --- | --- |
| A1 | Layers: `config` → `adapter` → `application` → `domain`. Nobody accesses `config`; only `config` accesses adapters; only adapters and `config` access `application`. | Dependencies point inwards. |
| A2 | `domain` depends only on itself, its own `-api`, `platform:common`, Kotlin and Java. | Business rules without frameworks, easy to unit test. |
| A3 | `application` does not use Spring Web, HTTP, Servlet, jOOQ, Jackson or generated OpenAPI classes. Spring's `@Transactional` is allowed. | Use cases talk to the world only through ports. |
| A4 | A context does not use another context's `domain`, `application`, `adapter` or `config` packages. | Other contexts are reached through their `-api` (facades, events). |
| A5 | jOOQ (generated and library) only in `adapter.outbound.persistence`. | Only the persistence adapter talks SQL. |
| A6 | Generated OpenAPI classes (`io.projectmagnest.core.openapi..`) only in `adapter.inbound.rest`. | The HTTP contract is translated at the edge. |
| A7 | A context uses only its own part of the generated OpenAPI code. | Each context owns its endpoints. |
| A8 | No field injection, no `java.util.logging`, no generic exceptions thrown, no `System.out`/`err`. | Coding hygiene. |
| A9 | Top-level classes in `application.usecase` end with `UseCase`, `Command`, `Query` or `Result`; `@RestController`s end with `Controller`; top-level types in `application.port` are interfaces. | Predictable names. |
| A10 | `-api` modules depend only on `-api` packages, `platform:common`, Kotlin and Java. | A contract has no implementation dependencies. |
| A11 | Every class of a module lives under its root package (`io.projectmagnest.core.<context>` or `.<context>.api`). | No stray classes. |
| A12 | No cycles between top-level packages of `io.projectmagnest.core` (checked in `:app`). | A cycle means two contexts are one, or one needs an event, or the dependency turned around (an interface in the needing context's `-api`, implemented by the other, like `HttpsRequirement` and `ServerKeys`). |
| A13 | `platform:persistence` (`io.projectmagnest.core.persistence..`, e.g. `KeysetListing`) only in `adapter.outbound.persistence`. | It is SQL, like A5. Use cases and controllers use `platform:common`'s `PageRequest` and `Page`. |

## Database

- One Postgres schema per context, named like the context. Only that context's migrations touch it.
- **No foreign keys across schemas.** Contexts refer to each other's rows by id; consistency comes from
  events (for example: when a user is deleted, content hides that user's items). This keeps every context's
  migrations, jOOQ classes and component tests self-contained, and a context could move to its own database.
