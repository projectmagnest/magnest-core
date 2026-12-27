plugins {
    id("magnest.module-impl")
}

dependencies {
    // Files of images are stored and processed by the storage context; items point to them by id.
    implementation(project(":modules:storage:storage-api"))
    // Owners are users: the signed-in account (AccountPrincipal), UserPurged, StorageUsage.
    implementation(project(":modules:users:users-api"))
    // Which endpoints app tokens may call (AppTokenEndpoint, CORE-AUTH-7).
    implementation(project(":modules:auth:auth-api"))
}

// Component tests fake storage (FakeStorage) and sign users in with their AccountPrincipal.
dependencies {
    "componentTestImplementation"(project(":modules:storage:storage-api"))
    "componentTestImplementation"(project(":modules:users:users-api"))
    // UpdateFromAlpha3ComponentTest runs the newer migrations after filling a database of the older release.
    "componentTestImplementation"(libs.flyway.core)
}
