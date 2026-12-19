// Shared test infrastructure for componentTest and integrationTest suites:
// Postgres in Docker, the @ComponentTest annotation, component-test security. See docs/index.md.
import io.projectmagnest.build.libs

plugins {
    id("magnest.spring-library")
}

dependencies {
    api(project(":modules:auth:auth-api"))
    api(platform(libs.spring.boot.dependencies))
    api(platform(libs.testcontainers.bom))
    api(libs.spring.boot.starter.test)
    api(libs.spring.boot.starter.webmvc.test)
    api(libs.spring.boot.starter.security.test)
    api(libs.spring.boot.testcontainers)
    api(libs.testcontainers.postgresql)
    api(libs.kotest.assertions.core)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.webmvc)
}
