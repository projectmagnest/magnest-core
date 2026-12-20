// Shared jOOQ helpers for the persistence adapters of every context: keyset paging (KeysetListing).
// jOOQ library only, no generated code, no Spring. Used only from adapter.outbound.persistence (rule A13).
// See platform/persistence/docs/index.md.
import io.projectmagnest.build.libs

plugins {
    id("magnest.kotlin-conventions")
    `java-library`
    `jvm-test-suite`
}

dependencies {
    api(project(":platform:common"))
    api(libs.jooq)
}

testing {
    suites {
        // Against PostgreSQL in Docker, like the component tests of the contexts.
        register<JvmTestSuite>("componentTest") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation(platform(libs.spring.boot.dependencies))
                implementation(platform(libs.testcontainers.bom))
                implementation(libs.testcontainers.postgresql)
                implementation(libs.kotest.assertions.core)
                runtimeOnly(libs.postgresql)
                runtimeOnly(libs.junit.platform.launcher)
            }
            targets.configureEach {
                testTask.configure {
                    shouldRunAfter(tasks.named("test"))
                    systemProperty(
                        "magnest.postgres-image",
                        libs.versions.postgres.image
                            .get(),
                    )
                }
            }
        }
    }
}

tasks.named("check") { dependsOn(testing.suites.named("componentTest")) }
