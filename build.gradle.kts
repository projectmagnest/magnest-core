// Root project: no code. Shared build logic lives in build-logic/ (convention plugins).
// See build-logic/docs/index.md.

plugins {
    // Loads all plugins once in the root class loader, so that modules share their build services.
    id("magnest.kotlin-conventions") apply false
    alias(libs.plugins.openapi.generator) apply false
    alias(libs.plugins.node.gradle) apply false
}

tasks.register("printModules") {
    group = "help"
    description = "Lists all Gradle modules of magnest-core."
    val names = subprojects.map { it.path }
    doLast { names.forEach(::println) }
}
