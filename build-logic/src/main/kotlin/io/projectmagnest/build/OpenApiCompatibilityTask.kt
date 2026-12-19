package io.projectmagnest.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.openapitools.openapidiff.core.OpenApiCompare
import org.openapitools.openapidiff.core.output.MarkdownRender
import java.io.OutputStreamWriter

/**
 * Fails the build when the current OpenAPI description breaks clients built against the baseline
 * (the description of the last release). The PRD rule: new API versions add, never change or remove.
 */
@CacheableTask
abstract class OpenApiCompatibilityTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val baseline: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val current: RegularFileProperty

    /** Human-readable change report, useful in reviews and release notes. */
    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun compare() {
        val diff = OpenApiCompare.fromLocations(
            baseline.get().asFile.toURI().toString(),
            current.get().asFile.toURI().toString(),
        )
        report.get().asFile.outputStream().use { out ->
            OutputStreamWriter(out).use { writer -> MarkdownRender().render(diff, writer) }
        }
        if (diff.isIncompatible) {
            throw GradleException(
                "The OpenAPI description has breaking changes compared to api-spec/baseline/magnest-api.yaml. " +
                    "See ${report.get().asFile}. Add new fields or endpoints instead of changing existing ones.",
            )
        }
    }
}
