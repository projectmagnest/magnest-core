package io.projectmagnest.build

import org.gradle.accessors.dm.LibrariesForLibs
import org.gradle.api.Project
import org.gradle.kotlin.dsl.the

/** Type-safe access to gradle/libs.versions.toml from convention plugins. */
val Project.libs: LibrariesForLibs
    get() = the<LibrariesForLibs>()

/** Name of the bounded context of a module, e.g. `users` for `:modules:users:users-impl`. */
val Project.contextName: String
    get() = name.removeSuffix("-api").removeSuffix("-impl")
