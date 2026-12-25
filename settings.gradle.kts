rootProject.name = "magnest-core"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // Downloads the JDK 25 toolchain if it is not installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        // Node.js downloads for :web (node-gradle plugin, distBaseUrl = null there).
        ivy {
            name = "Node.js"
            setUrl("https://nodejs.org/dist/")
            patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
            metadataSources { artifact() }
            content { includeModule("org.nodejs", "node") }
        }
    }
}

// Bounded contexts. Each one has an -api and an -impl module. See docs/architecture-overview.md.
val contexts = listOf("setup", "users", "auth", "content", "canvas", "sharing", "storage", "backup", "updates")

include(":platform:common", ":platform:web", ":platform:persistence", ":platform:architecture-rules", ":platform:testing")
include(":api-spec")
contexts.forEach { context ->
    include(":modules:$context:$context-api", ":modules:$context:$context-impl")
}
include(":app")
include(":updater")
include(":web")
