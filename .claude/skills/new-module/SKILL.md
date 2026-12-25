---
name: new-module
description: Scaffold a new bounded-context module in magnest-core (e.g. backup) - Gradle -api/-impl modules, settings, packages, Postgres schema and first migration, ArchitectureTests, componentTest application, OpenAPI file, architecture-rules context list, docs with symlink and index entries. Use when the user asks for a new context/module or when work does not fit any existing context.
---

# New bounded-context module

Not for a separate program with its own image (like `:updater`): that is its own Gradle project with no Magnest
modules, documented in `<project>/docs/` with a symlink `docs/<project>`.

First confirm with the user that a new context is needed (the `code-organization` skill: data ownership decides;
many features belong in an existing context). Use the lowercase context name `<ctx>` (one word, e.g. `backup`).

## Steps

1. **Settings**: add `<ctx>` to `contexts` in `settings.gradle.kts`.
2. **Context lists**: add `<ctx>` to `MagnestArchitecture.CONTEXTS`
   (`platform/architecture-rules/src/main/kotlin/io/projectmagnest/core/architecture/MagnestArchitecture.kt`) and
   to `contexts` in `app/build.gradle.kts`.
3. **Build files**:
   - `modules/<ctx>/<ctx>-api/build.gradle.kts`: `plugins { id("magnest.module-api") }`
   - `modules/<ctx>/<ctx>-impl/build.gradle.kts`: `plugins { id("magnest.module-impl") }` plus
     `dependencies { implementation(project(":modules:<other>:<other>-api")) }` for contexts it calls
     (always `auth-api` if it declares `PublicEndpoint`s).
4. **Architecture tests**:
   - `modules/<ctx>/<ctx>-api/src/test/kotlin/io/projectmagnest/core/<ctx>/api/ArchitectureTest.kt`:
     `class ArchitectureTest : ApiModuleArchitectureTest("<ctx>")`
   - `modules/<ctx>/<ctx>-impl/src/test/kotlin/io/projectmagnest/core/<ctx>/ArchitectureTest.kt`:
     `class ArchitectureTest : ImplModuleArchitectureTest("<ctx>")`
5. **Component test application** (when the first component test is written):
   `modules/<ctx>/<ctx>-impl/src/componentTest/kotlin/io/projectmagnest/core/<ctx>/<Ctx>ComponentTestApplication.kt`
   with `@SpringBootApplication class <Ctx>ComponentTestApplication`.
6. **Database** (if it stores data):
   `modules/<ctx>/<ctx>-impl/src/main/resources/db/migration/<ctx>/V<yyyyMMddHHmm>__<ctx>_create_<what>.sql`
   starting with `CREATE SCHEMA IF NOT EXISTS <ctx>;`. jOOQ generation turns on automatically.
7. **API** (if it has endpoints): `api-spec/src/main/openapi/<ctx>/<ctx>.yaml` (a complete OpenAPI 3.0.3
   document, copy the header of `setup/setup.yaml`), paths referenced from `magnest-api.yaml`, a tag per
   interface added to the root `tags`. The generator task `generateOpenApi<Ctx>` appears by itself.
8. **Config**: `config/<Ctx>ModuleConfiguration.kt` (`@Configuration(proxyBeanMethods = false)`).
9. **Docs** (`docs` skill): `modules/<ctx>/docs/index.md` (copy the structure of `modules/users/docs/index.md`:
   status, responsibility, modules, owned schema, requirements, notes, endpoints), symlink
   `ln -s ../../modules/<ctx>/docs docs/modules/<ctx>`, a row in `docs/index.md` and in
   `docs/architecture-overview.md` (table and mermaid diagram).
10. **Verify**: `./gradlew :modules:<ctx>:<ctx>-api:check :modules:<ctx>:<ctx>-impl:check :app:test`.

## Keep in sync

If the module layout or the convention plugins change, update this skill, `code-organization` and
`platform/architecture-rules/docs/rules.md` together.
