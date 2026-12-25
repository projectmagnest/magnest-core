package io.projectmagnest.core.updates.domain

/**
 * Which version a server is offered (CORE-UPD-1) and the notes to show (CORE-UPD-3).
 *
 * - On a stable version, only stable versions are offered.
 * - On an alpha, the newest version newer than its own, alpha or stable.
 * - A development build (`dev`) is offered nothing.
 */
data class UpdateOffer(
    val target: Release,
    /** Every offered-kind release after the current one up to [target], newest first. */
    val releases: List<Release>,
) {
    companion object {
        fun of(
            current: Version?,
            published: List<Release>,
        ): UpdateOffer? {
            if (current == null) return null
            val newer =
                published
                    .filter { it.version > current }
                    .filter { current.isAlpha || !it.version.isAlpha }
                    .sortedByDescending { it.version }
            return newer.firstOrNull()?.let { UpdateOffer(it, newer) }
        }
    }
}
