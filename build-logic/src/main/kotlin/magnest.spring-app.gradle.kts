// The runnable Spring Boot application (:app). Only module allowed to depend on -impl modules.
// Test suite integrationTest: full application, real HTTP, Postgres in Docker.
import io.projectmagnest.build.libs

plugins {
    id("magnest.kotlin-conventions")
    id("org.jetbrains.kotlin.plugin.spring")
    id("org.springframework.boot")
    `jvm-test-suite`
}

springBoot {
    mainClass = "io.projectmagnest.core.app.MagnestApplicationKt"
    buildInfo()
}

testing {
    suites {
        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation(project(":platform:testing"))
                implementation(project(":api-spec"))
                implementation(platform(libs.spring.boot.dependencies))
                implementation(platform(libs.testcontainers.bom))
                implementation(libs.spring.boot.starter.test)
                implementation(libs.spring.boot.testcontainers)
                implementation(libs.spring.boot.starter.webmvc)
                implementation(libs.testcontainers.postgresql)
                implementation(libs.kotest.assertions.core)
                implementation(libs.swagger.request.validator.core)
                runtimeOnly(libs.junit.platform.launcher)
            }
            targets.configureEach {
                testTask.configure {
                    shouldRunAfter(tasks.named("test"))
                    // The contract test validates responses against the bundled OpenAPI description.
                    val spec = project(":api-spec").layout.buildDirectory.file("openapi/magnest-api.yaml")
                    inputs.file(spec)
                    systemProperty("magnest.openapi.spec", spec.get().asFile.absolutePath)
                    dependsOn(":api-spec:bundleOpenApi")
                }
            }
        }
    }
}

tasks.named("check") { dependsOn(testing.suites.named("integrationTest")) }
