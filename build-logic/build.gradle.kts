plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.gradle.kotlin)
    implementation(libs.gradle.kotlin.allopen)
    implementation(libs.gradle.spring.boot)
    implementation(libs.gradle.detekt)
    implementation(libs.gradle.spotless)
    implementation(libs.gradle.kover)
    // jOOQ code generation task
    implementation(libs.jooq.codegen)
    implementation(libs.flyway.core)
    implementation(libs.flyway.database.postgresql.build)
    implementation(libs.postgresql.build)
    implementation(libs.testcontainers.postgresql.build)
    // OpenAPI breaking-change check
    implementation(libs.openapi.diff.core)
    // Makes the version catalog usable from precompiled script plugins
    implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))
}
