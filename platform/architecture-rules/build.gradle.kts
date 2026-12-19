// Reusable ArchUnit rules. Every module's ArchitectureTest extends a base class from here.
// The rules are documented in platform/architecture-rules/docs/rules.md; keep both in sync.
import io.projectmagnest.build.libs

plugins {
    id("magnest.kotlin-conventions")
    `java-library`
}

dependencies {
    api(libs.archunit)
    api(platform(libs.spring.boot.dependencies))
    api("org.junit.jupiter:junit-jupiter-api")
}
