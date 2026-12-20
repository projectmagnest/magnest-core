// Implementation of a bounded context (<context>-impl): hexagonal packages, Spring, jOOQ, Flyway.
// May depend on its own -api, other contexts' -api, :platform:*, :api-spec. Never on another -impl.
// Test suites: test (unit + architecture), componentTest (module Spring slice + Postgres in Docker).
import io.projectmagnest.build.JooqCodegenTask
import io.projectmagnest.build.contextName
import io.projectmagnest.build.libs

plugins {
    id("magnest.kotlin-conventions")
    id("org.jetbrains.kotlin.plugin.spring")
    `java-library`
    `jvm-test-suite`
}

val context = project.contextName
val basePackage = "io.projectmagnest.core.$context"

configurations.configureEach {
    dependencies.configureEach {
        if (this is ProjectDependency && path.endsWith("-impl") && path != project.path) {
            throw GradleException(
                "${project.path} must not depend on $path. Use the other context's -api module instead " +
                    "(see .claude/skills/code-organization).",
            )
        }
    }
}

// --- jOOQ classes for this module's schema, generated from its Flyway migrations -----------------
val migrationsDir = layout.projectDirectory.dir("src/main/resources/db/migration/$context")
val jooqOutput = layout.buildDirectory.dir("generated/jooq")
val generateJooq = tasks.register<JooqCodegenTask>("generateJooq") {
    group = "build"
    description = "Generates jOOQ classes for schema '$context' from Flyway migrations (needs Docker)."
    migrations = migrationsDir
    schema = context
    packageName = "$basePackage.adapter.outbound.persistence.jooq"
    postgresImage = libs.versions.postgres.image
    outputDirectory = jooqOutput
}
if (migrationsDir.asFile.exists()) {
    kotlin.sourceSets.named("main") { kotlin.srcDir(generateJooq) }
}

dependencies {
    api(project(":modules:$context:$context-api"))
    implementation(project(":platform:common"))
    implementation(project(":platform:web"))
    implementation(project(":platform:persistence"))
    implementation(project(":api-spec"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.jooq)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.jackson.module.kotlin)
    implementation(libs.kotlin.reflect)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)

    testImplementation(project(":platform:architecture-rules"))
}

testing {
    suites {
        register<JvmTestSuite>("componentTest") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation(project(":platform:testing"))
                implementation(project(":api-spec"))
                implementation(platform(libs.spring.boot.dependencies))
                implementation(platform(libs.testcontainers.bom))
                implementation(libs.spring.boot.starter.test)
                implementation(libs.spring.boot.starter.webmvc.test)
                implementation(libs.spring.boot.starter.jooq.test)
                implementation(libs.spring.boot.starter.security.test)
                implementation(libs.spring.boot.testcontainers)
                implementation(libs.spring.boot.starter.webmvc)
                implementation(libs.spring.boot.starter.jooq)
                implementation(libs.testcontainers.postgresql)
                implementation(libs.kotest.assertions.core)
                implementation(libs.springmockk)
                implementation(libs.mockk)
                runtimeOnly(libs.junit.platform.launcher)
            }
            targets.configureEach {
                testTask.configure { shouldRunAfter(tasks.named("test")) }
            }
        }
    }
}

tasks.named("check") { dependsOn(testing.suites.named("componentTest")) }

kover {
    currentProject {
        sources { excludedSourceSets.add("componentTest") }
    }
    reports {
        filters {
            // Coverage gate applies to business logic only. Adapters are covered by component tests,
            // but their percentage is not enforced.
            includes { packages("$basePackage.domain", "$basePackage.application") }
        }
        verify {
            rule("Domain and application line coverage") {
                minBound(80)
            }
        }
    }
}
tasks.named("check") { dependsOn("koverVerify") }
