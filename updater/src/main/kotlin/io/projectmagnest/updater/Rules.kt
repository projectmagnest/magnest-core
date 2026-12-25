package io.projectmagnest.updater

/** What the updater accepts from Magnest: release versions and copy ids, nothing else (updater/docs/security.md). */
object Rules {
    private val VERSION = Regex("""^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-alpha\.([1-9]\d*))?$""")

    /** Same format as the backup context's CopyId: `<UTC time>_<version>`. */
    private val COPY_ID = Regex("""^\d{8}T\d{6}Z_(dev|\d+\.\d+\.\d+(-alpha\.[1-9]\d*)?)$""")

    private val RUN_ID = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

    /** A Compose project name as Compose itself allows it. */
    private val PROJECT = Regex("""^[a-z0-9][a-z0-9_-]{0,62}$""")

    fun isVersion(text: String?) = text != null && VERSION.matches(text)

    fun isCopyId(text: String?) = text != null && COPY_ID.matches(text)

    fun isRunId(text: String?) = text != null && RUN_ID.matches(text)

    fun isProject(text: String?) = text != null && PROJECT.matches(text)

    /** Whether [newer] comes after [older]; an alpha comes before the version it names. Both must be versions. */
    fun isNewer(
        newer: String,
        older: String,
    ): Boolean = compare(newer, older) > 0

    private fun compare(
        a: String,
        b: String,
    ): Int {
        val x = parts(a)
        val y = parts(b)
        return x.indices.map { x[it].compareTo(y[it]) }.firstOrNull { it != 0 } ?: 0
    }

    /** major, minor, patch, then the alpha number, with "no alpha" sorting after every alpha. */
    private fun parts(version: String): List<Long> {
        val match = VERSION.matchEntire(version) ?: throw IllegalArgumentException("Not a version: $version")
        val (major, minor, patch, _, alpha) = match.destructured
        return listOf(
            major.toLong(),
            minor.toLong(),
            patch.toLong(),
            alpha.ifEmpty { null }?.toLong() ?: Long.MAX_VALUE,
        )
    }

    const val SOURCE = "https://github.com/projectmagnest/magnest-core"
    const val SOURCE_LABEL = "org.opencontainers.image.source"
    const val VERSION_LABEL = "org.opencontainers.image.version"

    /** The two services the updater ever names. */
    const val MAGNEST = "magnest"
    const val UPDATER = "updater"

    fun magnestImage(version: String) = "${BuildInfo.IMAGE_REPOSITORY}/magnest:$version"

    fun updaterImage(version: String) = "${BuildInfo.IMAGE_REPOSITORY}/magnest-updater:$version"
}
