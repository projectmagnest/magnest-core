plugins {
    id("magnest.module-impl")
}

dependencies {
    implementation(project(":modules:auth:auth-api"))
    implementation(project(":modules:users:users-api"))
}
