# platform:architecture-rules

[Back to documentation index](../../../docs/index.md)

Reusable ArchUnit rules and base test classes. The rules themselves are listed in [rules.md](rules.md).

## Using it

Every `-impl` module has `src/test/kotlin/io/projectmagnest/core/<context>/ArchitectureTest.kt`:

```kotlin
class ArchitectureTest : ImplModuleArchitectureTest("users")
```

Every `-api` module has `src/test/kotlin/io/projectmagnest/core/<context>/api/ArchitectureTest.kt`:

```kotlin
class ArchitectureTest : ApiModuleArchitectureTest("users")
```

`:app` has `ArchitectureTest` for rules that need all contexts at once (A12).

The tests analyse exactly the module's production classes: the `magnest.kotlin-conventions` plugin passes their
directories in the system property `magnest.archunit.classes`. Run them through Gradle, not with a plain
IDE JUnit runner without that property.

## Changing a rule

1. Change `MagnestRules.kt` (and `ArchitectureTests.kt` if a test is added).
2. Update [rules.md](rules.md) and the `code-organization` skill (`.claude/skills/code-organization/SKILL.md`).
3. Run `./gradlew test` for all modules.
