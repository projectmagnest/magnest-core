plugins {
    id("magnest.module-impl")
}

dependencies {
    implementation(project(":modules:users:users-api"))
    implementation(project(":modules:backup:backup-api"))
    "componentTestImplementation"(project(":modules:users:users-api"))
    "componentTestImplementation"(project(":modules:backup:backup-api"))
}
