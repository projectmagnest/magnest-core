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
import org.openapitools.openapidiff.core.compare.OpenApiDiffOptions
import org.openapitools.openapidiff.core.output.MarkdownRender
import java.io.OutputStreamWriter

/**
 * Fails the build when the current OpenAPI description breaks clients built against the baseline
 * (the description of the last release). The PRD rule: new API versions add, never change or remove.
 *
 * One rule of openapi-diff is turned off: a new value of an enum that appears in answers. Our clients must ignore
 * unknown enum values (api-spec/docs/versioning.md), so adding one is an addition, like a new field. Every other
 * rule stays as openapi-diff has it.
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
        val options =
            OpenApiDiffOptions
                .builder()
                .configProperty("incompatible.response.enum.increased", "false")
                .build()
        val diff = OpenApiCompare.fromLocations(
            baseline.get().asFile.toURI().toString(),
            current.get().asFile.toURI().toString(),
            null,
            options,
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
