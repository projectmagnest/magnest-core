package io.projectmagnest.core.storage.config

import io.projectmagnest.core.storage.adapter.outbound.image.LibvipsUnavailableException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to do when the image library is missing. */
class LibvipsFailureAnalyzer : AbstractFailureAnalyzer<LibvipsUnavailableException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: LibvipsUnavailableException,
    ): FailureAnalysis =
        FailureAnalysis(
            cause.message ?: "The image library libvips cannot be loaded.",
            """
            Magnest needs the image library libvips to save images. The Docker image contains it. When you run Magnest
            outside Docker, install it (macOS: brew install vips; Debian/Ubuntu: apt install libvips42) and start
            Magnest again with the JVM option --enable-native-access=ALL-UNNAMED.
            """.trimIndent(),
            cause,
        )
}
