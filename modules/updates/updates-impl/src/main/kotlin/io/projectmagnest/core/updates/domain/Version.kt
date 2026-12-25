package io.projectmagnest.core.updates.domain

/**
 * A Magnest version (PRD architecture/releases.md): `MAJOR.MINOR.PATCH`, optionally `-alpha.N`. An alpha comes
 * before the version it names: `0.1.0-alpha.3 < 0.1.0 < 0.1.1-alpha.1`.
 */
data class Version(
    val major: Int,
    val minor: Int,
    val patch: Int,
    /** The alpha number, null for a stable version. */
    val alpha: Int?,
) : Comparable<Version> {
    val isAlpha: Boolean get() = alpha != null

    override fun compareTo(other: Version): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }, { it.alpha ?: Int.MAX_VALUE })

    override fun toString(): String = "$major.$minor.$patch" + (alpha?.let { "-alpha.$it" } ?: "")

    companion object {
        /** Also checked by the updater: nothing else is ever used as an image tag. */
        val FORMAT = Regex("""^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-alpha\.([1-9]\d*))?$""")

        /** A release version, or null for anything else, such as `dev` or a tag without the `v` removed. */
        fun parseOrNull(text: String): Version? =
            FORMAT.matchEntire(text)?.destructured?.let { (major, minor, patch, alpha) ->
                runCatching {
                    Version(major.toInt(), minor.toInt(), patch.toInt(), alpha.takeIf { it.isNotEmpty() }?.toInt())
                }.getOrNull()
            }
    }
}
