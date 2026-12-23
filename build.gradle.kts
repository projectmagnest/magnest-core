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

// Tests of the release scripts (scripts/release, docker/docs/releasing.md). Needs python3, as the Release workflow.
val releaseScriptTest =
    tasks.register<Exec>("releaseScriptTest") {
        group = "verification"
        description = "Runs the tests of the release scripts (next version, release notes)."
        inputs.dir("scripts/release")
        commandLine("python3", "-B", "-m", "unittest", "discover", "-s", "scripts/release")
    }

tasks.register("check") {
    group = "verification"
    description = "Checks of the root project (the release scripts)."
    dependsOn(releaseScriptTest)
}
