package io.projectmagnest.core.updates.application.port

import io.projectmagnest.core.updates.domain.Release
import io.projectmagnest.core.updates.domain.ReleaseSourceUnavailableException

/** The public list of Magnest releases (GitHub). */
fun interface ReleaseSource {
    /** The published releases (no drafts). Throws [ReleaseSourceUnavailableException] when it cannot be read. */
    fun published(): List<Release>
}
