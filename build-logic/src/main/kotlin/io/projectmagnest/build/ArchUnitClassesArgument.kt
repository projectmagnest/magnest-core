package io.projectmagnest.build

import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.process.CommandLineArgumentProvider
import java.io.File

/** Passes the module's production class directories to the architecture tests (configuration-cache safe). */
class ArchUnitClassesArgument(
    @get:Classpath val classesDirs: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-Dmagnest.archunit.classes=" + classesDirs.files.joinToString(File.pathSeparator))
}
