package io.projectmagnest.core.storage.config

import io.projectmagnest.core.storage.adapter.outbound.file.MediaFolderUnavailableException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to do when the media folder is not usable (CORE-START-1). */
class MediaFolderFailureAnalyzer : AbstractFailureAnalyzer<MediaFolderUnavailableException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: MediaFolderUnavailableException,
    ): FailureAnalysis =
        FailureAnalysis(
            cause.message ?: "The media folder cannot be written.",
            """
            Check the folder set as MAGNEST_MEDIA_DIR in your settings file (.env next to compose.yaml): it must exist
            on the host and be writable by the user that runs Magnest. Then start Magnest again.
            """.trimIndent(),
            cause,
        )
}
