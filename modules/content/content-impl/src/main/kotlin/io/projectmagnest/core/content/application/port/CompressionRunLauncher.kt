package io.projectmagnest.core.content.application.port

import java.util.UUID

/** Starts working through a run in the background (CORE-COMP-4); the caller does not wait. */
fun interface CompressionRunLauncher {
    fun launch(run: UUID)
}
