plugins {
    id("magnest.module-impl")
}

dependencies {
    // Argon2id for Spring Security's Argon2PasswordEncoder (password hashes, PRD users-and-access).
    runtimeOnly(libs.bouncycastle.bcprov)
}
