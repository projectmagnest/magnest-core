package io.projectmagnest.updater

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

const val OLD = "0.1.0-alpha.2"
const val NEW = "0.1.0-alpha.3"
const val RUN = "6f1d1c3e-0b7a-4f4e-9a59-0d6f0f2a8b11"
const val COPY = "20261225T120000Z_0.1.0-alpha.2"

/** Moves on by itself when the engine waits, so that 5 minutes pass at once. */
class TestClock(
    var now: Instant = Instant.parse("2026-12-25T12:00:00Z"),
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = now

    fun sleep(duration: Duration) {
        now = now.plus(duration)
    }
}

/** A Docker that keeps the images and the Magnest container in memory and records what was asked. */
class FakeDocker : Docker {
    val calls = mutableListOf<String>()
    val images = mutableMapOf<String, Map<String, String>>()
    val pullable = mutableMapOf<String, Map<String, String>>()
    var magnest: Docker.Container? = Docker.Container("old", "running", "healthy", OLD)

    /** What Magnest does when it is (re)created with a version: true means it becomes healthy. */
    var starts: (String) -> Boolean = { true }
    var composeImage: String? = Rules.magnestImage(OLD)
    var composeUpError: String? = null
    var envVersion: () -> String? = { null }
    var log = listOf("12:04:39 ERROR Database update failed: V202701091000")

    fun official(version: String) =
        listOf(Rules.magnestImage(version), Rules.updaterImage(version)).forEach {
            pullable[it] = mapOf(Rules.SOURCE_LABEL to Rules.SOURCE, Rules.VERSION_LABEL to version)
        }

    override fun pull(image: String): String? {
        calls += "pull $image"
        val labels = pullable[image] ?: return "Error response from daemon: manifest unknown"
        images[image] = labels
        return null
    }

    override fun imageLabels(image: String) = images[image]

    override fun composeImage(service: String) = composeImage

    override fun composeUp(service: String): String? {
        calls += "up $service"
        val version = envVersion()
        if (composeUpError == null && version != null) {
            magnest =
                Docker.Container("c-$version", "running", if (starts(version)) "healthy" else "unhealthy", version)
        }
        return composeUpError ?: if (version == null) "no version" else null
    }

    override fun container(service: String) = magnest

    override fun logTail(
        service: String,
        lines: Int,
    ) = log

    override fun startSelfUpdate(image: String): String? {
        calls += "self-update $image"
        return null
    }
}

/** An installation folder, the backups volume with one good copy, and the updater's state folder. */
class TestInstallation(
    root: Path = Files.createTempDirectory("updater-test"),
) {
    val install: Path = Files.createDirectories(root.resolve("install"))
    val backups: Path = Files.createDirectories(root.resolve("backups"))
    val stateDir: Path = Files.createDirectories(root.resolve("state"))
    val env = EnvFile(install.resolve(".env"))
    val store = StateStore(stateDir)
    val copies = Copies(backups)

    init {
        Files.writeString(
            install.resolve(".env"),
            listOf("# my settings", "MAGNEST_VERSION=$OLD", "MAGNEST_INSTALLATION_TYPE=home", "").joinToString("\n"),
        )
        writeCopy(COPY, OLD)
    }

    fun envText(): String = Files.readString(install.resolve(".env"))

    fun restoreRequest(): String? =
        backups.resolve("restore-request.json").takeIf(Files::exists)?.let(Files::readString)

    fun writeCopy(
        id: String,
        version: String,
        manifestId: String = id,
    ): Path {
        val dir = Files.createDirectories(backups.resolve("before-update").resolve(id))
        val files =
            listOf("database.dump", "data.zip").map { name ->
                val bytes = "content of $name".toByteArray()
                Files.write(dir.resolve(name), bytes)
                mapOf("name" to name, "size" to bytes.size, "sha256" to sha256(bytes))
            }
        val manifest =
            mapOf(
                "id" to manifestId,
                "version" to version,
                "createdAt" to "2026-12-25T12:00:00Z",
                "files" to files,
            )
        Files.writeString(dir.resolve("manifest.json"), Json.write(manifest))
        return dir
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
